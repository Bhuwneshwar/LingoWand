package com.lingowand.app.features.floatingwand

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.lingowand.app.services.FloatingOverlayService
import com.lingowand.app.services.ScreenCaptureService

/**
 * Transparent activity used strictly to request user MediaProjection consent from the system
 * when activating Floating Magic Wand screen capture outside the main app UI.
 */
class MediaProjectionConsentActivity : ComponentActivity() {

    companion object {
        const val EXTRA_TRIGGER_CAPTURE_AFTER_CONSENT = "extra_trigger_capture"

        fun createIntent(context: Context, triggerCaptureAfterConsent: Boolean): Intent =
            Intent(context, MediaProjectionConsentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_TRIGGER_CAPTURE_AFTER_CONSENT, triggerCaptureAfterConsent)
            }
    }

    private var triggerCaptureAfterConsent = false

    private val projectionConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = ScreenCaptureService.createStartIntent(
                context = this,
                resultCode = result.resultCode,
                data = result.data!!,
            )
            ContextCompat.startForegroundService(this, serviceIntent)
            if (triggerCaptureAfterConsent) {
                startService(FloatingOverlayService.createExecuteCaptureIntent(this))
            }
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        triggerCaptureAfterConsent = intent.getBooleanExtra(EXTRA_TRIGGER_CAPTURE_AFTER_CONSENT, false)
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionConsentLauncher.launch(manager.createScreenCaptureIntent())
    }
}
