package com.lingowand.app.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.lingowand.app.LingoWandApp
import com.lingowand.app.MainActivity
import com.lingowand.app.core.permissions.OverlayPermissionHelper
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.models.TranslationRecord
import com.lingowand.app.domain.ocr.OcrPipelineOutcome
import com.lingowand.app.features.floatingwand.MediaProjectionConsentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Foreground overlay service (`specialUse`) hosting the draggable Floating Magic Wand (🪄),
 * screen region selector, and expandable/minimizable offline translator panel.
 *
 * Primary extraction reads visible on-screen text directly via [LingoWandAccessibilityService]
 * without triggering screen recording. Optional Image OCR fallback via [ScreenCaptureService]
 * is only triggered when explicitly requested for image/canvas content.
 */
class FloatingOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.lingowand.app.action.START_FLOATING_WAND"
        const val ACTION_STOP = "com.lingowand.app.action.STOP_FLOATING_WAND"
        const val ACTION_EXECUTE_CAPTURE = "com.lingowand.app.action.EXECUTE_WAND_CAPTURE"

        private const val CHANNEL_ID = "lingowand_floating_wand"
        private const val NOTIFICATION_ID = 4101

        fun createStartIntent(context: Context): Intent =
            Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_START }

        fun createStopIntent(context: Context): Intent =
            Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_STOP }

        fun createExecuteCaptureIntent(context: Context): Intent =
            Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_EXECUTE_CAPTURE }
    }

    private sealed interface PanelExtraAction {
        data object OpenAccessibilitySettings : PanelExtraAction
        data class TriggerImageOcrFallback(val region: NormalizedScreenRegion?) : PanelExtraAction
    }

    private lateinit var windowManager: WindowManager
    private lateinit var app: LingoWandApp
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var wandView: View? = null
    private var wandParams: WindowManager.LayoutParams? = null
    private var wandStatusDot: View? = null

    private var menuView: View? = null
    private var regionOverlayView: View? = null
    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private var isPanelMinimized = false
    private var showingTranslatedTab = true
    private var lastOriginalText = ""
    private var lastTranslatedText = ""
    private var lastStatusMessage = ""
    private var lastExtraActions: List<PanelExtraAction> = emptyList()

    private var activeTaskJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as LingoWandApp
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ensureNotificationChannel()

        serviceScope.launch {
            app.container.floatingWandStateRepository.state.collect { st ->
                val accessibilityOn = LingoWandAccessibilityService.isEnabled(this@FloatingOverlayService)
                val color = when {
                    st.captureSessionActive -> Color.parseColor("#0EA5E9")
                    accessibilityOn -> Color.parseColor("#10B981")
                    else -> Color.parseColor("#94A3B8")
                }
                wandStatusDot?.background = makeCircleDrawable(
                    color,
                    strokeColor = Color.WHITE,
                    strokeWidth = dp(2),
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAllOverlaysAndServices()
                return START_NOT_STICKY
            }

            ACTION_EXECUTE_CAPTURE -> {
                if (!OverlayPermissionHelper.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val region = app.container.floatingWandStateRepository.state.value.pendingRegionToCapture
                app.container.floatingWandStateRepository.setPendingRegion(null)
                performImageOcrCaptureAndTranslate(region)
            }

            else -> {
                if (!OverlayPermissionHelper.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundCompat()
                showWandButton()
                app.container.floatingWandStateRepository.setOverlayRunning(true)
                app.container.floatingWandStateRepository.setAccessibilityEnabled(
                    LingoWandAccessibilityService.isEnabled(this),
                )
                serviceScope.launch {
                    app.container.preferencesRepository.setFloatingWandEnabled(true)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        activeTaskJob?.cancel()
        removeAllOverlayViews()
        app.container.floatingWandStateRepository.setOverlayRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopAllOverlaysAndServices() {
        activeTaskJob?.cancel()
        removeAllOverlayViews()
        startService(ScreenCaptureService.createStopIntent(this))
        app.container.floatingWandStateRepository.setOverlayRunning(false)
        serviceScope.launch {
            app.container.preferencesRepository.setFloatingWandEnabled(false)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun showWandButton() {
        if (wandView != null) return

        val sizePx = dp(56)
        val root = FrameLayout(this).apply {
            background = makeCircleDrawable(
                Color.parseColor("#0F172A"),
                strokeColor = Color.parseColor("#38BDF8"),
                strokeWidth = dp(2),
            )
            elevation = dp(8).toFloat()
        }

        val iconText = TextView(this).apply {
            text = "🪄"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
        }
        root.addView(
            iconText,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )

        val dotSize = dp(12)
        val dot = View(this).apply {
            val accessibilityOn = LingoWandAccessibilityService.isEnabled(this@FloatingOverlayService)
            background = makeCircleDrawable(
                if (accessibilityOn) Color.parseColor("#10B981") else Color.parseColor("#94A3B8"),
                strokeColor = Color.WHITE,
                strokeWidth = dp(2),
            )
        }
        wandStatusDot = dot
        val dotLp = FrameLayout.LayoutParams(dotSize, dotSize, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(4)
            marginEnd = dp(4)
        }
        root.addView(dot, dotLp)

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(220)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false

        root.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        toggleActionMenu()
                    }
                    true
                }

                else -> false
            }
        }

        wandParams = params
        wandView = root
        windowManager.addView(root, params)
    }

    private fun toggleActionMenu() {
        if (menuView != null) {
            removeMenuView()
            return
        }

        val st = app.container.floatingWandStateRepository.state.value
        val accessibilityOn = LingoWandAccessibilityService.isEnabled(this)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = makeRoundedRectDrawable(
                Color.parseColor("#0F172A"),
                radius = dp(18).toFloat(),
                strokeColor = Color.parseColor("#334155"),
                strokeWidth = dp(1),
            )
            elevation = dp(10).toFloat()
        }

        val title = TextView(this).apply {
            text = if (accessibilityOn) "🪄 Screen Reader Ready" else "🪄 LingoWand"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, 0, 0, dp(8))
        }
        container.addView(title)

        container.addView(
            makeMenuButton("Select Screen Region", Color.parseColor("#4F46E5")) {
                removeMenuView()
                showRegionSelectionOverlay()
            },
        )
        container.addView(
            makeMenuButton("Read & Translate Screen", Color.parseColor("#0EA5E9")) {
                removeMenuView()
                readScreenTextAndTranslate(region = null)
            },
        )
        if (st.captureMode == WandCaptureMode.SCREEN_READER_WITH_OCR_FALLBACK) {
            container.addView(
                makeMenuButton("Image OCR Scan (Screen)", Color.parseColor("#0F766E")) {
                    removeMenuView()
                    requestOrExecuteImageOcr(region = null)
                },
            )
        }
        if (st.captureSessionActive) {
            container.addView(
                makeMenuButton("Stop Screen Capture", Color.parseColor("#E11D48")) {
                    removeMenuView()
                    startService(ScreenCaptureService.createStopIntent(this))
                },
            )
        }
        container.addView(
            makeMenuButton("Close Floating Wand", Color.parseColor("#334155")) {
                stopAllOverlaysAndServices()
            },
        )

        val params = WindowManager.LayoutParams(
            dp(240),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
        }

        menuView = container
        windowManager.addView(container, params)
    }

    private fun showRegionSelectionOverlay() {
        if (regionOverlayView != null) return
        wandView?.visibility = View.GONE

        val root = FrameLayout(this)
        val selectorCanvas = RegionDrawView(this)
        root.addView(
            selectorCanvas,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )

        val controlsBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = makeRoundedRectDrawable(Color.parseColor("#CC0F172A"), dp(16).toFloat())
        }

        val hintLabel = TextView(this).apply {
            text = "Drag over text"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(6), 0, dp(10), 0)
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setOnClickListener {
                removeRegionOverlay()
                wandView?.visibility = View.VISIBLE
            }
        }
        val translateBtn = Button(this).apply {
            text = "Translate"
            setOnClickListener {
                val region = selectorCanvas.getNormalizedRegion()
                removeRegionOverlay()
                wandView?.visibility = View.VISIBLE
                if (region == null) {
                    Toast.makeText(this@FloatingOverlayService, "Drag a region box first", Toast.LENGTH_SHORT).show()
                } else {
                    readScreenTextAndTranslate(region)
                }
            }
        }

        controlsBar.addView(hintLabel)
        controlsBar.addView(cancelBtn)
        controlsBar.addView(translateBtn)

        val barLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ).apply {
            bottomMargin = dp(36)
        }
        root.addView(controlsBar, barLp)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )

        regionOverlayView = root
        windowManager.addView(root, params)
    }

    /**
     * Primary Option A flow: reads visible UI text directly from the foreground app via
     * [LingoWandAccessibilityService] without any screen recording.
     */
    private fun readScreenTextAndTranslate(region: NormalizedScreenRegion?) {
        activeTaskJob?.cancel()
        activeTaskJob = serviceScope.launch {
            val wandState = app.container.floatingWandStateRepository.state.value
            val accessibilityService = LingoWandAccessibilityService.activeInstance

            if (accessibilityService == null) {
                val actions = buildList {
                    add(PanelExtraAction.OpenAccessibilitySettings)
                    if (wandState.captureMode == WandCaptureMode.SCREEN_READER_WITH_OCR_FALLBACK) {
                        add(PanelExtraAction.TriggerImageOcrFallback(region))
                    }
                }
                showTranslatorPanel(
                    originalText = "",
                    translatedText = "",
                    status = "Enable LingoWand Screen Reader in Accessibility Settings to read screen text directly without screen recording.",
                    extraActions = actions,
                )
                return@launch
            }

            // Brief pause so the action menu / region overlay finishes detaching.
            delay(100L)

            val regionPx = region?.let { norm ->
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(metrics)
                ScreenRegionCropMath.toPixelRect(norm, metrics.widthPixels, metrics.heightPixels)
            }

            val extracted = accessibilityService.readVisibleScreenText(regionPx).trim()
            if (extracted.isEmpty()) {
                val actions = if (wandState.captureMode == WandCaptureMode.SCREEN_READER_WITH_OCR_FALLBACK) {
                    listOf(PanelExtraAction.TriggerImageOcrFallback(region))
                } else {
                    emptyList()
                }
                showTranslatorPanel(
                    originalText = "",
                    translatedText = "",
                    status = if (actions.isNotEmpty()) {
                        "No readable UI text nodes found here (this may be an image or canvas). You can scan it with Image OCR instead."
                    } else {
                        "No readable UI text nodes found in this area."
                    },
                    extraActions = actions,
                )
                return@launch
            }

            translateExtractedText(
                extracted = extracted,
                sourceHint = "auto",
                engineBadge = "Screen Reader",
            )
        }
    }

    private fun requestOrExecuteImageOcr(region: NormalizedScreenRegion?) {
        val captureService = ScreenCaptureService.activeInstance
        val sessionActive = app.container.floatingWandStateRepository.state.value.captureSessionActive
        if (captureService == null || !sessionActive) {
            app.container.floatingWandStateRepository.setPendingRegion(region)
            startActivity(
                MediaProjectionConsentActivity.createIntent(
                    context = this,
                    triggerCaptureAfterConsent = true,
                ),
            )
            return
        }
        performImageOcrCaptureAndTranslate(region)
    }

    private fun performImageOcrCaptureAndTranslate(region: NormalizedScreenRegion?) {
        activeTaskJob?.cancel()
        activeTaskJob = serviceScope.launch {
            val captureService = ScreenCaptureService.activeInstance
            if (captureService == null) {
                showTranslatorPanel(
                    originalText = "",
                    translatedText = "",
                    status = "Screen capture consent is required for Image OCR fallback.",
                    extraActions = listOf(PanelExtraAction.TriggerImageOcrFallback(region)),
                )
                return@launch
            }

            wandView?.visibility = View.GONE
            panelView?.visibility = View.GONE
            delay(180L)

            val frameOutcome = captureService.captureFrame(region)
            wandView?.visibility = View.VISIBLE

            when (frameOutcome) {
                ScreenCaptureService.CaptureFrameOutcome.ProtectedContent -> {
                    showTranslatorPanel(
                        originalText = "",
                        translatedText = "",
                        status = "Protected or secure screen content detected. LingoWand never bypasses FLAG_SECURE restrictions.",
                    )
                }

                ScreenCaptureService.CaptureFrameOutcome.SessionInactive -> {
                    showTranslatorPanel(
                        originalText = "",
                        translatedText = "",
                        status = "Image OCR capture session ended. Tap below to authorize again.",
                        extraActions = listOf(PanelExtraAction.TriggerImageOcrFallback(region)),
                    )
                }

                is ScreenCaptureService.CaptureFrameOutcome.Failed -> {
                    showTranslatorPanel("", "", frameOutcome.reason)
                }

                is ScreenCaptureService.CaptureFrameOutcome.Success -> {
                    showTranslatorPanel("", "", "Running offline Image OCR & translation...")
                    val bitmap = frameOutcome.bitmap
                    try {
                        val wandState = app.container.floatingWandStateRepository.state.value
                        val prefs = app.container.preferencesRepository.preferences.first()
                        val ocrOutcome = app.container.hybridOcrPipeline.recognizeBitmap(
                            bitmap = bitmap,
                            exifRotationDegrees = 0,
                            languageHints = wandState.ocrLanguageHints,
                            preset = prefs.ocrAccuracyPreset,
                        )
                        when (ocrOutcome) {
                            is OcrPipelineOutcome.ModelRequired -> showTranslatorPanel("", "", ocrOutcome.reason)
                            is OcrPipelineOutcome.Error -> showTranslatorPanel("", "", ocrOutcome.message)
                            is OcrPipelineOutcome.Success -> {
                                val extracted = ocrOutcome.result.mergedText.trim()
                                if (extracted.isEmpty()) {
                                    showTranslatorPanel("", "", "No readable text found in the scanned image.")
                                } else {
                                    val hint = ocrOutcome.result.detectedLanguages.firstOrNull()
                                        ?: wandState.ocrLanguageHints.firstOrNull()
                                        ?: "auto"
                                    translateExtractedText(
                                        extracted = extracted,
                                        sourceHint = hint,
                                        engineBadge = ocrOutcome.result.primaryEngine.displayName,
                                    )
                                }
                            }
                        }
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }
            }
        }
    }

    private suspend fun translateExtractedText(
        extracted: String,
        sourceHint: String,
        engineBadge: String,
    ) {
        val wandState = app.container.floatingWandStateRepository.state.value
        val prefs = app.container.preferencesRepository.preferences.first()
        val targetLang = wandState.targetLanguageCode

        when (
            val trOutcome = app.container.translationRepository.translateOffline(
                text = extracted,
                sourceLanguageCode = sourceHint,
                targetLanguageCode = targetLang,
                origin = TranslationOrigin.FLOATING_WAND,
            )
        ) {
            is TranslationOutcome.Success -> {
                if (prefs.autoSaveHistory) {
                    app.container.historyRepository.saveRecord(
                        TranslationRecord(
                            id = UUID.randomUUID().toString(),
                            sourceText = extracted,
                            translatedText = trOutcome.translatedText,
                            sourceLanguageCode = trOutcome.detectedSourceLanguageCode,
                            targetLanguageCode = targetLang,
                            timestampMillis = System.currentTimeMillis(),
                            origin = TranslationOrigin.FLOATING_WAND,
                        ),
                    )
                }
                showTranslatorPanel(
                    originalText = extracted,
                    translatedText = trOutcome.translatedText,
                    status = "$engineBadge · ${trOutcome.detectedSourceLanguageCode.uppercase()} → ${targetLang.uppercase()}",
                )
            }

            is TranslationOutcome.ModelUnavailable -> showTranslatorPanel(extracted, "", trOutcome.reason)
            is TranslationOutcome.UnsupportedPair -> showTranslatorPanel(extracted, "", trOutcome.reason)
            is TranslationOutcome.Error -> showTranslatorPanel(extracted, "", trOutcome.message)
        }
    }

    private fun showTranslatorPanel(
        originalText: String,
        translatedText: String,
        status: String,
        extraActions: List<PanelExtraAction> = emptyList(),
    ) {
        lastOriginalText = originalText
        lastTranslatedText = translatedText
        lastStatusMessage = status
        lastExtraActions = extraActions
        showingTranslatedTab = translatedText.isNotEmpty()
        isPanelMinimized = false
        renderPanelView()
    }

    private fun renderPanelView() {
        removePanelView()

        val captureActive = app.container.floatingWandStateRepository.state.value.captureSessionActive
        if (isPanelMinimized) {
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = makeRoundedRectDrawable(
                    Color.parseColor("#0F172A"),
                    dp(999).toFloat(),
                    strokeColor = Color.parseColor("#38BDF8"),
                    strokeWidth = dp(1),
                )
                elevation = dp(8).toFloat()
            }
            val label = TextView(this).apply {
                text = "🪄 Restore Translation"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setOnClickListener {
                    isPanelMinimized = false
                    renderPanelView()
                }
            }
            val closeBtn = TextView(this).apply {
                text = "  ✕"
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setOnClickListener { removePanelView() }
            }
            pill.addView(label)
            pill.addView(closeBtn)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(48)
            }
            panelParams = params
            panelView = pill
            windowManager.addView(pill, params)
            return
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = makeRoundedRectDrawable(
                Color.parseColor("#F8FAFC"),
                dp(20).toFloat(),
                strokeColor = Color.parseColor("#CBD5E1"),
                strokeWidth = dp(1),
            )
            elevation = dp(12).toFloat()
        }

        // Top bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(this).apply {
            text = "🪄 LingoWand"
            setTextColor(Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val minimizeBtn = TextView(this).apply {
            text = " — "
            setTextColor(Color.parseColor("#334155"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener {
                isPanelMinimized = true
                renderPanelView()
            }
        }
        val closeBtn = TextView(this).apply {
            text = " ✕ "
            setTextColor(Color.parseColor("#334155"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { removePanelView() }
        }
        header.addView(titleView)
        header.addView(minimizeBtn)
        header.addView(closeBtn)
        card.addView(header)

        // Active MediaProjection disclosure bar (only shown if Image OCR fallback session is open)
        if (captureActive) {
            val captureBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = makeRoundedRectDrawable(Color.parseColor("#DCFCE7"), dp(10).toFloat())
            }
            val indicator = TextView(this).apply {
                text = "Image OCR capture active"
                setTextColor(Color.parseColor("#166534"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val stopCapBtn = TextView(this).apply {
                text = "Stop Capture"
                setTextColor(Color.parseColor("#B91C1C"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setOnClickListener {
                    startService(ScreenCaptureService.createStopIntent(this@FloatingOverlayService))
                    renderPanelView()
                }
            }
            captureBar.addView(indicator)
            captureBar.addView(stopCapBtn)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
            card.addView(captureBar, lp)
        }

        if (lastStatusMessage.isNotEmpty()) {
            val statusTv = TextView(this).apply {
                text = lastStatusMessage
                setTextColor(Color.parseColor("#475569"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(8), 0, dp(6))
            }
            card.addView(statusTv)
        }

        lastExtraActions.forEach { action ->
            when (action) {
                PanelExtraAction.OpenAccessibilitySettings -> {
                    card.addView(
                        makeMenuButton("Enable Screen Reader", Color.parseColor("#4F46E5")) {
                            removePanelView()
                            startActivity(LingoWandAccessibilityService.createAccessibilitySettingsIntent())
                        },
                    )
                }

                is PanelExtraAction.TriggerImageOcrFallback -> {
                    card.addView(
                        makeMenuButton("Scan with Image OCR", Color.parseColor("#0EA5E9")) {
                            removePanelView()
                            requestOrExecuteImageOcr(action.region)
                        },
                    )
                }
            }
        }

        if (lastOriginalText.isNotEmpty() || lastTranslatedText.isNotEmpty()) {
            val toggleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(4), 0, dp(8))
            }
            val translatedPill = makeTabButton("Translated", active = showingTranslatedTab) {
                showingTranslatedTab = true
                renderPanelView()
            }
            val originalPill = makeTabButton("Original", active = !showingTranslatedTab) {
                showingTranslatedTab = false
                renderPanelView()
            }
            toggleRow.addView(
                translatedPill,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) },
            )
            toggleRow.addView(
                originalPill,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            card.addView(toggleRow)

            val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = true }
            val bodyText = TextView(this).apply {
                val activeBody = if (showingTranslatedTab && lastTranslatedText.isNotEmpty()) {
                    lastTranslatedText
                } else {
                    lastOriginalText.ifEmpty { lastTranslatedText }
                }
                text = activeBody
                setTextColor(Color.parseColor("#0F172A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setLineSpacing(dp(3).toFloat(), 1f)
            }
            scroll.addView(bodyText)
            card.addView(
                scroll,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(170)),
            )

            val actionsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(10), 0, 0)
            }
            val copyBtn = makeMenuButton("Copy Text", Color.parseColor("#4F46E5")) {
                val toCopy = if (showingTranslatedTab && lastTranslatedText.isNotEmpty()) {
                    lastTranslatedText
                } else {
                    lastOriginalText
                }
                val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("LingoWand", toCopy))
                Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
            }
            actionsRow.addView(copyBtn)
            card.addView(actionsRow)
        }

        val params = WindowManager.LayoutParams(
            dp(320),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
        }
        panelParams = params
        panelView = card
        windowManager.addView(card, params)
    }

    private fun makeMenuButton(label: String, bgColor: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = makeRoundedRectDrawable(bgColor, dp(12).toFloat())
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            layoutParams = lp
            setOnClickListener { onClick() }
        }

    private fun makeTabButton(label: String, active: Boolean, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(if (active) Color.WHITE else Color.parseColor("#334155"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = makeRoundedRectDrawable(
                if (active) Color.parseColor("#4F46E5") else Color.parseColor("#E2E8F0"),
                dp(10).toFloat(),
            )
            setOnClickListener { onClick() }
        }

    private fun removeAllOverlayViews() {
        removeMenuView()
        removeRegionOverlay()
        removePanelView()
        wandView?.let { runCatching { windowManager.removeView(it) } }
        wandView = null
        wandParams = null
        wandStatusDot = null
    }

    private fun removeMenuView() {
        menuView?.let { runCatching { windowManager.removeView(it) } }
        menuView = null
    }

    private fun removeRegionOverlay() {
        regionOverlayView?.let { runCatching { windowManager.removeView(it) } }
        regionOverlayView = null
    }

    private fun removePanelView() {
        panelView?.let { runCatching { windowManager.removeView(it) } }
        panelView = null
        panelParams = null
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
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
        val stopIntent = PendingIntent.getService(
            this,
            2,
            createStopIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LingoWand Magic Wand Ready")
            .setContentText("Tap the floating wand to read screen text and translate offline.")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Hide Wand", stopIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Floating Magic Wand",
            NotificationManager.IMPORTANCE_LOW,
        )
        nm.createNotificationChannel(channel)
    }

    private fun makeCircleDrawable(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidth: Int = 0,
    ) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
        if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
    }

    private fun makeRoundedRectDrawable(
        fillColor: Int,
        radius: Float,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidth: Int = 0,
    ) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(fillColor)
        if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    private class RegionDrawView(context: Context) : View(context) {
        private val dimPaint = Paint().apply { color = Color.parseColor("#66000000") }
        private val borderPaint = Paint().apply {
            color = Color.parseColor("#38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val clearFillPaint = Paint().apply {
            color = Color.parseColor("#2238BDF8")
            style = Paint.Style.FILL
        }

        private var startX = 0f
        private var startY = 0f
        private var currX = 0f
        private var currY = 0f
        private var hasRect = false

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x
                    startY = event.y
                    currX = event.x
                    currY = event.y
                    hasRect = true
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    currX = event.x
                    currY = event.y
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
            if (hasRect) {
                val rect = RectF(
                    min(startX, currX),
                    min(startY, currY),
                    max(startX, currX),
                    max(startY, currY),
                )
                canvas.drawRect(rect, clearFillPaint)
                canvas.drawRect(rect, borderPaint)
            }
        }

        fun getNormalizedRegion(): NormalizedScreenRegion? {
            if (!hasRect || width <= 0 || height <= 0) return null
            val l = min(startX, currX) / width
            val t = min(startY, currY) / height
            val r = max(startX, currX) / width
            val b = max(startY, currY) / height
            if ((r - l) < 0.03f || (b - t) < 0.02f) return null
            return NormalizedScreenRegion(l, t, r, b)
        }
    }
}
