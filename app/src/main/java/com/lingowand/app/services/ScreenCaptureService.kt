package com.lingowand.app.services

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.lingowand.app.LingoWandApp
import com.lingowand.app.MainActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Foreground service (`mediaProjection`) managing user-consented screen capture.
 * - Never starts without explicit MediaProjection consent.
 * - Always shows an active capture notification with a Stop Capture action.
 * - Respects OS FLAG_SECURE restrictions (never attempts to bypass protected surfaces).
 */
class ScreenCaptureService : Service() {

    companion object {
        const val ACTION_START_CAPTURE = "com.lingowand.app.action.START_MEDIA_PROJECTION"
        const val ACTION_STOP_CAPTURE = "com.lingowand.app.action.STOP_MEDIA_PROJECTION"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val CHANNEL_ID = "lingowand_screen_capture"
        private const val NOTIFICATION_ID = 4102

        @Volatile
        var activeInstance: ScreenCaptureService? = null
            private set

        fun createStartIntent(
            context: Context,
            resultCode: Int,
            data: Intent,
        ): Intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ACTION_START_CAPTURE
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_RESULT_DATA, data)
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP_CAPTURE
            }
    }

    sealed interface CaptureFrameOutcome {
        data class Success(val bitmap: Bitmap) : CaptureFrameOutcome
        data object ProtectedContent : CaptureFrameOutcome
        data object SessionInactive : CaptureFrameOutcome
        data class Failed(val reason: String) : CaptureFrameOutcome
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var screenWidth = 0
    private var screenHeight = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            cleanupProjectionResources()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_CAPTURE -> {
                cleanupProjectionResources()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_CAPTURE -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                if (resultCode != Activity.RESULT_OK || data == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundCompat()
                initializeProjection(resultCode, data)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cleanupProjectionResources()
        activeInstance = null
        super.onDestroy()
    }

    suspend fun captureFrame(region: NormalizedScreenRegion?): CaptureFrameOutcome {
        val reader = imageReader ?: return CaptureFrameOutcome.SessionInactive
        if (mediaProjection == null || virtualDisplay == null) {
            return CaptureFrameOutcome.SessionInactive
        }

        // Wait briefly for any overlay prompt to hide, then acquire a fresh frame.
        val image: Image = withTimeoutOrNull(1_500L) {
            suspendCancellableCoroutine<Image?> { cont ->
                var attempts = 0
                val poller = object : Runnable {
                    override fun run() {
                        if (!cont.isActive) return
                        val acquired = runCatching { reader.acquireLatestImage() }.getOrNull()
                        if (acquired != null) {
                            cont.resume(acquired)
                        } else if (attempts++ < 15) {
                            mainHandler.postDelayed(this, 60L)
                        } else {
                            cont.resume(null)
                        }
                    }
                }
                mainHandler.postDelayed(poller, 140L)
                cont.invokeOnCancellation { mainHandler.removeCallbacks(poller) }
            }
        } ?: return CaptureFrameOutcome.Failed("Timed out waiting for screen frame. Try again.")

        return image.use { img ->
            val planes = img.planes
            if (planes.isEmpty()) {
                return@use CaptureFrameOutcome.Failed("Captured frame contained no image planes.")
            }
            val plane = planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * screenWidth

            val fullBitmap = Bitmap.createBitmap(
                screenWidth + rowPadding / pixelStride,
                screenHeight,
                Bitmap.Config.ARGB_8888,
            )
            try {
                fullBitmap.copyPixelsFromBuffer(buffer)
                val exactBitmap = Bitmap.createBitmap(fullBitmap, 0, 0, screenWidth, screenHeight)
                fullBitmap.recycle()

                val cropped = if (region != null) {
                    val rect = ScreenRegionCropMath.toPixelRect(region, exactBitmap.width, exactBitmap.height)
                    Bitmap.createBitmap(exactBitmap, rect.left, rect.top, rect.width, rect.height).also {
                        exactBitmap.recycle()
                    }
                } else {
                    exactBitmap
                }

                if (isLikelyProtectedBlackFrame(cropped)) {
                    cropped.recycle()
                    CaptureFrameOutcome.ProtectedContent
                } else {
                    CaptureFrameOutcome.Success(cropped)
                }
            } catch (oom: OutOfMemoryError) {
                CaptureFrameOutcome.Failed("Insufficient memory to process screen capture.")
            }
        }
    }

    private fun isLikelyProtectedBlackFrame(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 16).coerceAtLeast(1)
        val stepY = (bitmap.height / 16).coerceAtLeast(1)
        val samples = ArrayList<Int>(256)
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                samples += bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return ScreenRegionCropMath.isUniformBlackFrame(samples.toIntArray())
    }

    private fun initializeProjection(resultCode: Int, data: Intent) {
        cleanupProjectionResources()

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data) ?: run {
            stopSelf()
            return
        }
        mediaProjection = projection
        projection.registerCallback(projectionCallback, mainHandler)

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels.coerceAtLeast(320)
        screenHeight = metrics.heightPixels.coerceAtLeast(320)
        val densityDpi = metrics.densityDpi

        val reader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "LingoWandScreenCapture",
            screenWidth,
            screenHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler,
        )

        (application as LingoWandApp).container.floatingWandStateRepository.setCaptureSessionActive(true)
    }

    private fun cleanupProjectionResources() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        (application as LingoWandApp).container.floatingWandStateRepository.setCaptureSessionActive(false)
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopCaptureIntent = PendingIntent.getService(
            this,
            1,
            createStopIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LingoWand Screen Capture Active")
            .setContentText("Captures only when you tap the magic wand. Protected screens remain private.")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop Capture", stopCaptureIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Screen Capture for Wand Translation",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Indicates when user-consented screen capture is active for the Floating Magic Wand."
        }
        nm.createNotificationChannel(channel)
    }
}
