package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.ImageProcessingEngine
import com.example.model.BackdropMode
import com.example.model.ComplianceReport
import com.example.model.IconLabState
import com.example.model.IconMaskShape
import com.example.model.SaveFolderState
import com.example.ui.components.CheckerboardBackground
import com.example.ui.components.ColorSwatchPickerRow
import com.example.ui.components.ComplianceReportCard
import com.example.ui.components.SaveDestinationCard
import com.example.ui.components.SpecBadgePill
import com.example.ui.components.StudioSliderRow
import com.example.viewmodel.StudioViewModel

@Composable
fun IconLabScreen(
    state: IconLabState,
    sourceBitmap: Bitmap?,
    previewBitmap: Bitmap?,
    complianceReport: ComplianceReport?,
    saveFolder: SaveFolderState,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.loadUriIntoIconLab(uri)
        }
    }

    val zipExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportIconPackZip(uri)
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Adaptive Icon Lab", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "512×512 Play Store + mdpi..xxxhdpi mipmap ZIP",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("icon_lab_pick_photo")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import")
                    }
                }
            }

            // Main Adaptive Safe-Zone Preview Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(196.dp)
                                .clip(RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            CheckerboardBackground(modifier = Modifier.fillMaxSize())
                            if (previewBitmap != null) {
                                Image(
                                    bitmap = remember(previewBitmap) { previewBitmap.asImageBitmap() },
                                    contentDescription = "App Icon preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (state.showSafeZoneRing) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val safeRadius = size.minDimension * (66f / 108f) * 0.5f
                                    drawCircle(
                                        color = Color(0xFFF59E0B),
                                        radius = safeRadius,
                                        center = Offset(size.width / 2f, size.height / 2f),
                                        style = Stroke(
                                            width = 3f,
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                                        )
                                    )
                                }
                            }
                        }

                        // Multi-Shape Launcher Preview Strip
                        if (sourceBitmap != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                val shapes = listOf(
                                    IconMaskShape.CIRCLE to "Circle",
                                    IconMaskShape.SQUIRCLE to "Squircle",
                                    IconMaskShape.ROUNDED_SQUARE to "Rounded",
                                    IconMaskShape.TEARDROP to "Teardrop"
                                )
                                shapes.forEach { (shape, label) ->
                                    val miniBmp = remember(sourceBitmap, state, shape) {
                                        ImageProcessingEngine.renderIconLabAsset(
                                            source = sourceBitmap,
                                            state = state,
                                            targetSize = 128,
                                            maskShape = shape
                                        )
                                    }
                                    val isSelected = state.previewShape == shape
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                viewModel.updateIconLab { it.copy(previewShape = shape) }
                                            }
                                            .padding(6.dp)
                                    ) {
                                        Image(
                                            bitmap = remember(miniBmp) { miniBmp.asImageBitmap() },
                                            contentDescription = "$label mask preview",
                                            modifier = Modifier
                                                .size(48.dp)
                                                .then(
                                                    if (isSelected) {
                                                        Modifier.border(
                                                            2.dp,
                                                            MaterialTheme.colorScheme.primary,
                                                            CircleShape
                                                        )
                                                    } else Modifier
                                                )
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { viewModel.runAiCutoutForIconLab() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("icon_ai_cutout_button")
                            ) {
                                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("AI Cutout")
                            }
                            OutlinedButton(
                                onClick = { viewModel.runColorKeyCutoutForIconLab() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("icon_colorkey_button")
                            ) {
                                Icon(Icons.Filled.Colorize, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Remove BG")
                            }
                        }
                    }
                }
            }

            // Geometry & Safe Zone Controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Icon Geometry & Backdrop", style = MaterialTheme.typography.titleMedium)
                            SpecBadgePill(text = "108dp Canvas")
                        }

                        StudioSliderRow(
                            label = "Foreground Scale",
                            valueText = "${state.foregroundScalePercent.toInt()}%",
                            value = state.foregroundScalePercent,
                            valueRange = 42f..100f,
                            onValueChange = { v -> viewModel.updateIconLab { it.copy(foregroundScalePercent = v) } },
                            testTag = "icon_scale_slider"
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Show 66dp Safe-Zone Ring", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = state.showSafeZoneRing,
                                onCheckedChange = { c -> viewModel.updateIconLab { it.copy(showSafeZoneRing = c) } }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Subtle Foreground Elevation", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = state.addDropShadow,
                                onCheckedChange = { c -> viewModel.updateIconLab { it.copy(addDropShadow = c) } }
                            )
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(BackdropMode.GRADIENT, BackdropMode.SOLID, BackdropMode.TRANSPARENT)) { mode ->
                                FilterChip(
                                    selected = state.backdropMode == mode,
                                    onClick = { viewModel.updateIconLab { it.copy(backdropMode = mode) } },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        if (state.backdropMode != BackdropMode.TRANSPARENT) {
                            ColorSwatchPickerRow(
                                title = if (state.backdropMode == BackdropMode.GRADIENT) "Background Start" else "Background Color",
                                selectedColorArgb = state.backdropColor1,
                                onColorSelected = { c -> viewModel.updateIconLab { it.copy(backdropColor1 = c) } }
                            )
                        }
                        if (state.backdropMode == BackdropMode.GRADIENT) {
                            ColorSwatchPickerRow(
                                title = "Background End",
                                selectedColorArgb = state.backdropColor2,
                                onColorSelected = { c -> viewModel.updateIconLab { it.copy(backdropColor2 = c) } }
                            )
                        }
                    }
                }
            }

            // Export Actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SaveDestinationCard(
                        saveFolder = saveFolder,
                        onFolderSelected = { viewModel.setSaveFolder(it) },
                        onResetFolder = { viewModel.resetSaveFolder() }
                    )
                    ComplianceReportCard(report = complianceReport)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { viewModel.exportPlayStore512Icon() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("icon_export_512_button")
                        ) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save 512 PNG")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.saveIconPackToGoogleDrive() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("icon_export_drive_button")
                        ) {
                            Icon(Icons.Filled.AddToDrive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("ZIP to Drive")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { viewModel.saveIconPackToSelectedFolder() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("icon_export_folder_zip_button")
                        ) {
                            Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save ZIP")
                        }
                        OutlinedButton(
                            onClick = { zipExporter.launch("playcanvas_icon_pack.zip") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("icon_export_zip_button")
                        ) {
                            Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save As...")
                        }
                    }
                }
            }
        }
    }
}
