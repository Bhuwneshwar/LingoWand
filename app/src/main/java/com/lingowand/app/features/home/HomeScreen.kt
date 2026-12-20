package com.lingowand.app.features.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.R
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.features.translator.LanguageSelectorSheet
import com.lingowand.app.ui.components.FeatureToolCard
import com.lingowand.app.ui.components.LanguagePairBar
import com.lingowand.app.ui.components.OfflinePrivacyBadge
import com.lingowand.app.ui.components.SectionHeader
import com.lingowand.app.ui.components.formatMegabytes

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenTranslate: (String) -> Unit,
    onOpenImageOcr: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenFloatingWand: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenDictionary: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenModelManager: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pickingSource by remember { mutableStateOf(false) }
    var pickingTarget by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            HomeHeader()
        }

        item {
            QuickTranslateCard(
                state = state,
                onTextChange = viewModel::onQuickTextChanged,
                onPickSource = { pickingSource = true },
                onPickTarget = { pickingTarget = true },
                onSwap = viewModel::swapLanguages,
                onTranslate = viewModel::translateQuickText,
                onOpenFullTranslator = { onOpenTranslate(state.quickInputText) },
                onOpenModelManager = onOpenModelManager,
            )
        }

        item {
            SectionHeader(title = "Offline Tools")
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FeatureToolCard(
                        title = "Image OCR",
                        subtitle = "Gallery, screenshots & scans",
                        icon = Icons.Rounded.ImageSearch,
                        badge = "Hybrid OCR",
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenImageOcr,
                        modifier = Modifier.weight(1f),
                    )
                    FeatureToolCard(
                        title = "Live Camera",
                        subtitle = "Real-time viewfinder OCR",
                        icon = Icons.Rounded.CameraAlt,
                        badge = "CameraX",
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenCamera,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FeatureToolCard(
                        title = "Magic Wand",
                        subtitle = if (state.floatingWandEnabled) {
                            "Floating overlay active"
                        } else {
                            "Screen region overlay"
                        },
                        icon = Icons.Rounded.AutoFixHigh,
                        badge = "Overlay",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenFloatingWand,
                        modifier = Modifier.weight(1f),
                    )
                    FeatureToolCard(
                        title = "PDF Translator",
                        subtitle = "Embedded & scanned docs",
                        icon = Icons.Rounded.PictureAsPdf,
                        badge = "Local",
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenPdf,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenVoice,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Voice")
                    }
                    OutlinedButton(
                        onClick = onOpenDictionary,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Book,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Dictionary")
                    }
                }
            }
        }

        item {
            ModelStatusSummaryCard(
                state = state,
                onManageModels = onOpenModelManager,
            )
        }

        item {
            SectionHeader(
                title = "Recent Translations",
                actionLabel = if (state.recentTranslations.isNotEmpty()) "View all" else null,
                onActionClick = onOpenHistory,
            )
        }

        if (state.recentTranslations.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    ),
                ) {
                    Text(
                        text = "No saved translations yet. Translations stay strictly on your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(state.recentTranslations, key = { it.id }) { record ->
                Card(
                    onClick = onOpenHistory,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "${record.sourceLanguageCode.uppercase()} → ${record.targetLanguageCode.uppercase()} · ${record.origin.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = record.sourceText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = record.translatedText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    if (pickingSource) {
        LanguageSelectorSheet(
            title = "Source Language",
            selectedCode = state.sourceLanguageCode,
            allowAutoDetect = true,
            onSelect = { viewModel.onSourceLanguageSelected(it.code) },
            onDismiss = { pickingSource = false },
        )
    }

    if (pickingTarget) {
        LanguageSelectorSheet(
            title = "Target Language",
            selectedCode = state.targetLanguageCode,
            allowAutoDetect = false,
            onSelect = { viewModel.onTargetLanguageSelected(it.code) },
            onDismiss = { pickingTarget = false },
        )
    }
}

@Composable
private fun HomeHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OfflinePrivacyBadge()
    }
}

@Composable
private fun QuickTranslateCard(
    state: HomeUiState,
    onTextChange: (String) -> Unit,
    onPickSource: () -> Unit,
    onPickTarget: () -> Unit,
    onSwap: () -> Unit,
    onTranslate: () -> Unit,
    onOpenFullTranslator: () -> Unit,
    onOpenModelManager: () -> Unit,
) {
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Quick Text Translation",
                    style = MaterialTheme.typography.titleMedium,
                )
                FilledTonalButton(onClick = onOpenFullTranslator) {
                    Text("Expand", style = MaterialTheme.typography.labelMedium)
                }
            }

            LanguagePairBar(
                sourceCode = state.sourceLanguageCode,
                targetCode = state.targetLanguageCode,
                onSourceClick = onPickSource,
                onTargetClick = onPickTarget,
                onSwapClick = onSwap,
            )

            OutlinedTextField(
                value = state.quickInputText,
                onValueChange = onTextChange,
                placeholder = { Text("Enter or paste text to translate offline...") },
                minLines = 3,
                maxLines = 5,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onTranslate,
                    enabled = state.quickInputText.isNotBlank() && !state.isTranslating,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (state.isTranslating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                    }
                    Text("Translate Offline")
                }
            }

            state.quickOutcome?.let { outcome ->
                QuickOutcomeBanner(
                    outcome = outcome,
                    onOpenModelManager = onOpenModelManager,
                )
            }
        }
    }
}

@Composable
private fun QuickOutcomeBanner(
    outcome: TranslationOutcome,
    onOpenModelManager: () -> Unit,
) {
    when (outcome) {
        is TranslationOutcome.Success -> {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
            ) {
                Text(
                    text = outcome.translatedText,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                )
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
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = outcome.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun ModelStatusSummaryCard(
    state: HomeUiState,
    onManageModels: () -> Unit,
) {
    val totalInstalledBytes = state.models.filter { it.isReadyOffline }.sumOf { it.sizeBytes }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = "Offline Models",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "${state.readyModelsCount} of ${state.totalModelsCount} packs ready · ${formatMegabytes(totalInstalledBytes)} on device",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                LanguageRegistry.priorityLanguages.forEach { lang ->
                    val hasReadyModel = state.models.any {
                        it.isReadyOffline && lang.code in it.supportedLanguageCodes
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (hasReadyModel) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ) {
                        Text(
                            text = lang.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasReadyModel) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            FilledTonalButton(
                onClick = onManageModels,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Manage Offline Models")
            }
        }
    }
}
