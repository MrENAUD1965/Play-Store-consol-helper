package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BackdropMode
import com.example.model.BatchConfig
import com.example.model.BatchItem
import com.example.model.BatchItemStatus
import com.example.model.CropMode
import com.example.model.ExportFormat
import com.example.model.PlayAssetPreset
import com.example.model.SaveFolderState
import com.example.ui.components.ColorSwatchPickerRow
import com.example.ui.components.SaveDestinationCard
import com.example.ui.components.SpecBadgePill
import com.example.ui.components.StudioSliderRow
import com.example.viewmodel.StudioViewModel

@Composable
fun BatchStudioScreen(
    items: List<BatchItem>,
    config: BatchConfig,
    saveFolder: SaveFolderState,
    isRunning: Boolean,
    progress: Float,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addBatchUris(uris)
        }
    }

    val zipExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.runBatchToZip(uri)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Batch Processor", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "Resize, strip backgrounds & export up to 20 assets at once",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SpecBadgePill(text = "${items.size} queued")
                }
            }

            // Queue Controls
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            multiPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_pick_multiple_button")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Photos")
                    }
                    OutlinedButton(
                        onClick = { viewModel.loadSampleBatchSet() },
                        enabled = !isRunning,
                        modifier = Modifier.testTag("batch_load_samples_button")
                    ) {
                        Icon(Icons.Filled.Collections, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Samples")
                    }
                    IconButton(
                        onClick = { viewModel.clearBatchItems() },
                        enabled = !isRunning && items.isNotEmpty(),
                        modifier = Modifier.testTag("batch_clear_button")
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear queue")
                    }
                }
            }

            // Batch Recipe Config Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Batch Play Console Recipe", style = MaterialTheme.typography.titleMedium)

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PlayAssetPreset.entries.filter { it != PlayAssetPreset.FREE_CROP }) { preset ->
                                FilterChip(
                                    selected = config.preset == preset,
                                    onClick = {
                                        viewModel.updateBatchConfig {
                                            it.copy(
                                                preset = preset,
                                                exportFormat = preset.defaultFormat,
                                                backdropMode = if (!preset.supportsAlpha && it.backdropMode == BackdropMode.TRANSPARENT) {
                                                    BackdropMode.GRADIENT
                                                } else it.backdropMode
                                            )
                                        }
                                    },
                                    label = { Text("${preset.shortTitle} (${preset.widthPx}×${preset.heightPx})") }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto Remove Background", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (config.useAiCutout) "AI Subject Cutout per image" else "Color-Key backdrop strip",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = config.removeBackground,
                                onCheckedChange = { checked ->
                                    viewModel.updateBatchConfig { it.copy(removeBackground = checked) }
                                },
                                modifier = Modifier.testTag("batch_bg_remove_switch")
                            )
                        }

                        if (config.removeBackground) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = config.useAiCutout,
                                    onClick = { viewModel.updateBatchConfig { it.copy(useAiCutout = true) } },
                                    label = { Text("AI Subject Cutout") }
                                )
                                FilterChip(
                                    selected = !config.useAiCutout,
                                    onClick = { viewModel.updateBatchConfig { it.copy(useAiCutout = false) } },
                                    label = { Text("Color-Key Strip") }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CropMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = config.cropMode == mode,
                                    onClick = { viewModel.updateBatchConfig { it.copy(cropMode = mode) } },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(BackdropMode.entries) { mode ->
                                val enabled = mode != BackdropMode.TRANSPARENT || config.preset.supportsAlpha
                                FilterChip(
                                    selected = config.backdropMode == mode,
                                    enabled = enabled,
                                    onClick = { viewModel.updateBatchConfig { it.copy(backdropMode = mode) } },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        StudioSliderRow(
                            label = "Inset Padding",
                            valueText = "${config.paddingPercent.toInt()}%",
                            value = config.paddingPercent,
                            valueRange = 0f..30f,
                            onValueChange = { p -> viewModel.updateBatchConfig { it.copy(paddingPercent = p) } }
                        )

                        StudioSliderRow(
                            label = "Corner Radius",
                            valueText = "${config.cornerRadiusPercent.toInt()}%",
                            value = config.cornerRadiusPercent,
                            valueRange = 0f..40f,
                            onValueChange = { r -> viewModel.updateBatchConfig { it.copy(cornerRadiusPercent = r) } }
                        )

                        if (config.backdropMode == BackdropMode.SOLID || config.backdropMode == BackdropMode.GRADIENT) {
                            ColorSwatchPickerRow(
                                title = "Backdrop Color",
                                selectedColorArgb = config.backdropColor1,
                                onColorSelected = { c -> viewModel.updateBatchConfig { it.copy(backdropColor1 = c) } }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = config.filenamePrefix,
                                onValueChange = { txt -> viewModel.updateBatchConfig { it.copy(filenamePrefix = txt) } },
                                label = { Text("File Prefix") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Column {
                                ExportFormat.entries.forEach { fmt ->
                                    FilterChip(
                                        selected = config.exportFormat == fmt,
                                        onClick = { viewModel.updateBatchConfig { it.copy(exportFormat = fmt) } },
                                        label = { Text(fmt.extension.uppercase()) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Save Destination & Progress Actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SaveDestinationCard(
                        saveFolder = saveFolder,
                        onFolderSelected = { viewModel.setSaveFolder(it) },
                        onResetFolder = { viewModel.resetSaveFolder() }
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Auto-enforced: ${config.preset.specHint}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    if (isRunning || progress > 0f) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { viewModel.runBatchToSelectedFolder() },
                            enabled = items.isNotEmpty() && !isRunning,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_run_folder_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isRunning) "Working..." else "Save All")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.runBatchToGoogleDrive() },
                            enabled = items.isNotEmpty() && !isRunning,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_save_drive_button")
                        ) {
                            Icon(Icons.Filled.AddToDrive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("To Drive")
                        }
                    }
                    OutlinedButton(
                        onClick = { zipExporter.launch("${config.filenamePrefix}_batch.zip") },
                        enabled = items.isNotEmpty() && !isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_export_zip_button")
                    ) {
                        Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Batch ZIP Pack (Save As...)")
                    }
                }
            }

            // Queue Item List
            items(items, key = { it.id }) { item ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            when (item.status) {
                                BatchItemStatus.PENDING -> Icon(
                                    Icons.Filled.HourglassTop,
                                    contentDescription = "Pending",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                BatchItemStatus.PROCESSING -> CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp
                                )
                                BatchItemStatus.DONE -> Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Completed",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                BatchItemStatus.ERROR -> Icon(
                                    Icons.Filled.Error,
                                    contentDescription = "Error",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.source.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.outputNote.ifEmpty { "Ready for ${config.preset.widthPx}×${config.preset.heightPx}" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.removeBatchItem(item.id) },
                            enabled = !isRunning
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove from batch")
                        }
                    }
                }
            }
        }
    }
}
