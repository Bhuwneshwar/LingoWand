package com.lingowand.app.features.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream

/**
 * Helpers for rotating live camera frames and saving annotated translated snapshots locally.
 */
object CameraViewfinderHelper {

    fun rotateBitmapIfNeeded(source: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return source
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun saveTranslatedSnapshot(
        context: Context,
        frameBitmap: Bitmap,
        translatedText: String,
        sourceCode: String,
        targetCode: String,
    ): Result<String> = runCatching {
        val annotated = renderAnnotatedSnapshot(frameBitmap, translatedText, sourceCode, targetCode)
        try {
            val fileName = "LingoWand_Cam_${System.currentTimeMillis()}.jpg"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LingoWand")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not allocate MediaStore image entry")
                resolver.openOutputStream(uri)?.use { out ->
                    annotated.compress(Bitmap.CompressFormat.JPEG, 92, out)
                } ?: error("Could not open output stream")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Saved to Pictures/LingoWand/$fileName"
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "LingoWand")
                    .apply { mkdirs() }
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { out ->
                    annotated.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                "Saved to ${outFile.absolutePath}"
            }
        } finally {
            if (!annotated.isRecycled) annotated.recycle()
        }
    }

    private fun renderAnnotatedSnapshot(
        frame: Bitmap,
        translatedText: String,
        sourceCode: String,
        targetCode: String,
    ): Bitmap {
        val out = frame.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val bannerText = if (translatedText.isNotBlank()) {
            "[${sourceCode.uppercase()} → ${targetCode.uppercase()}] $translatedText"
        } else {
            "LingoWand Camera Capture"
        }

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (out.width * 0.032f).coerceIn(24f, 48f)
        }
        val padding = (out.width * 0.04f).toInt().coerceAtLeast(16)
        val textWidth = (out.width - padding * 2).coerceAtLeast(100)
        val layout = StaticLayout.Builder
            .obtain(bannerText, 0, bannerText.length, textPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(6)
            .build()

        val bannerHeight = layout.height + padding * 2
        val bgPaint = Paint().apply {
            color = Color.argb(200, 15, 23, 42)
        }
        val top = (out.height - bannerHeight).coerceAtLeast(0).toFloat()
        canvas.drawRect(0f, top, out.width.toFloat(), out.height.toFloat(), bgPaint)
        canvas.save()
        canvas.translate(padding.toFloat(), top + padding)
        layout.draw(canvas)
        canvas.restore()
        return out
    }
}
