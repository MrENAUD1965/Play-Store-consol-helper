package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BackdropMode
import com.example.model.CropMode
import com.example.model.CutoutTool
import com.example.model.EditorToolTab
import com.example.model.ExportFormat
import com.example.model.IconMaskShape
import com.example.model.NormalizedRect
import com.example.model.PlayAssetPreset
import com.example.model.SaveFolderState
import com.example.model.TextPosition
import com.example.ui.components.CheckerboardBackground
import com.example.ui.components.ColorSwatchPickerRow
import com.example.ui.components.ComplianceReportCard
import com.example.ui.components.SaveDestinationCard
import com.example.ui.components.SpecBadgePill
import com.example.ui.components.StudioSliderRow
import com.example.viewmodel.EditorUiState
import com.example.viewmodel.StudioViewModel
import kotlin.math.abs
import kotlin.math.min

@Composable
fun PhotoEditorScreen(
    uiState: EditorUiState,
    saveFolder: SaveFolderState,
    viewModel: StudioViewModel,
    onNavigateToIconLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.loadUriSource(uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 800.dp)
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.testTag("editor_pick_photo")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Pick photo")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.sourceLabel,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (uiState.params.preset == PlayAssetPreset.FREE_CROP) {
                            "Free Crop"
                        } else {
                            "${uiState.params.preset.widthPx}×${uiState.params.preset.heightPx} • ${uiState.params.preset.title}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { viewModel.undo() },
                    enabled = uiState.canUndo,
                    modifier = Modifier.testTag("editor_undo")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                }
                IconButton(
                    onClick = { viewModel.redo() },
                    enabled = uiState.canRedo,
                    modifier = Modifier.testTag("editor_redo")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                }
                IconButton(
                    onClick = {
                        viewModel.sendEditorAssetToIconLab()
                        onNavigateToIconLab()
                    },
                    modifier = Modifier.testTag("editor_send_to_icon_lab")
                ) {
                    Icon(Icons.Filled.Apps, contentDescription = "Send to Icon Lab")
                }
                IconButton(
                    onClick = { viewModel.exportEditorAssetToSelectedFolder() },
                    modifier = Modifier.testTag("editor_quick_save")
                ) {
                    Icon(
                        Icons.Filled.SaveAlt,
                        contentDescription = "Save to selected folder",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        // Interactive Canvas Preview Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.47f)
                .padding(horizontal = 14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            CheckerboardBackground(modifier = Modifier.fillMaxSize())

            val isInteractiveCutoutMode = uiState.activeTab == EditorToolTab.CUTOUT &&
                (uiState.activeCutoutTool == CutoutTool.MAGIC_WAND ||
                    uiState.activeCutoutTool == CutoutTool.BRUSH_ERASE ||
                    uiState.activeCutoutTool == CutoutTool.BRUSH_RESTORE)

            val displayBitmap = when {
                uiState.isComparingOriginal -> uiState.originalBitmap
                isInteractiveCutoutMode -> uiState.workingBitmap
                else -> uiState.previewBitmap ?: uiState.workingBitmap
            }

            if (displayBitmap != null) {
                InteractiveCanvasViewport(
                    bitmap = displayBitmap,
                    uiState = uiState,
                    isInteractiveCutoutMode = isInteractiveCutoutMode,
                    viewModel = viewModel
                )
            }

            // Hold-to-Compare Badge (top-right)
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                viewModel.setComparingOriginal(true)
                                tryAwaitRelease()
                                viewModel.setComparingOriginal(false)
                            }
                        )
                    }
                    .testTag("compare_original_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Compare,
                        contentDescription = "Hold to compare original",
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (uiState.isComparingOriginal) "ORIGINAL" else "Compare",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            // Active cutout tool hint pill (top-left)
            if (isInteractiveCutoutMode) {
                val hint = when (uiState.activeCutoutTool) {
                    CutoutTool.MAGIC_WAND -> "Tap any color region to erase"
                    CutoutTool.BRUSH_ERASE -> "Drag to erase pixels"
                    CutoutTool.BRUSH_RESTORE -> "Drag to restore original"
                    else -> ""
                }
                if (hint.isNotEmpty()) {
                    SpecBadgePill(
                        text = hint,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    )
                }
            }

            if (uiState.isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = uiState.busyMessage,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Tool Category Tabs
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(EditorToolTab.entries) { tab ->
                val selected = uiState.activeTab == tab
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.setEditorTab(tab) },
                    label = { Text(tab.label) },
                    leadingIcon = {
                        Icon(
                            imageVector = tabIcon(tab),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("editor_tab_${tab.name.lowercase()}")
                )
            }
        }

        // Tool Inspector Sheet
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.53f)
                .padding(top = 8.dp),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (uiState.activeTab) {
                    EditorToolTab.SPEC_CROP -> SpecAndCropPanel(uiState, viewModel)
                    EditorToolTab.CUTOUT -> CutoutPanel(uiState, viewModel)
                    EditorToolTab.ADJUST -> AdjustPanel(uiState, viewModel)
                    EditorToolTab.BACKDROP -> BackdropPanel(uiState, viewModel)
                    EditorToolTab.TEXT -> TextOverlayPanel(uiState, viewModel)
                    EditorToolTab.EXPORT -> ExportPanel(uiState, saveFolder, viewModel, onNavigateToIconLab)
                }
            }
        }
    }
}

@Composable
private fun InteractiveCanvasViewport(
    bitmap: android.graphics.Bitmap,
    uiState: EditorUiState,
    isInteractiveCutoutMode: Boolean,
    viewModel: StudioViewModel
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var lastBrushPos by remember { mutableStateOf<Offset?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        val availW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val availH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val bmpRatio = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
        val boxRatio = availW / availH

        val drawW: Float
        val drawH: Float
        if (bmpRatio > boxRatio) {
            drawW = availW
            drawH = availW / bmpRatio
        } else {
            drawH = availH
            drawW = availH * bmpRatio
        }

        val density = androidx.compose.ui.platform.LocalDensity.current
        val drawWDp = with(density) { drawW.toDp() }
        val drawHDp = with(density) { drawH.toDp() }

        Box(
            modifier = Modifier
                .size(drawWDp, drawHDp)
                .pointerInput(isInteractiveCutoutMode, uiState.activeCutoutTool) {
                    if (!isInteractiveCutoutMode) return@pointerInput
                    if (uiState.activeCutoutTool == CutoutTool.MAGIC_WAND) {
                        detectTapGestures { offset ->
                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            viewModel.applyMagicWandAt(nx, ny)
                        }
                    } else if (
                        uiState.activeCutoutTool == CutoutTool.BRUSH_ERASE ||
                        uiState.activeCutoutTool == CutoutTool.BRUSH_RESTORE
                    ) {
                        val isRestore = uiState.activeCutoutTool == CutoutTool.BRUSH_RESTORE
                        detectDragGestures(
                            onDragStart = { start ->
                                viewModel.beginBrushGesture()
                                val nx = (start.x / size.width.toFloat()).coerceIn(0f, 1f)
                                val ny = (start.y / size.height.toFloat()).coerceIn(0f, 1f)
                                lastBrushPos = Offset(nx, ny)
                                viewModel.applyBrushSegment(nx, ny, nx, ny, isRestore)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val nx = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                val ny = (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                val prev = lastBrushPos ?: Offset(nx, ny)
                                lastBrushPos = Offset(nx, ny)
                                viewModel.applyBrushSegment(prev.x, prev.y, nx, ny, isRestore)
                            },
                            onDragEnd = { lastBrushPos = null },
                            onDragCancel = { lastBrushPos = null }
                        )
                    }
                }
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Edited asset preview",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )

            // Crop & Play Console Safe-Zone Overlay
            if (!isInteractiveCutoutMode && uiState.activeTab == EditorToolTab.SPEC_CROP) {
                CropAndGuideOverlay(
                    uiState = uiState,
                    onUpdateCrop = { viewModel.updateCropRect(it) }
                )
            } else if (!isInteractiveCutoutMode && uiState.params.preset == PlayAssetPreset.PLAY_STORE_ICON &&
                uiState.params.iconMaskOverlay != IconMaskShape.NONE
            ) {
                SafeZoneOverlayCanvas(shape = uiState.params.iconMaskOverlay)
            }
        }
    }
}

@Composable
private fun CropAndGuideOverlay(
    uiState: EditorUiState,
    onUpdateCrop: (NormalizedRect) -> Unit
) {
    val showFreeCropBox = uiState.params.preset == PlayAssetPreset.FREE_CROP
    val crop = uiState.params.cropRect
    var activeHandle by remember { mutableStateOf(-1) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(showFreeCropBox, crop) {
                if (!showFreeCropBox) return@pointerInput
                detectDragGestures(
                    onDragStart = { pos ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val corners = listOf(
                            Offset(crop.left * w, crop.top * h),
                            Offset(crop.right * w, crop.top * h),
                            Offset(crop.left * w, crop.bottom * h),
                            Offset(crop.right * w, crop.bottom * h)
                        )
                        val threshold = 64f
                        activeHandle = corners.indexOfFirst {
                            (it - pos).getDistance() <= threshold
                        }
                        if (activeHandle == -1) {
                            val inside = pos.x in (crop.left * w)..(crop.right * w) &&
                                pos.y in (crop.top * h)..(crop.bottom * h)
                            if (inside) activeHandle = 4 // drag whole box
                        }
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        val dx = drag.x / size.width.toFloat()
                        val dy = drag.y / size.height.toFloat()
                        val updated = when (activeHandle) {
                            0 -> crop.copy(left = crop.left + dx, top = crop.top + dy)
                            1 -> crop.copy(right = crop.right + dx, top = crop.top + dy)
                            2 -> crop.copy(left = crop.left + dx, bottom = crop.bottom + dy)
                            3 -> crop.copy(right = crop.right + dx, bottom = crop.bottom + dy)
                            4 -> {
                                val wSpan = crop.width
                                val hSpan = crop.height
                                val nl = (crop.left + dx).coerceIn(0f, 1f - wSpan)
                                val nt = (crop.top + dy).coerceIn(0f, 1f - hSpan)
                                NormalizedRect(nl, nt, nl + wSpan, nt + hSpan)
                            }
                            else -> crop
                        }
                        onUpdateCrop(updated.clamped())
                    },
                    onDragEnd = { activeHandle = -1 }
                )
            }
    ) {
        if (uiState.params.showRuleOfThirds) {
            val gridColor = Color.White.copy(alpha = 0.28f)
            drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1.5f)
            drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1.5f)
            drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1.5f)
            drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1.5f)
        }

        if (showFreeCropBox) {
            val rect = Rect(
                left = crop.left * size.width,
                top = crop.top * size.height,
                right = crop.right * size.width,
                bottom = crop.bottom * size.height
            )
            drawRect(
                color = Color(0xFF6366F1),
                topLeft = rect.topLeft,
                size = rect.size,
                style = Stroke(width = 3f)
            )
            listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight).forEach { pt ->
                drawCircle(color = Color.White, radius = 10f, center = pt)
                drawCircle(color = Color(0xFF6366F1), radius = 6f, center = pt)
            }
        }

        if (uiState.params.preset == PlayAssetPreset.PLAY_STORE_ICON &&
            uiState.params.iconMaskOverlay != IconMaskShape.NONE
        ) {
            val safeRadius = min(size.width, size.height) * (66f / 108f) * 0.5f
            drawCircle(
                color = Color(0xFFF59E0B),
                radius = safeRadius,
                center = Offset(size.width / 2f, size.height / 2f),
                style = Stroke(
                    width = 3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                )
            )
        }
    }
}

@Composable
private fun SafeZoneOverlayCanvas(shape: IconMaskShape) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val minSide = min(size.width, size.height)
        val safeRadius = minSide * (66f / 108f) * 0.5f
        val stroke = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
        when (shape) {
            IconMaskShape.SAFE_ZONE_ONLY, IconMaskShape.CIRCLE -> {
                drawCircle(
                    color = Color(0xFFF59E0B),
                    radius = if (shape == IconMaskShape.CIRCLE) minSide * 0.49f else safeRadius,
                    center = Offset(size.width / 2f, size.height / 2f),
                    style = stroke
                )
            }
            IconMaskShape.SQUIRCLE, IconMaskShape.ROUNDED_SQUARE, IconMaskShape.TEARDROP -> {
                val radius = if (shape == IconMaskShape.SQUIRCLE) minSide * 0.28f else minSide * 0.18f
                drawRoundRect(
                    color = Color(0xFF34D399),
                    topLeft = Offset((size.width - minSide) / 2f + 2f, (size.height - minSide) / 2f + 2f),
                    size = Size(minSide - 4f, minSide - 4f),
                    cornerRadius = CornerRadius(radius, radius),
                    style = stroke
                )
            }
            IconMaskShape.NONE -> Unit
        }
    }
}

@Composable
private fun SpecAndCropPanel(uiState: EditorUiState, viewModel: StudioViewModel) {
    Text("Google Play Console Spec", style = MaterialTheme.typography.titleMedium)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(PlayAssetPreset.entries) { preset ->
            FilterChip(
                selected = uiState.params.preset == preset,
                onClick = { viewModel.selectPreset(preset) },
                label = { Text(preset.shortTitle) }
            )
        }
    }

    Text(
        text = uiState.params.preset.specHint,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // Pan/Zoom Crop Sliders (also allows fine zoom crop inside fixed Play Console ratios!)
    val crop = uiState.params.cropRect
    val zoomScale = (1f / crop.width.coerceAtLeast(0.2f)).coerceIn(1f, 3f)
    StudioSliderRow(
        label = "Crop Zoom",
        valueText = "${"%.2f".format(zoomScale)}x",
        value = zoomScale,
        valueRange = 1f..2.6f,
        onValueChange = { z ->
            val targetRatio = uiState.params.preset.aspectRatio
            val bmp = uiState.workingBitmap
            val baseRatio = if (bmp != null) bmp.width.toFloat() / bmp.height.coerceAtLeast(1) else 1f
            val baseW: Float
            val baseH: Float
            if (targetRatio != null) {
                if (baseRatio > targetRatio) {
                    baseW = (targetRatio / baseRatio).coerceIn(0.2f, 1f)
                    baseH = 1f
                } else {
                    baseW = 1f
                    baseH = (baseRatio / targetRatio).coerceIn(0.2f, 1f)
                }
            } else {
                baseW = 1f; baseH = 1f
            }
            val newW = (baseW / z).coerceIn(0.15f, 1f)
            val newH = (baseH / z).coerceIn(0.15f, 1f)
            val cx = (crop.left + crop.right) / 2f
            val cy = (crop.top + crop.bottom) / 2f
            val nl = (cx - newW / 2f).coerceIn(0f, 1f - newW)
            val nt = (cy - newH / 2f).coerceIn(0f, 1f - newH)
            viewModel.updateCropRect(NormalizedRect(nl, nt, nl + newW, nt + newH))
        },
        testTag = "crop_zoom_slider"
    )

    // Transform Actions Row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { viewModel.rotate90(false) },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("-90°")
        }
        OutlinedButton(
            onClick = { viewModel.rotate90(true) },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("+90°")
        }
        OutlinedButton(
            onClick = { viewModel.toggleFlipHorizontal() },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Filled.Flip, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Flip")
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Rule of Thirds Guide", style = MaterialTheme.typography.bodyMedium)
        }
        Switch(
            checked = uiState.params.showRuleOfThirds,
            onCheckedChange = { viewModel.toggleRuleOfThirds() }
        )
    }

    if (uiState.params.preset == PlayAssetPreset.PLAY_STORE_ICON) {
        Text("Adaptive Safe-Zone Guide (66dp)", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(IconMaskShape.SAFE_ZONE_ONLY, IconMaskShape.CIRCLE, IconMaskShape.SQUIRCLE, IconMaskShape.NONE)) { mask ->
                FilterChip(
                    selected = uiState.params.iconMaskOverlay == mask,
                    onClick = { viewModel.setIconMaskOverlay(mask) },
                    label = { Text(mask.label) }
                )
            }
        }
    }

    OutlinedButton(
        onClick = { viewModel.resetCropToPreset() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Reset Crop Bounds")
    }
}

@Composable
private fun CutoutPanel(uiState: EditorUiState, viewModel: StudioViewModel) {
    Text("Background Removal Tools", style = MaterialTheme.typography.titleMedium)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = { viewModel.runAiBackgroundRemoval() },
            modifier = Modifier
                .weight(1f)
                .testTag("cutout_ai_button")
        ) {
            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("AI Cutout")
        }
        FilledTonalButton(
            onClick = { viewModel.runColorKeyRemoval(null) },
            modifier = Modifier
                .weight(1f)
                .testTag("cutout_colorkey_button")
        ) {
            Icon(Icons.Filled.Colorize, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Color Key")
        }
    }

    // Manual & Precision Cutout Modes
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val manualTools = listOf(
            CutoutTool.MAGIC_WAND to Icons.Filled.AutoFixHigh,
            CutoutTool.BRUSH_ERASE to Icons.Filled.CleaningServices,
            CutoutTool.BRUSH_RESTORE to Icons.Filled.Brush
        )
        items(manualTools) { (tool, icon) ->
            FilterChip(
                selected = uiState.activeCutoutTool == tool,
                onClick = {
                    val next = if (uiState.activeCutoutTool == tool) CutoutTool.NONE else tool
                    viewModel.setCutoutTool(next)
                },
                label = { Text(tool.label) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("cutout_tool_${tool.name.lowercase()}")
            )
        }
    }

    StudioSliderRow(
        label = "Color Tolerance",
        valueText = "${(uiState.colorKeyTolerance * 100).toInt()}%",
        value = uiState.colorKeyTolerance,
        valueRange = 0.04f..0.48f,
        onValueChange = {
            viewModel.updateCutoutSliders(colorKeyTolerance = it, magicWandTolerance = it)
        }
    )

    StudioSliderRow(
        label = "Edge Feathering",
        valueText = "${(uiState.colorKeyFeather * 100).toInt()}%",
        value = uiState.colorKeyFeather,
        valueRange = 0.01f..0.20f,
        onValueChange = { viewModel.updateCutoutSliders(colorKeyFeather = it) }
    )

    if (uiState.activeCutoutTool == CutoutTool.BRUSH_ERASE || uiState.activeCutoutTool == CutoutTool.BRUSH_RESTORE) {
        StudioSliderRow(
            label = "Brush Size",
            valueText = "${(uiState.brushRadiusNorm * 100).toInt()}%",
            value = uiState.brushRadiusNorm,
            valueRange = 0.02f..0.16f,
            onValueChange = { viewModel.updateCutoutSliders(brushRadiusNorm = it) }
        )
    }

    OutlinedButton(
        onClick = { viewModel.restoreOriginalCutout() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Restore Original Pixels")
    }
}

@Composable
private fun AdjustPanel(uiState: EditorUiState, viewModel: StudioViewModel) {
    val p = uiState.params
    Text("Tone & Color Corrections", style = MaterialTheme.typography.titleMedium)

    StudioSliderRow(
        label = "Brightness",
        valueText = "${p.brightness.toInt()}",
        value = p.brightness,
        valueRange = -80f..80f,
        onValueChange = { viewModel.updateAdjustments(it, p.contrast, p.saturation) }
    )
    StudioSliderRow(
        label = "Contrast",
        valueText = "${"%.2f".format(p.contrast)}x",
        value = p.contrast,
        valueRange = 0.5f..1.8f,
        onValueChange = { viewModel.updateAdjustments(p.brightness, it, p.saturation) }
    )
    StudioSliderRow(
        label = "Saturation",
        valueText = "${(p.saturation * 100).toInt()}%",
        value = p.saturation,
        valueRange = 0f..2.0f,
        onValueChange = { viewModel.updateAdjustments(p.brightness, p.contrast, it) }
    )
    OutlinedButton(
        onClick = { viewModel.resetAdjustments() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Reset Color Adjustments")
    }
}

@Composable
private fun BackdropPanel(uiState: EditorUiState, viewModel: StudioViewModel) {
    val p = uiState.params
    Text("Framing & Backdrop", style = MaterialTheme.typography.titleMedium)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CropMode.entries.forEach { mode ->
            FilterChip(
                selected = p.cropMode == mode,
                onClick = { viewModel.updateFraming(cropMode = mode) },
                label = { Text(mode.label) }
            )
        }
    }

    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(BackdropMode.entries) { mode ->
            val enabled = mode != BackdropMode.TRANSPARENT || p.preset.supportsAlpha
            FilterChip(
                selected = p.backdropMode == mode,
                enabled = enabled,
                onClick = { viewModel.updateFraming(backdropMode = mode) },
                label = { Text(mode.label) }
            )
        }
    }

    StudioSliderRow(
        label = "Safe Inset Padding",
        valueText = "${p.paddingPercent.toInt()}%",
        value = p.paddingPercent,
        valueRange = 0f..35f,
        onValueChange = { viewModel.updateFraming(paddingPercent = it) }
    )

    if (p.preset == PlayAssetPreset.PLAY_STORE_ICON) {
        Text(
            text = "Corner radius locked to 0% — Google Play requires full-square 512×512 PNG icons and applies rounding automatically.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        StudioSliderRow(
            label = "Corner Radius",
            valueText = "${p.cornerRadiusPercent.toInt()}%",
            value = p.cornerRadiusPercent,
            valueRange = 0f..50f,
            onValueChange = { viewModel.updateFraming(cornerRadiusPercent = it) }
        )
    }

    if (p.backdropMode == BackdropMode.SOLID || p.backdropMode == BackdropMode.GRADIENT) {
        ColorSwatchPickerRow(
            title = if (p.backdropMode == BackdropMode.GRADIENT) "Gradient Start Color" else "Backdrop Color",
            selectedColorArgb = p.backdropColor1,
            onColorSelected = { viewModel.updateFraming(color1 = it) }
        )
    }
    if (p.backdropMode == BackdropMode.GRADIENT) {
        ColorSwatchPickerRow(
            title = "Gradient End Color",
            selectedColorArgb = p.backdropColor2,
            onColorSelected = { viewModel.updateFraming(color2 = it) }
        )
    }
}

@Composable
private fun TextOverlayPanel(uiState: EditorUiState, viewModel: StudioViewModel) {
    val cfg = uiState.params.textOverlay
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Promo Text Badge Overlay", style = MaterialTheme.typography.titleMedium)
        Switch(
            checked = cfg.enabled,
            onCheckedChange = { viewModel.updateTextOverlay(enabled = it) },
            modifier = Modifier.testTag("text_overlay_switch")
        )
    }

    OutlinedTextField(
        value = cfg.headline,
        onValueChange = { viewModel.updateTextOverlay(headline = it, enabled = true) },
        label = { Text("Headline") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = cfg.subtitle,
        onValueChange = { viewModel.updateTextOverlay(subtitle = it, enabled = true) },
        label = { Text("Subtitle") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextPosition.entries.forEach { pos ->
            FilterChip(
                selected = cfg.position == pos,
                onClick = { viewModel.updateTextOverlay(position = pos, enabled = true) },
                label = { Text(pos.label) }
            )
        }
    }

    StudioSliderRow(
        label = "Text Scale",
        valueText = "${"%.1f".format(cfg.scale)}x",
        value = cfg.scale,
        valueRange = 0.7f..1.6f,
        onValueChange = { viewModel.updateTextOverlay(scale = it, enabled = true) }
    )
}

@Composable
private fun ExportPanel(
    uiState: EditorUiState,
    saveFolder: SaveFolderState,
    viewModel: StudioViewModel,
    onNavigateToIconLab: () -> Unit
) {
    val p = uiState.params
    Text("Export Play Console Asset", style = MaterialTheme.typography.titleMedium)

    SaveDestinationCard(
        saveFolder = saveFolder,
        onFolderSelected = { viewModel.setSaveFolder(it) },
        onResetFolder = { viewModel.resetSaveFolder() }
    )

    ComplianceReportCard(report = uiState.complianceReport)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExportFormat.entries.forEach { fmt ->
            val enabled = fmt == ExportFormat.PNG || p.preset != PlayAssetPreset.PLAY_STORE_ICON
            FilterChip(
                selected = p.exportFormat == fmt,
                enabled = enabled,
                onClick = { viewModel.updateExportSettings(fmt, p.jpegQuality) },
                label = {
                    Text(
                        if (fmt == ExportFormat.PNG && !p.preset.supportsAlpha) "PNG (24-bit)"
                        else if (fmt == ExportFormat.PNG) "PNG (32-bit)"
                        else fmt.label
                    )
                }
            )
        }
    }

    if (p.exportFormat == ExportFormat.JPEG) {
        StudioSliderRow(
            label = "JPEG Quality",
            valueText = "${p.jpegQuality}%",
            value = p.jpegQuality.toFloat(),
            valueRange = 60f..100f,
            onValueChange = { viewModel.updateExportSettings(p.exportFormat, it.toInt()) }
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = { viewModel.exportEditorAssetToSelectedFolder() },
            modifier = Modifier
                .weight(1f)
                .testTag("export_save_folder_button")
        ) {
            Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Save to Folder")
        }
        FilledTonalButton(
            onClick = { viewModel.saveEditorAssetToGoogleDrive() },
            modifier = Modifier
                .weight(1f)
                .testTag("export_save_drive_button")
        ) {
            Icon(Icons.Filled.AddToDrive, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Save to Drive")
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = { viewModel.shareEditorAsset() },
            modifier = Modifier
                .weight(1f)
                .testTag("export_share_button")
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share")
        }
        OutlinedButton(
            onClick = {
                viewModel.sendEditorAssetToIconLab()
                onNavigateToIconLab()
            },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Filled.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Icon Lab")
        }
    }
}

private fun tabIcon(tab: EditorToolTab) = when (tab) {
    EditorToolTab.SPEC_CROP -> Icons.Filled.Crop
    EditorToolTab.CUTOUT -> Icons.Filled.AutoFixHigh
    EditorToolTab.ADJUST -> Icons.Filled.Tune
    EditorToolTab.BACKDROP -> Icons.Filled.Wallpaper
    EditorToolTab.TEXT -> Icons.Filled.TextFields
    EditorToolTab.EXPORT -> Icons.Filled.SaveAlt
}
