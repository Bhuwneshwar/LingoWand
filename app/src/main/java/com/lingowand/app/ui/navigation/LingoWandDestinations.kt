package com.lingowand.app.ui.navigation

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.ui.graphics.vector.ImageVector

enum class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    HOME("home", "Home", Icons.Rounded.Home),
    TRANSLATE("translate", "Translate", Icons.Rounded.Translate),
    CAMERA("camera", "Camera", Icons.Rounded.CameraAlt),
    HISTORY("history", "History", Icons.Rounded.History),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings),
}

object LingoWandRoutes {
    const val HOME = "home"
    const val TRANSLATE_BASE = "translate"
    const val TRANSLATE_WITH_ARG = "translate?text={text}"
    const val CAMERA = "camera"
    const val HISTORY = "history"
    const val SETTINGS = "settings"

    const val IMAGE_OCR = "image_ocr"
    const val PDF_TRANSLATE = "pdf_translate"
    const val VOICE_TRANSLATE = "voice_translate"
    const val DICTIONARY = "dictionary"
    const val MODEL_MANAGER = "model_manager"
    const val FLOATING_WAND_SETTINGS = "floating_wand_settings"
    const val PRIVACY_SETTINGS = "privacy_settings"

    fun translateRoute(prefillText: String = ""): String =
        if (prefillText.isBlank()) {
            TRANSLATE_BASE
        } else {
            "$TRANSLATE_BASE?text=${Uri.encode(prefillText)}"
        }
}
