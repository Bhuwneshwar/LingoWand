package com.lingowand.app.features.modelmanager

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lingowand.app.domain.models.ModelInstallState
import com.lingowand.app.ui.components.formatMegabytes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerScreen(
    viewModel: ModelManagerViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Offline Model Manager") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Verify installed models")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "On-Device Storage: ${formatMegabytes(state.totalInstalledBytes)}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Once downloaded and verified, models run completely offline. English is included as ML Kit pivot.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(state.models, key = { it.id }) { model ->
                val statusLabel = when (val st = model.state) {
                    ModelInstallState.Bundled -> "Bundled"
                    ModelInstallState.Installed -> "Installed"
                    ModelInstallState.NotInstalled -> "Not Installed"
                    is ModelInstallState.Downloading -> "${(st.progressFraction * 100).toInt()}%"
                    is ModelInstallState.Paused -> "Paused ${(st.progressFraction * 100).toInt()}%"
                    is ModelInstallState.Failed -> "Failed"
                }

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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = model.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${model.engineLabel} · ${model.category.label} · v${model.version}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (model.isReadyOffline) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ) {
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }

                        Text(
                            text = "Languages: ${model.supportedLanguageCodes.joinToString(", ") { it.uppercase() }} · ${formatMegabytes(model.sizeBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        when (val st = model.state) {
                            ModelInstallState.Bundled -> Unit

                            ModelInstallState.NotInstalled -> {
                                FilledTonalButton(onClick = { viewModel.download(model.id) }) {
                                    Icon(Icons.Rounded.Download, contentDescription = null)
                                    Text(" Download")
                                }
                            }

                            is ModelInstallState.Downloading -> {
                                LinearProgressIndicator(
                                    progress = { st.progressFraction },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { viewModel.pause(model.id) }) {
                                        Icon(Icons.Rounded.Pause, contentDescription = null)
                                        Text(" Pause")
                                    }
                                    OutlinedButton(onClick = { viewModel.cancel(model.id) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = null)
                                        Text(" Cancel")
                                    }
                                }
                            }

                            is ModelInstallState.Paused -> {
                                LinearProgressIndicator(
                                    progress = { st.progressFraction },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = { viewModel.download(model.id) }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                        Text(" Resume")
                                    }
                                    OutlinedButton(onClick = { viewModel.cancel(model.id) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = null)
                                        Text(" Cancel")
                                    }
                                }
                            }

                            ModelInstallState.Installed -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (model.sha256 != null) "Integrity verified" else "Ready offline",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                    OutlinedButton(onClick = { viewModel.delete(model.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = null)
                                        Text(" Remove")
                                    }
                                }
                            }

                            is ModelInstallState.Failed -> {
                                Text(
                                    text = st.reason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                FilledTonalButton(onClick = { viewModel.download(model.id) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                                    Text(" Retry Download")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
