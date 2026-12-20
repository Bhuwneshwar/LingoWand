package com.lingowand.app.features.pdf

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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.features.translator.LanguageSelectorSheet
import com.lingowand.app.ui.components.OfflinePrivacyBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfTranslateScreen(
    viewModel: PdfTranslateViewModel,
    onBack: () -> Unit,
    onOpenModelManager: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var pickingTarget by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }

    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importPdf(uri)
        }
    }

    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportToUri(context, uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PDF Translator") },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Import PDF")
                    }

                    val targetName = LanguageRegistry.findByCode(state.targetLanguageCode)?.displayName
                        ?: state.targetLanguageCode
                    OutlinedButton(
                        onClick = { pickingTarget = true },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("→ $targetName")
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "OCR Hints (used automatically for scanned PDF pages)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                }
            }

            if (state.isBusy) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = state.progressLabel ?: "Processing...",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                TextButton(onClick = viewModel::cancelProcessing) {
                                    Text("Cancel")
                                }
                            }
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            state.statusMessage?.let { msg ->
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        )
                    }
                }
            }

            state.ocrModelRequiredReason?.let { reason ->
                item {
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
                            Text(text = reason, style = MaterialTheme.typography.bodyMedium)
                            FilledTonalButton(onClick = onOpenModelManager) {
                                Text("Open Model Manager")
                            }
                        }
                    }
                }
            }

            if (state.pageCount == 0 && !state.isBusy) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Offline Streaming PDF Translator", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Extracts embedded text page-by-page without loading large PDFs into RAM, and automatically falls back to Hybrid OCR on scanned pages.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (state.pageCount > 0) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = state.documentName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { viewModel.goToPage(state.currentPageIndex - 1) },
                                    enabled = state.currentPageIndex > 0 && !state.isBusy,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous page")
                                }
                                Text(
                                    text = "Page ${state.currentPageIndex + 1} of ${state.pageCount}",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                IconButton(
                                    onClick = { viewModel.goToPage(state.currentPageIndex + 1) },
                                    enabled = state.currentPageIndex < state.pageCount - 1 && !state.isBusy,
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next page")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = viewModel::translateCurrentPage,
                                    enabled = !state.isBusy,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Translate Page")
                                }
                                OutlinedButton(
                                    onClick = viewModel::translateAllPagesStreaming,
                                    enabled = !state.isBusy,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Translate All")
                                }
                            }

                            if (state.pages.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        val suggested = state.documentName.removeSuffix(".pdf") + "_translated.txt"
                                        exportTxtLauncher.launch(suggested)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Export Translated Text (.txt)")
                                }
                            }
                        }
                    }
                }

                state.errorOutcome?.let { err ->
                    item {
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
                                val text = when (err) {
                                    is TranslationOutcome.ModelUnavailable -> err.reason
                                    is TranslationOutcome.UnsupportedPair -> err.reason
                                    is TranslationOutcome.Error -> err.message
                                    is TranslationOutcome.Success -> ""
                                }
                                Text(text = text, style = MaterialTheme.typography.bodyMedium)
                                if (err is TranslationOutcome.ModelUnavailable) {
                                    FilledTonalButton(onClick = onOpenModelManager) {
                                        Text("Open Model Manager")
                                    }
                                }
                            }
                        }
                    }
                }

                state.currentPageState?.let { page ->
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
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
                                    Text(
                                        text = "Page ${page.pageNumber} · ${page.method.label}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    val activeText = if (showOriginal || page.translatedText == null) {
                                        page.originalText
                                    } else {
                                        page.translatedText
                                    }
                                    IconButton(
                                        onClick = { clipboard.setText(AnnotatedString(activeText)) },
                                        enabled = activeText.isNotBlank(),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy text")
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = !showOriginal,
                                        onClick = { showOriginal = false },
                                        label = { Text("Translated") },
                                    )
                                    FilterChip(
                                        selected = showOriginal,
                                        onClick = { showOriginal = true },
                                        label = { Text("Original") },
                                    )
                                }

                                val display = when {
                                    showOriginal -> page.originalText.ifBlank { "(No text on this page)" }
                                    page.translatedText != null -> page.translatedText.ifBlank { "(No text on this page)" }
                                    else -> page.originalText.ifBlank { "(No text on this page)" }
                                }
                                Text(text = display, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickingTarget) {
        LanguageSelectorSheet(
            title = "PDF Target Language",
            selectedCode = state.targetLanguageCode,
            allowAutoDetect = false,
            onSelect = { viewModel.selectTargetLanguage(it.code) },
            onDismiss = { pickingTarget = false },
        )
    }
}
