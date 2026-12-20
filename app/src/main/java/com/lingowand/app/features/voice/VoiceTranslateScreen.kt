package com.lingowand.app.features.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.features.translator.LanguageSelectorSheet
import com.lingowand.app.ui.components.LanguagePairBar
import com.lingowand.app.ui.components.OfflinePrivacyBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceTranslateScreen(
    viewModel: VoiceTranslateViewModel,
    onBack: () -> Unit,
    onOpenModelManager: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var pickingSource by remember { mutableStateOf(false) }
    var pickingTarget by remember { mutableStateOf(false) }
    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            viewModel.toggleListening()
        } else {
            permissionDeniedMsg = "Microphone permission is required for voice input."
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Voice Translator") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    OfflinePrivacyBadge(modifier = Modifier.padding(end = 12.dp))
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                LanguagePairBar(
                    sourceCode = state.sourceLanguageCode,
                    targetCode = state.targetLanguageCode,
                    onSourceClick = { pickingSource = true },
                    onTargetClick = { pickingTarget = true },
                    onSwapClick = viewModel::swapLanguages,
                )
            }

            item {
                val badgeText = when {
                    state.speechState.onDeviceSupported -> "On-device speech recognizer ready"
                    state.speechState.recognitionAvailable -> "System speech service (offline preferred where installed)"
                    else -> "No speech service installed; manual text input enabled"
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    )
                }
            }

            permissionDeniedMsg?.let { msg ->
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = msg,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        )
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    permissionDeniedMsg = null
                                    viewModel.toggleListening()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            colors = if (state.speechState.isListening) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = if (state.speechState.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(if (state.speechState.isListening) "Listening... Tap to Stop" else "Tap to Speak")
                        }

                        if (state.speechState.partialText.isNotEmpty()) {
                            Text(
                                text = state.speechState.partialText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        state.speechState.errorMessage?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        OutlinedTextField(
                            value = state.transcriptText,
                            onValueChange = viewModel::onTranscriptChanged,
                            placeholder = { Text("Recognized speech appears here (editable)...") },
                            minLines = 3,
                            maxLines = 6,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Button(
                            onClick = viewModel::translateCurrentTranscript,
                            enabled = state.transcriptText.isNotBlank() && !state.isTranslating,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Translate Offline")
                        }
                    }
                }
            }

            state.translationOutcome?.let { outcome ->
                item {
                    when (outcome) {
                        is TranslationOutcome.Success -> {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = outcome.translatedText,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )

                                    state.ttsState.statusMessage?.let { ttsMsg ->
                                        Text(
                                            text = ttsMsg,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilledTonalButton(onClick = viewModel::playOrPauseTranslation) {
                                                Icon(
                                                    imageVector = if (state.ttsState.status == TtsPlaybackStatus.PLAYING) {
                                                        Icons.Rounded.Pause
                                                    } else {
                                                        Icons.Rounded.PlayArrow
                                                    },
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.size(4.dp))
                                                Text(
                                                    when (state.ttsState.status) {
                                                        TtsPlaybackStatus.PLAYING -> "Pause"
                                                        TtsPlaybackStatus.PAUSED -> "Resume"
                                                        TtsPlaybackStatus.IDLE -> "Speak"
                                                    },
                                                )
                                            }
                                            if (state.ttsState.status != TtsPlaybackStatus.IDLE) {
                                                OutlinedButton(onClick = viewModel::stopPlayback) {
                                                    Text("Stop")
                                                }
                                            }
                                        }

                                        Row {
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(outcome.translatedText))
                                                },
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                                            }
                                            IconButton(onClick = viewModel::toggleFavorite) {
                                                Icon(
                                                    imageVector = if (state.isFavorite) {
                                                        Icons.Rounded.Favorite
                                                    } else {
                                                        Icons.Rounded.FavoriteBorder
                                                    },
                                                    contentDescription = "Favorite",
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is TranslationOutcome.ModelUnavailable -> {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(text = outcome.reason, style = MaterialTheme.typography.bodyMedium)
                                    FilledTonalButton(onClick = onOpenModelManager) {
                                        Text("Open Model Manager")
                                    }
                                }
                            }
                        }

                        is TranslationOutcome.UnsupportedPair -> {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Text(
                                    text = outcome.reason,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                )
                            }
                        }

                        is TranslationOutcome.Error -> {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Text(
                                    text = outcome.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickingSource) {
        LanguageSelectorSheet(
            title = "Voice Input Language",
            selectedCode = state.sourceLanguageCode,
            allowAutoDetect = false,
            onSelect = { viewModel.selectSourceLanguage(it.code) },
            onDismiss = { pickingSource = false },
        )
    }

    if (pickingTarget) {
        LanguageSelectorSheet(
            title = "Voice Target Language",
            selectedCode = state.targetLanguageCode,
            allowAutoDetect = false,
            onSelect = { viewModel.selectTargetLanguage(it.code) },
            onDismiss = { pickingTarget = false },
        )
    }
}
