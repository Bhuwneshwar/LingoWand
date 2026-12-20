package com.lingowand.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.domain.models.UserPreferences
import com.lingowand.app.ui.navigation.LingoWandAppShell
import com.lingowand.app.ui.theme.LingoWandTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as LingoWandApp).container

        setContent {
            val preferences by container.preferencesRepository.preferences
                .collectAsStateWithLifecycle(initialValue = UserPreferences())

            LingoWandTheme(themePreference = preferences.themePreference) {
                LingoWandAppShell(container = container)
            }
        }
    }
}
