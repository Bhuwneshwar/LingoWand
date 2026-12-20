package com.lingowand.app.services

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.lingowand.app.LingoWandApp

/**
 * On-demand Accessibility screen text reader for the Floating Magic Wand.
 *
 * Strictly privacy-preserving:
 * - Does NOT monitor or record background events.
 * - Traverses visible UI nodes ONLY when the user explicitly taps the wand.
 * - Skips password fields (`isPassword == true`) and LingoWand's own overlay windows.
 */
class LingoWandAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var activeInstance: LingoWandAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (activeInstance != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val expected = ComponentName(context, LingoWandAccessibilityService::class.java)
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = ComponentName.unflattenFromString(splitter.next())
                if (component == expected) return true
            }
            return false
        }

        fun createAccessibilitySettingsIntent(): Intent =
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        (application as? LingoWandApp)
            ?.container
            ?.floatingWandStateRepository
            ?.setAccessibilityEnabled(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally a no-op: LingoWand never logs or monitors app events continuously.
    }

    override fun onInterrupt() {
        // No continuous state to interrupt.
    }

    override fun onDestroy() {
        activeInstance = null
        (application as? LingoWandApp)
            ?.container
            ?.floatingWandStateRepository
            ?.setAccessibilityEnabled(false)
        super.onDestroy()
    }

    /**
     * Extracts visible non-password text from active application windows, optionally filtered
     * to [regionPx] in screen coordinates.
     */
    fun readVisibleScreenText(regionPx: PixelRect?): String {
        val collected = mutableListOf<ScreenTextNode>()
        val ownPackage = packageName

        val windowList = windows
        if (windowList.isNotEmpty()) {
            for (win in windowList) {
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION &&
                    win.type != AccessibilityWindowInfo.TYPE_SYSTEM
                ) {
                    continue
                }
                val root = win.root ?: continue
                try {
                    if (root.packageName?.toString() != ownPackage) {
                        traverseNode(root, ownPackage, collected)
                    }
                } finally {
                    recycleLegacy(root)
                }
            }
        } else {
            val root = rootInActiveWindow
            if (root != null) {
                try {
                    if (root.packageName?.toString() != ownPackage) {
                        traverseNode(root, ownPackage, collected)
                    }
                } finally {
                    recycleLegacy(root)
                }
            }
        }

        return ScreenTextExtractor.extractReadableText(
            nodes = collected,
            regionPx = regionPx,
            excludedPackage = ownPackage,
        )
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        ownPackage: String,
        out: MutableList<ScreenTextNode>,
    ) {
        val pkg = node.packageName?.toString().orEmpty()
        if (pkg == ownPackage) return

        val isPassword = node.isPassword
        val isVisible = node.isVisibleToUser

        if (!isPassword && isVisible) {
            val textStr = node.text?.toString()?.trim().orEmpty()
            val contentDesc = if (textStr.isEmpty() && node.childCount == 0) {
                node.contentDescription?.toString()?.trim().orEmpty()
            } else {
                ""
            }
            val effectiveText = textStr.ifEmpty { contentDesc }
            if (effectiveText.isNotEmpty()) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                out += ScreenTextNode(
                    text = effectiveText,
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                    isPassword = false,
                    isVisible = true,
                    packageName = pkg,
                )
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            try {
                traverseNode(child, ownPackage, out)
            } finally {
                recycleLegacy(child)
            }
        }
    }

    private fun recycleLegacy(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            runCatching { node.recycle() }
        }
    }
}
