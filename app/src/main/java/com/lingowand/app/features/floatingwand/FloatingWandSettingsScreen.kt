package com.lingowand.app.features.floatingwand

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.core.permissions.OverlayPermissionHelper
import com.lingowand.app.features.translator.LanguageSelectorSheet
import com.lingowand.app.services.FloatingOverlayService
import com.lingowand.app.services.LingoWandAccessibilityService
import com.lingowand.app.services.ScreenCaptureService
import com.lingowand.app.services.WandCaptureMode
import com.lingowand.app.ui.components.OfflinePrivacyBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloatingWandSettingsScreen(
    viewModel: FloatingWandViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var canDrawOverlays by remember { mutableStateOf(OverlayPermissionHelper.canDrawOverlays(context)) }
    var accessibilityEnabled by remember {
        mutableStateOf(LingoWandAccessibilityService.isEnabled(context))
    }
    var hasNotificationPerm by remember {
        mutableStateOf(OverlayPermissionHelper.hasNotificationPermission(context))
    }
    var pickingTarget by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlays = OverlayPermissionHelper.canDrawOverlays(context)
                accessibilityEnabled = LingoWandAccessibilityService.isEnabled(context)
                hasNotificationPerm = OverlayPermissionHelper.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPerm = granted
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Floating Magic Wand") },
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
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (state.overlayRunning) "Floating Wand Active" else "Floating Wand Ready",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Reads on-screen UI text directly on tap without screen recording; optional Image OCR fallback is available for images.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (!state.overlayRunning) {
                                Button(
                                    onClick = {
                                        if (canDrawOverlays) {
                                            ContextCompat.startForegroundService(
                                                context,
                                                FloatingOverlayService.createStartIntent(context),
                                            )
                                        } else {
                                            context.startActivity(
                                                OverlayPermissionHelper.createOverlaySettingsIntent(context),
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(if (canDrawOverlays) "Show Floating Wand" else "Grant Overlay Permission")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        context.startService(FloatingOverlayService.createStopIntent(context))
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Hide Floating Wand")
                                }
                            }
                        }

                        if (state.captureSessionActive) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Image OCR capture session active",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Button(
                                        onClick = {
                                            context.startService(ScreenCaptureService.createStopIntent(context))
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                        ),
                                    ) {
                                        Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text("Stop")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Permissions", style = MaterialTheme.typography.titleMedium)

                        PermissionStatusRow(
                            title = "LingoWand Screen Reader (Accessibility)",
                            granted = accessibilityEnabled,
                            actionLabel = if (accessibilityEnabled) "Enabled" else "Enable",
                            onAction = {
                                context.startActivity(
                                    LingoWandAccessibilityService.createAccessibilitySettingsIntent(),
                                )
                            },
                        )

                        PermissionStatusRow(
                            title = "Display over other apps (SYSTEM_ALERT_WINDOW)",
                            granted = canDrawOverlays,
                            actionLabel = if (canDrawOverlays) "Granted" else "Open Settings",
                            onAction = {
                                context.startActivity(
                                    OverlayPermissionHelper.createOverlaySettingsIntent(context),
                                )
                            },
                        )

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            PermissionStatusRow(
                                title = "Foreground service notifications",
                                granted = hasNotificationPerm,
                                actionLabel = if (hasNotificationPerm) "Granted" else "Allow",
                                onAction = {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Text Extraction Mode", style = MaterialTheme.typography.titleMedium)
                        WandCaptureMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = mode.label, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = mode.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilterChip(
                                    selected = state.captureMode == mode,
                                    onClick = { viewModel.setCaptureMode(mode) },
                                    label = { Text(if (state.captureMode == mode) "Active" else "Select") },
                                )
                            }
                        }
                    }
                }
            }

            item {
                val targetName = LanguageRegistry.findByCode(state.targetLanguageCode)?.displayName ?: state.targetLanguageCode
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Target Language & OCR Fallback Hints", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LanguageRegistry.priorityLanguages.forEach { lang ->
                                FilterChip(
                                    selected = lang.code in state.ocrLanguageHints,
                                    onClick = { viewModel.toggleOcrLanguageHint(lang.code) },
                                    label = { Text(lang.displayName) },
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { pickingTarget = true },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Target Language: $targetName")
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("On-Demand Reading & Privacy", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Screen Reader runs only when you tap the wand—never continuously in the background—and always skips password fields (isPassword). Optional Image OCR fallback activates only when you tap Scan with Image OCR and respects FLAG_SECURE.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (pickingTarget) {
        LanguageSelectorSheet(
            title = "Wand Target Language",
            selectedCode = state.targetLanguageCode,
            allowAutoDetect = false,
            onSelect = { viewModel.selectTargetLanguage(it.code) },
            onDismiss = { pickingTarget = false },
        )
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (granted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
        }
        FilledTonalButton(onClick = onAction, enabled = !granted) {
            Text(actionLabel)
        }
    }
}
