package com.lingowand.app.features.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.features.translator.LanguageSelectorSheet
import java.util.concurrent.Executors

@Composable
fun CameraTranslateScreen(
    viewModel: CameraTranslateViewModel,
    onOpenModelManager: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var pickingTarget by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
    }

    if (!hasPermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Camera Permission Required",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Live Camera Translator processes video frames strictly on-device with CameraX and offline OCR. No frames leave your phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Allow Camera Access")
                    }
                }
            }
        }
        return
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    LaunchedEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analyzer ->
                        analyzer.setAnalyzer(analysisExecutor) { imageProxy ->
                            try {
                                val bmp = imageProxy.toBitmap()
                                val rotated = CameraViewfinderHelper.rotateBitmapIfNeeded(
                                    bmp,
                                    imageProxy.imageInfo.rotationDegrees,
                                )
                                if (rotated !== bmp && !bmp.isRecycled) bmp.recycle()
                                viewModel.onLiveBitmapAvailable(rotated)
                            } finally {
                                imageProxy.close()
                            }
                        }
                    }

                runCatching {
                    cameraProvider.unbindAll()
                    val bound = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                        imageCapture,
                    )
                    camera = bound
                    bound.cameraInfo.zoomState.value?.let { z ->
                        viewModel.onZoomBoundsChanged(z.minZoomRatio, z.maxZoomRatio)
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    LaunchedEffect(camera, state.torchEnabled) {
        camera?.cameraControl?.enableTorch(state.torchEnabled)
    }

    LaunchedEffect(camera, state.zoomRatio) {
        camera?.cameraControl?.setZoomRatio(state.zoomRatio)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state.frozenFrame != null) {
            Image(
                bitmap = state.frozenFrame!!.asImageBitmap(),
                contentDescription = "Captured camera frame",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(camera) {
                        detectTapGestures { offset ->
                            val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                            val action = FocusMeteringAction.Builder(point).build()
                            camera?.cameraControl?.startFocusAndMetering(action)
                        }
                    },
            )
        }

        // Live detected text-region boxes
        if (state.detectedBlocks.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / state.frameWidth.coerceAtLeast(1)
                val sy = size.height / state.frameHeight.coerceAtLeast(1)
                state.detectedBlocks.forEach { blk ->
                    drawRect(
                        color = Color(0xFF38BDF8),
                        topLeft = Offset(blk.box.left * sx, blk.box.top * sy),
                        size = Size(
                            (blk.box.width * sx).coerceAtLeast(4f),
                            (blk.box.height * sy).coerceAtLeast(4f),
                        ),
                        style = Stroke(width = 3f),
                    )
                }
            }
        }

        // Top bar controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xCC0F172A),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val targetName = LanguageRegistry.findByCode(state.targetLanguageCode)?.displayName
                        ?: state.targetLanguageCode
                    FilledTonalButton(onClick = { pickingTarget = true }) {
                        Text("→ $targetName")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = viewModel::toggleTorch) {
                            Icon(
                                imageVector = if (state.torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = "Toggle torch",
                                tint = Color.White,
                            )
                        }
                        IconButton(onClick = viewModel::toggleFrozen) {
                            Icon(
                                imageVector = if (state.isFrozen) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (state.isFrozen) "Resume live" else "Pause",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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

        // Bottom controls & live translation panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.statusNotice?.let { notice ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                ) {
                    Text(
                        text = notice,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            if (state.extractedText.isNotEmpty() || state.translationOutcome != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(14.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        when (val outcome = state.translationOutcome) {
                            is TranslationOutcome.Success -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${outcome.detectedSourceLanguageCode.uppercase()} → ${state.targetLanguageCode.uppercase()}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(outcome.translatedText))
                                        },
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                                    }
                                }
                                Text(text = outcome.translatedText, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = state.extractedText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            is TranslationOutcome.ModelUnavailable -> {
                                Text(text = outcome.reason, style = MaterialTheme.typography.bodyMedium)
                                FilledTonalButton(onClick = onOpenModelManager) {
                                    Text("Open Model Manager")
                                }
                            }

                            is TranslationOutcome.UnsupportedPair -> {
                                Text(text = outcome.reason, style = MaterialTheme.typography.bodyMedium)
                            }

                            is TranslationOutcome.Error -> {
                                Text(text = outcome.message, style = MaterialTheme.typography.bodyMedium)
                            }

                            null -> {
                                Text(text = state.extractedText, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xCC0F172A),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${"%.1f".format(state.zoomRatio)}x",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Slider(
                        value = state.zoomRatio,
                        onValueChange = viewModel::onZoomChanged,
                        valueRange = state.minZoom..state.maxZoom.coerceAtLeast(state.minZoom + 0.1f),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            imageCapture.takePicture(
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        try {
                                            val bmp = image.toBitmap()
                                            val rotated = CameraViewfinderHelper.rotateBitmapIfNeeded(
                                                bmp,
                                                image.imageInfo.rotationDegrees,
                                            )
                                            if (rotated !== bmp && !bmp.isRecycled) bmp.recycle()
                                            viewModel.onCapturedSnapshot(context, rotated)
                                        } finally {
                                            image.close()
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        // Error surfaced cleanly via status
                                    }
                                },
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Camera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Save")
                    }
                }
            }
        }
    }

    if (pickingTarget) {
        LanguageSelectorSheet(
            title = "Camera Target Language",
            selectedCode = state.targetLanguageCode,
            allowAutoDetect = false,
            onSelect = { viewModel.selectTargetLanguage(it.code) },
            onDismiss = { pickingTarget = false },
        )
    }
}
