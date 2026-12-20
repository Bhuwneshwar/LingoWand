package com.lingowand.app.features.image

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.domain.models.HybridOcrResult
import com.lingowand.app.domain.models.OcrBlock
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.ocr.OcrPipelineOutcome
import com.lingowand.app.features.translator.LanguageSelectorSheet
import com.lingowand.app.ui.components.OfflinePrivacyBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageOcrScreen(
    viewModel: ImageOcrViewModel,
    onBack: () -> Unit,
    onOpenModelManager: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var pickingTarget by remember { mutableStateOf(false) }
    var forceSideBySide by remember { mutableStateOf(false) }
    var showPrepDetails by remember { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            permissionMessage = null
            viewModel.onImageSelected(uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            permissionMessage = null
            viewModel.onImageSelected(uri)
        }
    }

    val launchCameraCapture = {
        val file = viewModel.createCameraCaptureFile()
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            permissionMessage = "Camera permission is required to scan documents with the camera. You can still import images or screenshots from Gallery."
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Image OCR Translator") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.previewBitmap != null) {
                        IconButton(onClick = { forceSideBySide = !forceSideBySide }) {
                            Icon(
                                imageVector = if (forceSideBySide) Icons.Rounded.ViewAgenda else Icons.AutoMirrored.Rounded.ViewSidebar,
                                contentDescription = "Toggle side-by-side layout",
                            )
                        }
                        IconButton(onClick = viewModel::clearImage) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear image")
                        }
                    }
                    OfflinePrivacyBadge(modifier = Modifier.padding(end = 12.dp))
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SourceCaptureBar(
                    onPickFromGallery = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onCaptureCamera = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            launchCameraCapture()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                )
            }

            item {
                OcrScriptHintsRow(
                    selectedCodes = state.ocrLanguageHints,
                    onToggleCode = viewModel::toggleOcrLanguageHint,
                )
            }

            permissionMessage?.let { msg ->
                item {
                    NoticeBanner(text = msg, isError = true)
                }
            }

            state.errorMessage?.let { msg ->
                item {
                    NoticeBanner(text = msg, isError = true)
                }
            }

            if (state.previewBitmap == null) {
                item {
                    EmptyImagePromptCard()
                }
            } else {
                item {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val useSideBySide = forceSideBySide || maxWidth >= 680.dp
                        if (useSideBySide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                OriginalImageReferenceCard(
                                    bitmap = state.previewBitmap!!,
                                    blocks = state.hybridResult?.blocks.orEmpty(),
                                    selectedBlockIds = state.selectedBlockIds,
                                    isRunningOcr = state.isRunningOcr,
                                    onToggleBlock = viewModel::toggleBlockSelection,
                                    onCancelOcr = viewModel::cancelOcr,
                                    modifier = Modifier.weight(1f),
                                )
                                OcrEditorCard(
                                    state = state,
                                    onEditedTextChange = viewModel::onEditedTextChange,
                                    onCopyExtracted = {
                                        clipboard.setText(AnnotatedString(state.editedText))
                                    },
                                    onRerunOcr = viewModel::rerunOcr,
                                    onToggleBlock = viewModel::toggleBlockSelection,
                                    onSelectAllBlocks = viewModel::selectAllBlocks,
                                    onClearBlockSelection = viewModel::clearBlockSelection,
                                    onOpenModelManager = onOpenModelManager,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                OriginalImageReferenceCard(
                                    bitmap = state.previewBitmap!!,
                                    blocks = state.hybridResult?.blocks.orEmpty(),
                                    selectedBlockIds = state.selectedBlockIds,
                                    isRunningOcr = state.isRunningOcr,
                                    onToggleBlock = viewModel::toggleBlockSelection,
                                    onCancelOcr = viewModel::cancelOcr,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OcrEditorCard(
                                    state = state,
                                    onEditedTextChange = viewModel::onEditedTextChange,
                                    onCopyExtracted = {
                                        clipboard.setText(AnnotatedString(state.editedText))
                                    },
                                    onRerunOcr = viewModel::rerunOcr,
                                    onToggleBlock = viewModel::toggleBlockSelection,
                                    onSelectAllBlocks = viewModel::selectAllBlocks,
                                    onClearBlockSelection = viewModel::clearBlockSelection,
                                    onOpenModelManager = onOpenModelManager,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            state.hybridResult?.let { result ->
                item {
                    OcrValidationAndDiagnosticsCard(
                        result = result,
                        showPrepDetails = showPrepDetails,
                        onTogglePrepDetails = { showPrepDetails = !showPrepDetails },
                        onApplyReplacement = viewModel::applyUncertainAlternative,
                    )
                }
            }

            if (state.editedText.isNotBlank()) {
                item {
                    TranslateSectionCard(
                        state = state,
                        onPickTarget = { pickingTarget = true },
                        onTranslate = viewModel::translateRecognizedText,
                        onCopyTranslated = { text ->
                            clipboard.setText(AnnotatedString(text))
                        },
                        onShareTranslated = { text ->
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, text)
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share translation"))
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenModelManager = onOpenModelManager,
                    )
                }
            }
        }
    }

    if (pickingTarget) {
        LanguageSelectorSheet(
            title = "Translate OCR Text To",
            selectedCode = state.targetLanguageCode,
            allowAutoDetect = false,
            onSelect = { viewModel.selectTargetLanguage(it.code) },
            onDismiss = { pickingTarget = false },
        )
    }
}

@Composable
private fun SourceCaptureBar(
    onPickFromGallery: () -> Unit,
    onCaptureCamera: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FilledTonalButton(
            onClick = onPickFromGallery,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("Gallery / Screenshot", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = onCaptureCamera,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("Camera Scan", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun OcrScriptHintsRow(
    selectedCodes: List<String>,
    onToggleCode: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "OCR Language Hints (select multiple for mixed documents)",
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
                    selected = lang.code in selectedCodes,
                    onClick = { onToggleCode(lang.code) },
                    label = { Text("${lang.displayName} (${lang.scriptFamily.displayName})") },
                )
            }
        }
    }
}

@Composable
private fun EmptyImagePromptCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Import an image, screenshot, or printed document",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "LingoWand runs 14-stage preprocessing and routes across PaddleOCR, ML Kit v2, and Tesseract locally on your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OriginalImageReferenceCard(
    bitmap: Bitmap,
    blocks: List<OcrBlock>,
    selectedBlockIds: Set<String>,
    isRunningOcr: Boolean,
    onToggleBlock: (String) -> Unit,
    onCancelOcr: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val imageAspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.4f, 2.5f)
    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.secondary

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (blocks.isNotEmpty()) {
                        "Original Image (tap regions to select)"
                    } else {
                        "Original Image"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
                if (isRunningOcr) {
                    TextButton(onClick = onCancelOcr) {
                        Text("Cancel")
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(imageAspect),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Original reference image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )

                if (blocks.isNotEmpty()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(blocks, bitmap.width, bitmap.height) {
                                detectTapGestures { tap ->
                                    val sx = size.width.toFloat() / bitmap.width.coerceAtLeast(1)
                                    val sy = size.height.toFloat() / bitmap.height.coerceAtLeast(1)
                                    val hit = blocks.firstOrNull { blk ->
                                        val left = blk.box.left * sx
                                        val top = blk.box.top * sy
                                        val right = blk.box.right * sx
                                        val bottom = blk.box.bottom * sy
                                        tap.x in left..right && tap.y in top..bottom
                                    }
                                    if (hit != null) {
                                        onToggleBlock(hit.id)
                                    }
                                }
                            },
                    ) {
                        val sx = size.width / bitmap.width.coerceAtLeast(1)
                        val sy = size.height / bitmap.height.coerceAtLeast(1)
                        blocks.forEach { blk ->
                            val isSelected = blk.id in selectedBlockIds
                            val color = if (isSelected) primaryColor else outlineColor.copy(alpha = 0.55f)
                            val topLeft = Offset(blk.box.left * sx, blk.box.top * sy)
                            val rectSize = Size(
                                width = (blk.box.width * sx).coerceAtLeast(4f),
                                height = (blk.box.height * sy).coerceAtLeast(4f),
                            )
                            drawRect(
                                color = color.copy(alpha = if (isSelected) 0.16f else 0.05f),
                                topLeft = topLeft,
                                size = rectSize,
                            )
                            drawRect(
                                color = color,
                                topLeft = topLeft,
                                size = rectSize,
                                style = Stroke(width = if (isSelected) 4f else 2f),
                            )
                        }
                    }
                }

                if (isRunningOcr) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Text("Running offline OCR...", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OcrEditorCard(
    state: ImageOcrUiState,
    onEditedTextChange: (String) -> Unit,
    onCopyExtracted: () -> Unit,
    onRerunOcr: () -> Unit,
    onToggleBlock: (String) -> Unit,
    onSelectAllBlocks: () -> Unit,
    onClearBlockSelection: () -> Unit,
    onOpenModelManager: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Extracted Text (Editable)",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row {
                    IconButton(onClick = onRerunOcr, enabled = !state.isRunningOcr) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-run OCR")
                    }
                    IconButton(onClick = onCopyExtracted, enabled = state.editedText.isNotBlank()) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy extracted text")
                    }
                }
            }

            when (val outcome = state.ocrOutcome) {
                is OcrPipelineOutcome.ModelRequired -> {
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
                            Text(text = outcome.reason, style = MaterialTheme.typography.bodyMedium)
                            FilledTonalButton(onClick = onOpenModelManager) {
                                Text("Download OCR Model")
                            }
                        }
                    }
                }

                is OcrPipelineOutcome.Error -> {
                    NoticeBanner(text = outcome.message, isError = true)
                }

                else -> Unit
            }

            val blocks = state.hybridResult?.blocks.orEmpty()
            if (blocks.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Paragraph Regions (${state.selectedBlockIds.size}/${blocks.size} selected)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row {
                        TextButton(onClick = onSelectAllBlocks) { Text("All") }
                        TextButton(onClick = onClearBlockSelection) { Text("None") }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    blocks.forEachIndexed { idx, blk ->
                        val preview = blk.text.lineSequence().firstOrNull().orEmpty().take(18)
                        FilterChip(
                            selected = blk.id in state.selectedBlockIds,
                            onClick = { onToggleBlock(blk.id) },
                            label = { Text("P${idx + 1}: $preview") },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.editedText,
                onValueChange = onEditedTextChange,
                placeholder = { Text("Recognized text will appear here for review and editing...") },
                minLines = 5,
                maxLines = 12,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OcrValidationAndDiagnosticsCard(
    result: HybridOcrResult,
    showPrepDetails: Boolean,
    onTogglePrepDetails: () -> Unit,
    onApplyReplacement: (com.lingowand.app.domain.models.UncertainWord, String) -> Unit,
) {
    val report = result.validationReport
    val metrics = result.qualityMetrics
    val meanConf = report.engineOutputs.firstOrNull { it.engineId == result.primaryEngine }?.meanConfidence

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
                    text = "OCR Quality & Validation",
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onTogglePrepDetails) {
                    Text(if (showPrepDetails) "Hide pipeline" else "Pipeline (${metrics.appliedSteps.size})")
                }
            }

            val confText = meanConf?.let { "${(it * 100).toInt()}% confidence" } ?: "Confidence not exposed by engine"
            val agreeText = report.agreementRatio?.let { " · ${(it * 100).toInt()}% engine agreement" }.orEmpty()
            Text(
                text = "Primary: ${result.primaryEngine.displayName} · $confText$agreeText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (metrics.isBlurry) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Low image sharpness detected (blur variance ${"%.1f".format(metrics.blurLaplacianVariance)}). Verify flagged words.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (showPrepDetails) {
                Text(
                    text = metrics.appliedSteps.joinToString(" → "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (report.uncertainWords.isNotEmpty()) {
                Text(
                    text = "Uncertain Words (${report.uncertainWords.size})",
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    report.uncertainWords.take(12).forEach { uncertain ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text(
                                    text = uncertain.word,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = uncertain.reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (uncertain.alternatives.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        uncertain.alternatives.forEach { alt ->
                                            TextButton(
                                                onClick = { onApplyReplacement(uncertain, alt) },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                            ) {
                                                Text("Use \"$alt\"")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslateSectionCard(
    state: ImageOcrUiState,
    onPickTarget: () -> Unit,
    onTranslate: () -> Unit,
    onCopyTranslated: (String) -> Unit,
    onShareTranslated: (String) -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenModelManager: () -> Unit,
) {
    val targetLangName = LanguageRegistry.findByCode(state.targetLanguageCode)?.displayName ?: state.targetLanguageCode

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
                OutlinedButton(onClick = onPickTarget, shape = RoundedCornerShape(12.dp)) {
                    Text("Target: $targetLangName")
                }
                Button(
                    onClick = onTranslate,
                    enabled = state.textQueuedForTranslation.isNotBlank() && !state.isTranslating,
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
                    Text(
                        if (state.hybridResult != null &&
                            state.selectedBlockIds.isNotEmpty() &&
                            state.selectedBlockIds.size < state.hybridResult!!.blocks.size
                        ) {
                            "Translate Selected (${state.selectedBlockIds.size})"
                        } else {
                            "Translate Offline"
                        },
                    )
                }
            }

            state.translationOutcome?.let { outcome ->
                when (outcome) {
                    is TranslationOutcome.Success -> {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Translated (${outcome.detectedSourceLanguageCode.uppercase()} → ${state.targetLanguageCode.uppercase()})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = outcome.translatedText,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    IconButton(onClick = { onCopyTranslated(outcome.translatedText) }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy translation")
                                    }
                                    IconButton(onClick = { onShareTranslated(outcome.translatedText) }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share translation")
                                    }
                                    IconButton(onClick = onToggleFavorite) {
                                        Icon(
                                            imageVector = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = "Save to favorites",
                                        )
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
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(text = outcome.reason, style = MaterialTheme.typography.bodyMedium)
                                FilledTonalButton(onClick = onOpenModelManager) {
                                    Text("Open Model Manager")
                                }
                            }
                        }
                    }

                    is TranslationOutcome.UnsupportedPair -> NoticeBanner(text = outcome.reason, isError = true)
                    is TranslationOutcome.Error -> NoticeBanner(text = outcome.message, isError = true)
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(text: String, isError: Boolean) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        )
    }
}
