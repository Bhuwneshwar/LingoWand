package com.lingowand.app.core.modelmanager

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.common.awaitTask
import com.lingowand.app.core.database.InstalledModelDao
import com.lingowand.app.core.database.InstalledModelEntity
import com.lingowand.app.domain.models.LanguageModelInfo
import com.lingowand.app.domain.models.ModelInstallState
import com.lingowand.app.domain.repository.ModelRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages offline translation & OCR model downloads, pause/resume/cancel,
 * SHA-256 integrity verification, duplicate-download prevention, and local storage cleanup.
 */
class ManagedModelRepository(
    context: Context,
    private val installedModelDao: InstalledModelDao,
    private val dispatchers: AppDispatchers,
) : ModelRepository {

    val modelsRootDir: File = File(context.filesDir, "models").apply { mkdirs() }
    private val remoteModelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val _models = MutableStateFlow(ModelCatalog.entries.map { it.info })
    override val models: Flow<List<LanguageModelInfo>> = _models.asStateFlow()

    init {
        scope.launch { refreshCatalog() }
    }

    override suspend fun isTranslationPairReady(sourceCode: String, targetCode: String): Boolean =
        withContext(dispatchers.io) {
            val current = _models.value
            val srcReady = sourceCode == "en" || current.any {
                sourceCode in it.supportedLanguageCodes && it.isReadyOffline
            }
            val dstReady = targetCode == "en" || current.any {
                targetCode in it.supportedLanguageCodes && it.isReadyOffline
            }
            srcReady && dstReady
        }

    override suspend fun refreshCatalog() = withContext(dispatchers.io) {
        val refreshed = ModelCatalog.entries.map { entry ->
            if (activeJobs.containsKey(entry.info.id)) {
                return@map _models.value.firstOrNull { it.id == entry.info.id } ?: entry.info
            }

            val resolvedState = when (val source = entry.source) {
                ModelSourceSpec.Bundled -> ModelInstallState.Bundled
                is ModelSourceSpec.MlKitTranslation -> {
                    val tag = TranslateLanguage.fromLanguageTag(source.languageTag)
                    if (tag != null && isMlKitDownloaded(tag)) {
                        ModelInstallState.Installed
                    } else {
                        ModelInstallState.NotInstalled
                    }
                }
                is ModelSourceSpec.DirectDownload -> resolveFileListState(entry, listOf(source.file))
                is ModelSourceSpec.MultiFileDownload -> resolveFileListState(entry, source.files)
            }

            val resolvedSize = when (val source = entry.source) {
                is ModelSourceSpec.DirectDownload -> {
                    val target = targetFileFor(source.file)
                    if (target.exists()) target.length() else entry.info.sizeBytes
                }
                is ModelSourceSpec.MultiFileDownload -> {
                    val existingSum = source.files.map { targetFileFor(it) }.filter { it.exists() }.sumOf { it.length() }
                    if (existingSum > 0L) existingSum else entry.info.sizeBytes
                }
                else -> entry.info.sizeBytes
            }

            entry.info.copy(state = resolvedState, sizeBytes = resolvedSize)
        }
        _models.value = refreshed
    }

    private suspend fun resolveFileListState(
        entry: CatalogEntry,
        files: List<RemoteFileSpec>,
    ): ModelInstallState {
        val dbMeta = installedModelDao.findById(entry.info.id)
        val allExistAndValid = files.all {
            val file = targetFileFor(it)
            file.exists() && IntegrityVerifier.verify(file, entry.info.sha256)
        }
        if (allExistAndValid && (dbMeta == null || dbMeta.version == entry.info.version)) {
            return ModelInstallState.Installed
        }
        val partialBytes = files.sumOf { spec ->
            val target = targetFileFor(spec)
            val part = partFileFor(spec)
            when {
                target.exists() -> target.length()
                part.exists() -> part.length()
                else -> 0L
            }
        }
        return if (partialBytes > 0L && entry.info.sizeBytes > 0L) {
            ModelInstallState.Paused((partialBytes.toFloat() / entry.info.sizeBytes).coerceIn(0f, 0.99f))
        } else {
            ModelInstallState.NotInstalled
        }
    }

    override suspend fun downloadModel(modelId: String) {
        val entry = ModelCatalog.findEntry(modelId) ?: return
        if (activeJobs.containsKey(modelId)) return
        val current = _models.value.firstOrNull { it.id == modelId }
        if (current?.state is ModelInstallState.Installed || current?.state is ModelInstallState.Bundled) {
            return
        }

        val job = scope.launch {
            try {
                when (val source = entry.source) {
                    ModelSourceSpec.Bundled -> Unit
                    is ModelSourceSpec.MlKitTranslation -> downloadMlKitModel(entry, source)
                    is ModelSourceSpec.DirectDownload -> downloadFiles(entry, listOf(source.file))
                    is ModelSourceSpec.MultiFileDownload -> downloadFiles(entry, source.files)
                }
            } finally {
                activeJobs.remove(modelId)
            }
        }
        activeJobs[modelId] = job
    }

    override suspend fun pauseDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
        val entry = ModelCatalog.findEntry(modelId) ?: return
        val files = filesFor(entry.source)
        if (files.isNotEmpty()) {
            val partial = files.sumOf { spec ->
                val t = targetFileFor(spec)
                val p = partFileFor(spec)
                if (t.exists()) t.length() else if (p.exists()) p.length() else 0L
            }
            val fraction = if (entry.info.sizeBytes > 0L) {
                (partial.toFloat() / entry.info.sizeBytes).coerceIn(0f, 0.99f)
            } else {
                0f
            }
            updateModelState(modelId, ModelInstallState.Paused(fraction))
        } else {
            updateModelState(modelId, ModelInstallState.NotInstalled)
        }
    }

    override suspend fun cancelDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
        val entry = ModelCatalog.findEntry(modelId) ?: return
        filesFor(entry.source).forEach { partFileFor(it).delete() }
        updateModelState(modelId, ModelInstallState.NotInstalled)
    }

    override suspend fun deleteModel(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
        val entry = ModelCatalog.findEntry(modelId) ?: return
        withContext(dispatchers.io) {
            when (val source = entry.source) {
                ModelSourceSpec.Bundled -> Unit
                is ModelSourceSpec.MlKitTranslation -> {
                    val tag = TranslateLanguage.fromLanguageTag(source.languageTag)
                    if (tag != null) {
                        val model = TranslateRemoteModel.Builder(tag).build()
                        runCatching { remoteModelManager.deleteDownloadedModel(model).awaitTask() }
                    }
                }
                is ModelSourceSpec.DirectDownload -> {
                    targetFileFor(source.file).delete()
                    partFileFor(source.file).delete()
                }
                is ModelSourceSpec.MultiFileDownload -> {
                    source.files.forEach { spec ->
                        // Keep shared det_v5.onnx / det_v3.onnx if another installed model still uses it.
                        val stillReferenced = ModelCatalog.entries.any { other ->
                            other.info.id != modelId &&
                                filesFor(other.source).any { it.relativeDir == spec.relativeDir && it.fileName == spec.fileName } &&
                                _models.value.firstOrNull { it.id == other.info.id }?.isReadyOffline == true
                        }
                        if (!stillReferenced) {
                            targetFileFor(spec).delete()
                            partFileFor(spec).delete()
                        }
                    }
                }
            }
            installedModelDao.deleteById(modelId)
        }
        updateModelState(modelId, ModelInstallState.NotInstalled)
    }

    fun getTessdataRootDir(): File = modelsRootDir

    fun getPaddleModelDir(relativeDir: String): File = File(modelsRootDir, relativeDir)

    private suspend fun downloadMlKitModel(
        entry: CatalogEntry,
        source: ModelSourceSpec.MlKitTranslation,
    ) {
        val tag = TranslateLanguage.fromLanguageTag(source.languageTag)
        if (tag == null) {
            updateModelState(entry.info.id, ModelInstallState.Failed("Unsupported ML Kit language tag"))
            return
        }
        updateModelState(entry.info.id, ModelInstallState.Downloading(0.15f))
        try {
            val model = TranslateRemoteModel.Builder(tag).build()
            val conditions = DownloadConditions.Builder().build()
            remoteModelManager.download(model, conditions).awaitTask()
            installedModelDao.upsert(
                InstalledModelEntity(
                    modelId = entry.info.id,
                    version = entry.info.version,
                    localPath = "mlkit://$tag",
                    sizeBytes = entry.info.sizeBytes,
                    sha256 = "mlkit-managed",
                    installedAtMillis = System.currentTimeMillis(),
                ),
            )
            updateModelState(entry.info.id, ModelInstallState.Installed)
        } catch (cancel: CancellationException) {
            updateModelState(entry.info.id, ModelInstallState.NotInstalled)
            throw cancel
        } catch (ex: Exception) {
            updateModelState(
                entry.info.id,
                ModelInstallState.Failed(ex.localizedMessage ?: "Download failed. Check internet connection."),
            )
        }
    }

    private suspend fun downloadFiles(
        entry: CatalogEntry,
        files: List<RemoteFileSpec>,
    ) = withContext(dispatchers.io) {
        val totalSpecs = files.size.coerceAtLeast(1)
        var totalSize = 0L
        var lastHash = ""

        try {
            files.forEachIndexed { index, spec ->
                val targetFile = targetFileFor(spec)
                if (!targetFile.exists() || targetFile.length() == 0L) {
                    val ok = downloadSingleResumableFile(
                        spec = spec,
                        onProgress = { fileFraction ->
                            val overall = ((index + fileFraction) / totalSpecs).coerceIn(0f, 0.99f)
                            updateModelState(entry.info.id, ModelInstallState.Downloading(overall))
                        },
                        onFailure = { reason ->
                            updateModelState(entry.info.id, ModelInstallState.Failed(reason))
                        },
                    )
                    if (!ok) return@withContext
                }
                totalSize += targetFile.length()
                lastHash = IntegrityVerifier.computeSha256(targetFile)
            }

            installedModelDao.upsert(
                InstalledModelEntity(
                    modelId = entry.info.id,
                    version = entry.info.version,
                    localPath = targetFileFor(files.first()).parentFile?.absolutePath ?: modelsRootDir.absolutePath,
                    sizeBytes = totalSize,
                    sha256 = lastHash,
                    installedAtMillis = System.currentTimeMillis(),
                ),
            )

            _models.update { list ->
                list.map {
                    if (it.id == entry.info.id) {
                        it.copy(
                            state = ModelInstallState.Installed,
                            sizeBytes = totalSize,
                            sha256 = lastHash,
                        )
                    } else {
                        it
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        }
    }

    private suspend fun downloadSingleResumableFile(
        spec: RemoteFileSpec,
        onProgress: (Float) -> Unit,
        onFailure: (String) -> Unit,
    ): Boolean = withContext(dispatchers.io) {
        val targetFile = targetFileFor(spec)
        val partFile = partFileFor(spec)
        targetFile.parentFile?.mkdirs()

        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(spec.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                if (existingBytes > 0L) {
                    setRequestProperty("Range", "bytes=$existingBytes-")
                }
            }
            connection.connect()

            val code = connection.responseCode
            val appendMode = (code == HttpURLConnection.HTTP_PARTIAL)
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                onFailure("HTTP $code downloading ${spec.fileName}")
                return@withContext false
            }

            val contentLength = connection.contentLengthLong
            val totalExpected = when {
                appendMode && contentLength > 0 -> existingBytes + contentLength
                contentLength > 0 -> contentLength
                else -> -1L
            }

            var downloaded = if (appendMode) existingBytes else 0L
            val buffer = ByteArray(16 * 1024)

            connection.inputStream.use { input ->
                FileOutputStream(partFile, appendMode).use { output ->
                    while (isActive) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val progress = if (totalExpected > 0) {
                            (downloaded.toFloat() / totalExpected).coerceIn(0f, 0.99f)
                        } else {
                            0.5f
                        }
                        onProgress(progress)
                    }
                }
            }

            if (!isActive) return@withContext false

            if (!IntegrityVerifier.verify(partFile, null)) {
                partFile.delete()
                onFailure("Downloaded file ${spec.fileName} is empty")
                return@withContext false
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (ex: Exception) {
            onFailure(ex.localizedMessage ?: "Network error downloading ${spec.fileName}")
            false
        } finally {
            connection?.disconnect()
        }
    }

    private suspend fun isMlKitDownloaded(tag: String): Boolean =
        runCatching {
            val model = TranslateRemoteModel.Builder(tag).build()
            remoteModelManager.isModelDownloaded(model).awaitTask()
        }.getOrDefault(false)

    private fun filesFor(source: ModelSourceSpec): List<RemoteFileSpec> = when (source) {
        is ModelSourceSpec.DirectDownload -> listOf(source.file)
        is ModelSourceSpec.MultiFileDownload -> source.files
        else -> emptyList()
    }

    private fun targetFileFor(spec: RemoteFileSpec): File =
        File(File(modelsRootDir, spec.relativeDir), spec.fileName)

    private fun partFileFor(spec: RemoteFileSpec): File =
        File(File(modelsRootDir, spec.relativeDir), "${spec.fileName}.part")

    private fun updateModelState(modelId: String, state: ModelInstallState) {
        _models.update { list ->
            list.map { if (it.id == modelId) it.copy(state = state) else it }
        }
    }
}
