package com.lingowand.app.data.ocr.paddle

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.data.ocr.preprocessing.LayoutReconstructor
import com.lingowand.app.data.ocr.preprocessing.ScriptClassifier
import com.lingowand.app.domain.models.EngineOcrOutput
import com.lingowand.app.domain.models.OcrBoundingBox
import com.lingowand.app.domain.models.OcrEngineId
import com.lingowand.app.domain.models.OcrLine
import com.lingowand.app.domain.models.OcrWord
import com.lingowand.app.domain.models.ScriptFamily
import com.lingowand.app.domain.ocr.OcrCapabilities
import com.lingowand.app.domain.ocr.OcrEngine
import com.lingowand.app.domain.ocr.PreprocessedImageBundle
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.util.ArrayDeque
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Primary OCR engine executing PaddleOCR PP-OCRv5 (English/Latin) and PP-OCRv3 (Devanagari/Hindi)
 * detection + recognition models locally via ONNX Runtime.
 */
class PaddleOcrOnnxEngine(
    private val modelsRootDir: File,
    private val dispatchers: AppDispatchers,
) : OcrEngine {

    override val engineId: OcrEngineId = OcrEngineId.PADDLE_OCR

    private var ortEnv: OrtEnvironment? = null
    private var detSession: OrtSession? = null
    private var detSessionKey: String? = null
    private var recSession: OrtSession? = null
    private var recSessionKey: String? = null
    private var cachedDict: List<String>? = null
    private var cachedDictKey: String? = null

    private data class ModelPackPaths(
        val key: String,
        val detFile: File,
        val recFile: File,
        val dictFile: File,
        val versionLabel: String,
    )

    override fun capabilities(): OcrCapabilities = OcrCapabilities(
        engineId = engineId,
        supportedScripts = setOf(ScriptFamily.LATIN, ScriptFamily.DEVANAGARI),
        supportedLanguageCodes = setOf("en", "hi"),
        supportsConfidenceScores = true,
        priorityRank = 1,
    )

    override suspend fun isReadyFor(languageCode: String): Boolean = withContext(dispatchers.io) {
        val pack = resolvePack(listOf(languageCode)) ?: return@withContext false
        pack.detFile.exists() && pack.detFile.length() > 0L &&
            pack.recFile.exists() && pack.recFile.length() > 0L &&
            pack.dictFile.exists() && pack.dictFile.length() > 0L
    }

    override suspend fun recognize(
        preprocessed: PreprocessedImageBundle,
        languageHints: List<String>,
    ): EngineOcrOutput = withContext(dispatchers.default) {
        val startMs = System.currentTimeMillis()
        val pack = resolvePack(languageHints)
            ?: return@withContext emptyOutput("PaddleOCR", startMs)

        if (!pack.detFile.exists() || !pack.recFile.exists() || !pack.dictFile.exists()) {
            return@withContext emptyOutput(pack.versionLabel, startMs)
        }

        val env = getOrCreateEnv()
        val det = getDetSession(env, pack)
        val rec = getRecSession(env, pack)
        val dict = getDictionary(pack)

        val bitmap = preprocessed.enhancedBitmap
        val detectedBoxes = runDbNetDetection(env, det, bitmap)

        val lines = mutableListOf<OcrLine>()
        for (box in detectedBoxes) {
            if (box.width < 6 || box.height < 6) continue
            val crop = Bitmap.createBitmap(
                bitmap,
                box.left.coerceIn(0, bitmap.width - 1),
                box.top.coerceIn(0, bitmap.height - 1),
                box.width.coerceIn(1, bitmap.width - box.left),
                box.height.coerceIn(1, bitmap.height - box.top),
            )
            try {
                val (text, conf) = runRecognition(env, rec, dict, crop)
                if (text.isNotBlank()) {
                    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { token ->
                        OcrWord(text = token, box = box, confidence = conf)
                    }
                    lines += OcrLine(
                        text = text,
                        words = words,
                        box = box,
                        confidence = conf,
                        detectedScript = ScriptClassifier.classify(text),
                    )
                }
            } finally {
                crop.recycle()
            }
        }

        val blocks = LayoutReconstructor.reconstructBlocks(lines, preprocessed.detectedColumnBounds)
        val fullText = blocks.joinToString("\n\n") { it.text }
        val confs = lines.mapNotNull { it.confidence }

        EngineOcrOutput(
            engineId = engineId,
            engineVersion = pack.versionLabel,
            blocks = blocks,
            fullText = fullText,
            meanConfidence = if (confs.isNotEmpty()) confs.average().toFloat() else null,
            processingTimeMs = System.currentTimeMillis() - startMs,
        )
    }

    @Synchronized
    override fun releaseResources() {
        detSession?.close()
        detSession = null
        detSessionKey = null
        recSession?.close()
        recSession = null
        recSessionKey = null
        cachedDict = null
        cachedDictKey = null
    }

    private fun resolvePack(languageHints: List<String>): ModelPackPaths? {
        val preferHindi = languageHints.any { it.equals("hi", ignoreCase = true) }
        return if (preferHindi) {
            ModelPackPaths(
                key = "hi-v3",
                detFile = File(modelsRootDir, "paddle/v3/det_v3.onnx"),
                recFile = File(modelsRootDir, "paddle/hi/rec.onnx"),
                dictFile = File(modelsRootDir, "paddle/hi/dict.txt"),
                versionLabel = "PP-OCRv3 (hi)",
            )
        } else {
            ModelPackPaths(
                key = "en-v5",
                detFile = File(modelsRootDir, "paddle/v5/det_v5.onnx"),
                recFile = File(modelsRootDir, "paddle/en/rec.onnx"),
                dictFile = File(modelsRootDir, "paddle/en/dict.txt"),
                versionLabel = "PP-OCRv5 (en)",
            )
        }
    }

    private fun runDbNetDetection(
        env: OrtEnvironment,
        session: OrtSession,
        bitmap: Bitmap,
    ): List<OcrBoundingBox> {
        // Resize keeping aspect ratio with sides divisible by 32 and capped at 960px.
        val maxSide = 960f
        val scale = min(1f, maxSide / max(bitmap.width, bitmap.height))
        val targetW = max(32, ((bitmap.width * scale) / 32f).roundToInt() * 32)
        val targetH = max(32, ((bitmap.height * scale) / 32f).roundToInt() * 32)
        val resized = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)

        try {
            val inputBuffer = bitmapToImageNetNchw(resized)
            val shape = longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
            val inputName = session.inputNames.first()

            OnnxTensor.createTensor(env, inputBuffer, shape).use { tensor ->
                session.run(mapOf(inputName to tensor)).use { result ->
                    val outTensor = result[0] as OnnxTensor
                    val outInfo = outTensor.info as TensorInfo
                    val outShape = outInfo.shape // [1, 1, H, W]
                    val mapH = outShape.getOrElse(2) { targetH.toLong() }.toInt()
                    val mapW = outShape.getOrElse(3) { targetW.toLong() }.toInt()
                    val probs = FloatArray(mapH * mapW)
                    outTensor.floatBuffer.get(probs)

                    return extractBoxesFromProbMap(
                        probs = probs,
                        mapW = mapW,
                        mapH = mapH,
                        origW = bitmap.width,
                        origH = bitmap.height,
                    )
                }
            }
        } finally {
            resized.recycle()
        }
    }

    private fun extractBoxesFromProbMap(
        probs: FloatArray,
        mapW: Int,
        mapH: Int,
        origW: Int,
        origH: Int,
    ): List<OcrBoundingBox> {
        val threshold = 0.30f
        val visited = BooleanArray(mapW * mapH)
        val boxes = mutableListOf<OcrBoundingBox>()
        val queue = ArrayDeque<Int>()
        val scaleX = origW.toFloat() / mapW
        val scaleY = origH.toFloat() / mapH

        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)

        for (y in 0 until mapH) {
            for (x in 0 until mapW) {
                val startIdx = y * mapW + x
                if (visited[startIdx] || probs[startIdx] < threshold) continue

                visited[startIdx] = true
                queue.addLast(startIdx)
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var area = 0

                while (queue.isNotEmpty()) {
                    val idx = queue.removeFirst()
                    val cx = idx % mapW
                    val cy = idx / mapW
                    area++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    for (d in 0 until 4) {
                        val nx = cx + dx[d]
                        val ny = cy + dy[d]
                        if (nx in 0 until mapW && ny in 0 until mapH) {
                            val nIdx = ny * mapW + nx
                            if (!visited[nIdx] && probs[nIdx] >= threshold) {
                                visited[nIdx] = true
                                queue.addLast(nIdx)
                            }
                        }
                    }
                }

                if (area >= 12) {
                    val bw = maxX - minX + 1
                    val bh = maxY - minY + 1
                    // Unclip DBNet contour slightly to avoid clipping descenders/matras.
                    val padX = max(2, (bh * 0.25f).roundToInt())
                    val padY = max(2, (bh * 0.25f).roundToInt())
                    val left = ((minX - padX) * scaleX).roundToInt().coerceIn(0, origW - 1)
                    val top = ((minY - padY) * scaleY).roundToInt().coerceIn(0, origH - 1)
                    val right = ((maxX + padX) * scaleX).roundToInt().coerceIn(left + 1, origW)
                    val bottom = ((maxY + padY) * scaleY).roundToInt().coerceIn(top + 1, origH)
                    boxes += OcrBoundingBox(left, top, right, bottom)
                }
            }
        }
        return boxes
    }

    private fun runRecognition(
        env: OrtEnvironment,
        session: OrtSession,
        dict: List<String>,
        crop: Bitmap,
    ): Pair<String, Float?> {
        val inputName = session.inputNames.first()
        val info = session.inputInfo[inputName]?.info as? TensorInfo
        val targetH = info?.shape?.getOrNull(2)?.toInt()?.takeIf { it > 0 } ?: 48
        val aspect = crop.width.toFloat() / max(1, crop.height)
        val targetW = (targetH * aspect).roundToInt().coerceIn(32, 640)

        val resized = Bitmap.createScaledBitmap(crop, targetW, targetH, true)
        try {
            val inputBuffer = bitmapToRecNchw(resized)
            val shape = longArrayOf(1L, 3L, targetH.toLong(), targetW.toLong())
            OnnxTensor.createTensor(env, inputBuffer, shape).use { tensor ->
                session.run(mapOf(inputName to tensor)).use { result ->
                    val outTensor = result[0] as OnnxTensor
                    val outShape = (outTensor.info as TensorInfo).shape // [1, T, C]
                    val timeSteps = outShape.getOrElse(1) { 1L }.toInt()
                    val numClasses = outShape.getOrElse(2) { 1L }.toInt()
                    val logits = FloatArray(timeSteps * numClasses)
                    outTensor.floatBuffer.get(logits)
                    return decodeCtcGreedy(logits, timeSteps, numClasses, dict)
                }
            }
        } finally {
            resized.recycle()
        }
    }

    private fun decodeCtcGreedy(
        logits: FloatArray,
        timeSteps: Int,
        numClasses: Int,
        dict: List<String>,
    ): Pair<String, Float?> {
        val sb = StringBuilder()
        var prevIdx = -1
        var confSum = 0.0
        var confCount = 0

        for (t in 0 until timeSteps) {
            val offset = t * numClasses
            var bestIdx = 0
            var bestVal = Float.NEGATIVE_INFINITY
            for (c in 0 until numClasses) {
                val v = logits[offset + c]
                if (v > bestVal) {
                    bestVal = v
                    bestIdx = c
                }
            }
            if (bestIdx != 0 && bestIdx != prevIdx) {
                val charIdx = bestIdx - 1
                if (charIdx in dict.indices) {
                    sb.append(dict[charIdx])
                    val prob = computeTokenProb(logits, offset, numClasses, bestIdx, bestVal)
                    confSum += prob
                    confCount++
                }
            }
            prevIdx = bestIdx
        }

        val text = sb.toString().trim()
        val meanConf = if (confCount > 0) (confSum / confCount).toFloat().coerceIn(0f, 1f) else null
        return text to meanConf
    }

    private fun computeTokenProb(
        logits: FloatArray,
        offset: Int,
        numClasses: Int,
        bestIdx: Int,
        bestVal: Float,
    ): Double {
        // If outputs are already probabilities in [0,1] summing near 1, return directly; otherwise softmax.
        if (bestVal in 0f..1f) {
            var sum = 0.0
            for (c in 0 until min(numClasses, 16)) {
                sum += logits[offset + c]
            }
            if (sum <= 1.05) return bestVal.toDouble()
        }
        var expSum = 0.0
        for (c in 0 until numClasses) {
            expSum += exp((logits[offset + c] - bestVal).toDouble())
        }
        return if (expSum > 0.0) 1.0 / expSum else 0.0
    }

    private fun bitmapToImageNetNchw(bitmap: Bitmap): FloatBuffer {
        val w = bitmap.width
        val h = bitmap.height
        val plane = w * h
        val pixels = IntArray(plane)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val floats = FloatArray(3 * plane)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)

        for (i in 0 until plane) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            floats[i] = (r - mean[0]) / std[0]
            floats[plane + i] = (g - mean[1]) / std[1]
            floats[2 * plane + i] = (b - mean[2]) / std[2]
        }
        return FloatBuffer.wrap(floats)
    }

    private fun bitmapToRecNchw(bitmap: Bitmap): FloatBuffer {
        val w = bitmap.width
        val h = bitmap.height
        val plane = w * h
        val pixels = IntArray(plane)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val floats = FloatArray(3 * plane)

        for (i in 0 until plane) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            floats[i] = (r - 0.5f) / 0.5f
            floats[plane + i] = (g - 0.5f) / 0.5f
            floats[2 * plane + i] = (b - 0.5f) / 0.5f
        }
        return FloatBuffer.wrap(floats)
    }

    @Synchronized
    private fun getOrCreateEnv(): OrtEnvironment =
        ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }

    @Synchronized
    private fun getDetSession(env: OrtEnvironment, pack: ModelPackPaths): OrtSession {
        if (detSessionKey == pack.key && detSession != null) return detSession!!
        detSession?.close()
        val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
        return env.createSession(pack.detFile.absolutePath, opts).also {
            detSession = it
            detSessionKey = pack.key
        }
    }

    @Synchronized
    private fun getRecSession(env: OrtEnvironment, pack: ModelPackPaths): OrtSession {
        if (recSessionKey == pack.key && recSession != null) return recSession!!
        recSession?.close()
        val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
        return env.createSession(pack.recFile.absolutePath, opts).also {
            recSession = it
            recSessionKey = pack.key
        }
    }

    @Synchronized
    private fun getDictionary(pack: ModelPackPaths): List<String> {
        if (cachedDictKey == pack.key && cachedDict != null) return cachedDict!!
        val lines = pack.dictFile.readLines(Charsets.UTF_8) + " "
        cachedDict = lines
        cachedDictKey = pack.key
        return lines
    }

    private fun emptyOutput(version: String, startMs: Long) = EngineOcrOutput(
        engineId = engineId,
        engineVersion = version,
        blocks = emptyList(),
        fullText = "",
        meanConfidence = null,
        processingTimeMs = System.currentTimeMillis() - startMs,
    )
}
