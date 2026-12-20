package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.engine.BackgroundRemovalEngine
import com.example.engine.ImageProcessingEngine
import com.example.engine.PlayComplianceEngine
import com.example.engine.PlayExportEngine
import com.example.model.BackdropMode
import com.example.model.BatchConfig
import com.example.model.BatchItem
import com.example.model.BatchItemStatus
import com.example.model.ComplianceReport
import com.example.model.CropMode
import com.example.model.CutoutTool
import com.example.model.EditParams
import com.example.model.EditorToolTab
import com.example.model.ExportFormat
import com.example.model.ExportedAsset
import com.example.model.IconLabState
import com.example.model.IconMaskShape
import com.example.model.ImageSource
import com.example.model.NormalizedRect
import com.example.model.PlayAssetPreset
import com.example.model.SaveFolderState
import com.example.model.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class EditorUiState(
    val sourceLabel: String = "Rocket Mascot Sample",
    val originalBitmap: Bitmap? = null,
    val workingBitmap: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val params: EditParams = EditParams(),
    val activeTab: EditorToolTab = EditorToolTab.SPEC_CROP,
    val activeCutoutTool: CutoutTool = CutoutTool.NONE,
    val colorKeyTolerance: Float = 0.18f,
    val colorKeyFeather: Float = 0.07f,
    val magicWandTolerance: Float = 0.18f,
    val brushRadiusNorm: Float = 0.065f,
    val isBusy: Boolean = false,
    val busyMessage: String = "",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isComparingOriginal: Boolean = false,
    val estimatedSizeKb: Int = 0,
    val complianceReport: ComplianceReport? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext get() = getApplication<Application>()

    private val _editor = MutableStateFlow(EditorUiState())
    val editor: StateFlow<EditorUiState> = _editor.asStateFlow()

    private val _iconLab = MutableStateFlow(IconLabState())
    val iconLab: StateFlow<IconLabState> = _iconLab.asStateFlow()

    private val _iconSourceBitmap = MutableStateFlow<Bitmap?>(null)
    val iconSourceBitmap: StateFlow<Bitmap?> = _iconSourceBitmap.asStateFlow()

    private val _iconPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val iconPreviewBitmap: StateFlow<Bitmap?> = _iconPreviewBitmap.asStateFlow()

    private val _iconComplianceReport = MutableStateFlow<ComplianceReport?>(null)
    val iconComplianceReport: StateFlow<ComplianceReport?> = _iconComplianceReport.asStateFlow()

    private val _batchItems = MutableStateFlow<List<BatchItem>>(emptyList())
    val batchItems: StateFlow<List<BatchItem>> = _batchItems.asStateFlow()

    private val _batchConfig = MutableStateFlow(BatchConfig())
    val batchConfig: StateFlow<BatchConfig> = _batchConfig.asStateFlow()

    private val _isBatchRunning = MutableStateFlow(false)
    val isBatchRunning: StateFlow<Boolean> = _isBatchRunning.asStateFlow()

    private val _batchProgress = MutableStateFlow(0f)
    val batchProgress: StateFlow<Float> = _batchProgress.asStateFlow()

    private val _saveFolder = MutableStateFlow(PlayExportEngine.loadSavedFolder(application))
    val saveFolder: StateFlow<SaveFolderState> = _saveFolder.asStateFlow()

    private val _recentExports = MutableStateFlow<List<ExportedAsset>>(emptyList())
    val recentExports: StateFlow<List<ExportedAsset>> = _recentExports.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _darkTheme = MutableStateFlow(true)
    val darkTheme: StateFlow<Boolean> = _darkTheme.asStateFlow()

    private data class Snapshot(val working: Bitmap, val params: EditParams)
    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var previewJob: Job? = null
    private var iconJob: Job? = null
    private var activeSource: ImageSource = ImageSource.DrawableSource(
        R.drawable.img_sample_mascot,
        "Rocket Mascot Sample"
    )

    init {
        loadSampleSource(R.drawable.img_sample_mascot, "Rocket Mascot Sample", PlayAssetPreset.PLAY_STORE_ICON)
        loadSampleBatchSet()
    }

    // --- Save Folder Management (SAF) ---

    fun setSaveFolder(treeUri: Uri) {
        val state = PlayExportEngine.persistSaveFolder(appContext, treeUri)
        _saveFolder.value = state
        postMessage("Save folder set to ${state.displayName}")
    }

    fun resetSaveFolder() {
        PlayExportEngine.clearSavedFolder(appContext)
        _saveFolder.value = SaveFolderState()
        postMessage("Save folder reset to Pictures/PlayCanvas")
    }

    fun toggleTheme() {
        _darkTheme.update { !it }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun postMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun loadUriSource(uri: Uri, preset: PlayAssetPreset? = null) {
        val label = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected Photo"
        loadImageSource(ImageSource.UriSource(uri, label), preset)
    }

    fun loadSampleSource(resId: Int, label: String, preset: PlayAssetPreset? = null) {
        loadImageSource(ImageSource.DrawableSource(resId, label), preset)
    }

    private fun loadImageSource(source: ImageSource, preset: PlayAssetPreset?) {
        activeSource = source
        viewModelScope.launch {
            _editor.update { it.copy(isBusy = true, busyMessage = "Loading asset...") }
            val decoded = ImageProcessingEngine.loadBitmap(appContext, source, maxDimension = 1440)
            if (decoded == null) {
                _editor.update { it.copy(isBusy = false, busyMessage = "") }
                postMessage("Unable to open image")
                return@launch
            }
            undoStack.clear()
            redoStack.clear()
            val targetPreset = preset ?: _editor.value.params.preset
            val initialParams = EditParams(
                preset = targetPreset,
                cropRect = autoFitCropRect(decoded.width, decoded.height, targetPreset),
                exportFormat = targetPreset.defaultFormat,
                backdropMode = if (targetPreset.supportsAlpha) BackdropMode.TRANSPARENT else BackdropMode.GRADIENT,
                iconMaskOverlay = if (targetPreset == PlayAssetPreset.PLAY_STORE_ICON) {
                    IconMaskShape.SAFE_ZONE_ONLY
                } else {
                    IconMaskShape.NONE
                }
            )
            _editor.update {
                it.copy(
                    sourceLabel = source.label,
                    originalBitmap = decoded,
                    workingBitmap = decoded.copy(Bitmap.Config.ARGB_8888, true),
                    params = initialParams,
                    activeCutoutTool = CutoutTool.NONE,
                    isBusy = false,
                    busyMessage = "",
                    canUndo = false,
                    canRedo = false
                )
            }
            if (_iconSourceBitmap.value == null) {
                _iconSourceBitmap.value = decoded.copy(Bitmap.Config.ARGB_8888, true)
                refreshIconPreview()
            }
            refreshPreview()
        }
    }

    fun selectPreset(preset: PlayAssetPreset) {
        val current = _editor.value
        val working = current.workingBitmap
        pushUndo()
        val crop = if (working != null) {
            autoFitCropRect(working.width, working.height, preset)
        } else NormalizedRect()

        val updated = current.params.copy(
            preset = preset,
            cropRect = crop,
            exportFormat = preset.defaultFormat,
            backdropMode = if (!preset.supportsAlpha && current.params.backdropMode == BackdropMode.TRANSPARENT) {
                BackdropMode.GRADIENT
            } else {
                current.params.backdropMode
            },
            cornerRadiusPercent = if (preset == PlayAssetPreset.PLAY_STORE_ICON) 0f else current.params.cornerRadiusPercent,
            iconMaskOverlay = if (preset == PlayAssetPreset.PLAY_STORE_ICON) {
                IconMaskShape.SAFE_ZONE_ONLY
            } else {
                IconMaskShape.NONE
            }
        )
        _editor.update { it.copy(params = updated) }
        refreshPreview()
    }

    fun setEditorTab(tab: EditorToolTab) {
        _editor.update {
            it.copy(
                activeTab = tab,
                activeCutoutTool = if (tab == EditorToolTab.CUTOUT) it.activeCutoutTool else CutoutTool.NONE
            )
        }
    }

    fun setCutoutTool(tool: CutoutTool) {
        _editor.update { it.copy(activeCutoutTool = tool) }
    }

    fun updateCropRect(rect: NormalizedRect, recordUndo: Boolean = false) {
        if (recordUndo) pushUndo()
        val clamped = rect.clamped()
        _editor.update { it.copy(params = it.params.copy(cropRect = clamped)) }
        refreshPreview()
    }

    fun resetCropToPreset() {
        val working = _editor.value.workingBitmap ?: return
        pushUndo()
        val crop = autoFitCropRect(working.width, working.height, _editor.value.params.preset)
        _editor.update { it.copy(params = it.params.copy(cropRect = crop)) }
        refreshPreview()
    }

    fun rotate90(clockwise: Boolean = true) {
        pushUndo()
        _editor.update {
            val next = (it.params.rotationDeg + if (clockwise) 90 else 270) % 360
            it.copy(params = it.params.copy(rotationDeg = next))
        }
        refreshPreview()
    }

    fun toggleFlipHorizontal() {
        pushUndo()
        _editor.update {
            it.copy(params = it.params.copy(flipHorizontal = !it.params.flipHorizontal))
        }
        refreshPreview()
    }

    fun toggleFlipVertical() {
        pushUndo()
        _editor.update {
            it.copy(params = it.params.copy(flipVertical = !it.params.flipVertical))
        }
        refreshPreview()
    }

    fun updateAdjustments(brightness: Float, contrast: Float, saturation: Float) {
        _editor.update {
            it.copy(
                params = it.params.copy(
                    brightness = brightness,
                    contrast = contrast,
                    saturation = saturation
                )
            )
        }
        refreshPreview()
    }

    fun resetAdjustments() {
        pushUndo()
        _editor.update {
            it.copy(params = it.params.copy(brightness = 0f, contrast = 1f, saturation = 1f))
        }
        refreshPreview()
    }

    fun updateFraming(
        cropMode: CropMode = _editor.value.params.cropMode,
        paddingPercent: Float = _editor.value.params.paddingPercent,
        cornerRadiusPercent: Float = _editor.value.params.cornerRadiusPercent,
        backdropMode: BackdropMode = _editor.value.params.backdropMode,
        color1: Int = _editor.value.params.backdropColor1,
        color2: Int = _editor.value.params.backdropColor2
    ) {
        val preset = _editor.value.params.preset
        val safeCorner = if (preset == PlayAssetPreset.PLAY_STORE_ICON) 0f else cornerRadiusPercent
        val safeBackdrop = if (!preset.supportsAlpha && backdropMode == BackdropMode.TRANSPARENT) {
            BackdropMode.SOLID
        } else backdropMode

        _editor.update {
            it.copy(
                params = it.params.copy(
                    cropMode = cropMode,
                    paddingPercent = paddingPercent,
                    cornerRadiusPercent = safeCorner,
                    backdropMode = safeBackdrop,
                    backdropColor1 = color1,
                    backdropColor2 = color2
                )
            )
        }
        refreshPreview()
    }

    fun setIconMaskOverlay(mask: IconMaskShape) {
        _editor.update {
            it.copy(params = it.params.copy(iconMaskOverlay = mask))
        }
    }

    fun toggleRuleOfThirds() {
        _editor.update {
            it.copy(params = it.params.copy(showRuleOfThirds = !it.params.showRuleOfThirds))
        }
    }

    fun updateTextOverlay(
        enabled: Boolean = _editor.value.params.textOverlay.enabled,
        headline: String = _editor.value.params.textOverlay.headline,
        subtitle: String = _editor.value.params.textOverlay.subtitle,
        position: TextPosition = _editor.value.params.textOverlay.position,
        scale: Float = _editor.value.params.textOverlay.scale,
        pillColorArgb: Int = _editor.value.params.textOverlay.pillColorArgb
    ) {
        _editor.update {
            it.copy(
                params = it.params.copy(
                    textOverlay = it.params.textOverlay.copy(
                        enabled = enabled,
                        headline = headline,
                        subtitle = subtitle,
                        position = position,
                        scale = scale,
                        pillColorArgb = pillColorArgb
                    )
                )
            )
        }
        refreshPreview()
    }

    fun updateExportSettings(format: ExportFormat, quality: Int) {
        val preset = _editor.value.params.preset
        val enforcedFormat = if (preset == PlayAssetPreset.PLAY_STORE_ICON) ExportFormat.PNG else format
        _editor.update {
            it.copy(params = it.params.copy(exportFormat = enforcedFormat, jpegQuality = quality))
        }
        refreshPreview()
    }

    fun setComparingOriginal(comparing: Boolean) {
        _editor.update { it.copy(isComparingOriginal = comparing) }
    }

    fun updateCutoutSliders(
        colorKeyTolerance: Float = _editor.value.colorKeyTolerance,
        colorKeyFeather: Float = _editor.value.colorKeyFeather,
        magicWandTolerance: Float = _editor.value.magicWandTolerance,
        brushRadiusNorm: Float = _editor.value.brushRadiusNorm
    ) {
        _editor.update {
            it.copy(
                colorKeyTolerance = colorKeyTolerance,
                colorKeyFeather = colorKeyFeather,
                magicWandTolerance = magicWandTolerance,
                brushRadiusNorm = brushRadiusNorm
            )
        }
    }

    fun runAiBackgroundRemoval() {
        val base = _editor.value.workingBitmap ?: return
        pushUndo()
        viewModelScope.launch {
            _editor.update { it.copy(isBusy = true, busyMessage = "Detecting subject & removing background...") }
            val result = BackgroundRemovalEngine.removeBackgroundAi(base)
            _editor.update {
                it.copy(
                    workingBitmap = result.bitmap,
                    isBusy = false,
                    busyMessage = "",
                    activeCutoutTool = CutoutTool.AI_SUBJECT
                )
            }
            refreshPreview()
            postMessage("${result.methodUsed} applied")
        }
    }

    fun runColorKeyRemoval(targetColor: Int? = null) {
        val base = _editor.value.originalBitmap ?: _editor.value.workingBitmap ?: return
        pushUndo()
        val tol = _editor.value.colorKeyTolerance
        val feather = _editor.value.colorKeyFeather
        viewModelScope.launch {
            _editor.update { it.copy(isBusy = true, busyMessage = "Removing backdrop color...") }
            val out = withContext(Dispatchers.Default) {
                BackgroundRemovalEngine.removeBackgroundColorKey(base, targetColor, tol, feather)
            }
            _editor.update {
                it.copy(
                    workingBitmap = out,
                    isBusy = false,
                    busyMessage = "",
                    activeCutoutTool = CutoutTool.COLOR_KEY
                )
            }
            refreshPreview()
            postMessage("Color-key cutout applied")
        }
    }

    fun applyMagicWandAt(normX: Float, normY: Float) {
        val working = _editor.value.workingBitmap ?: return
        pushUndo()
        val tol = _editor.value.magicWandTolerance
        viewModelScope.launch {
            val out = withContext(Dispatchers.Default) {
                BackgroundRemovalEngine.magicWandErase(working, normX, normY, tol)
            }
            _editor.update { it.copy(workingBitmap = out) }
            refreshPreview()
        }
    }

    fun beginBrushGesture() {
        pushUndo()
    }

    fun applyBrushSegment(fromNormX: Float, fromNormY: Float, toNormX: Float, toNormY: Float, isRestore: Boolean) {
        val working = _editor.value.workingBitmap ?: return
        val original = _editor.value.originalBitmap ?: working
        val radius = _editor.value.brushRadiusNorm
        viewModelScope.launch {
            val updated = withContext(Dispatchers.Default) {
                BackgroundRemovalEngine.applyBrushStroke(
                    working = working,
                    original = original,
                    fromNormX = fromNormX,
                    fromNormY = fromNormY,
                    toNormX = toNormX,
                    toNormY = toNormY,
                    radiusNorm = radius,
                    isRestore = isRestore
                )
            }
            _editor.update { it.copy(workingBitmap = updated) }
            refreshPreview()
        }
    }

    fun restoreOriginalCutout() {
        val original = _editor.value.originalBitmap ?: return
        pushUndo()
        _editor.update {
            it.copy(
                workingBitmap = original.copy(Bitmap.Config.ARGB_8888, true),
                activeCutoutTool = CutoutTool.NONE
            )
        }
        refreshPreview()
        postMessage("Restored original pixels")
    }

    fun undo() {
        val snap = undoStack.removeLastOrNull() ?: return
        val current = _editor.value
        current.workingBitmap?.let { curBmp ->
            redoStack.addLast(Snapshot(curBmp, current.params))
        }
        _editor.update {
            it.copy(
                workingBitmap = snap.working,
                params = snap.params,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        refreshPreview()
    }

    fun redo() {
        val snap = redoStack.removeLastOrNull() ?: return
        val current = _editor.value
        current.workingBitmap?.let { curBmp ->
            undoStack.addLast(Snapshot(curBmp, current.params))
        }
        _editor.update {
            it.copy(
                workingBitmap = snap.working,
                params = snap.params,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        refreshPreview()
    }

    private fun pushUndo() {
        val cur = _editor.value
        val working = cur.workingBitmap ?: return
        if (undoStack.size >= 12) undoStack.removeFirst()
        undoStack.addLast(Snapshot(working.copy(Bitmap.Config.ARGB_8888, true), cur.params))
        redoStack.clear()
        _editor.update { it.copy(canUndo = true, canRedo = false) }
    }

    private fun refreshPreview() {
        previewJob?.cancel()
        val state = _editor.value
        val working = state.workingBitmap ?: return
        previewJob = viewModelScope.launch {
            val (rendered, sizeKb, report) = withContext(Dispatchers.Default) {
                val preview = ImageProcessingEngine.renderEditedAsset(working, state.params, isPreview = true)
                val kb = PlayExportEngine.estimateByteSizeKb(preview, state.params.exportFormat, state.params.jpegQuality)
                val compliance = PlayComplianceEngine.evaluatePreviewCompliance(
                    widthPx = if (state.params.preset == PlayAssetPreset.FREE_CROP) working.width else state.params.preset.widthPx,
                    heightPx = if (state.params.preset == PlayAssetPreset.FREE_CROP) working.height else state.params.preset.heightPx,
                    preset = state.params.preset,
                    format = state.params.exportFormat,
                    estimatedSizeKb = kb,
                    hasCornerRounding = state.params.cornerRadiusPercent > 0f
                )
                Triple(preview, kb, compliance)
            }
            _editor.update {
                it.copy(
                    previewBitmap = rendered,
                    estimatedSizeKb = sizeKb,
                    complianceReport = report
                )
            }
        }
    }

    private suspend fun renderCompliantEditorAsset(state: EditorUiState): com.example.engine.CompliantEncodedAsset? {
        val working = state.workingBitmap ?: return null
        return withContext(Dispatchers.IO) {
            val full = ImageProcessingEngine.loadBitmap(appContext, activeSource, maxDimension = 3840)
            val sourceForRender = if (full != null && state.activeCutoutTool == CutoutTool.NONE &&
                working.width == full.width && working.height == full.height
            ) {
                full
            } else {
                working
            }
            val safeParams = if (state.params.preset == PlayAssetPreset.PLAY_STORE_ICON) {
                state.params.copy(cornerRadiusPercent = 0f, exportFormat = ExportFormat.PNG)
            } else {
                state.params
            }
            val rendered = ImageProcessingEngine.renderEditedAsset(sourceForRender, safeParams, isPreview = false)
            PlayComplianceEngine.prepareAndEncode(
                bitmap = rendered,
                preset = safeParams.preset,
                requestedFormat = safeParams.exportFormat,
                requestedQuality = safeParams.jpegQuality,
                fallbackFillColorArgb = safeParams.backdropColor1
            )
        }
    }

    fun exportEditorAssetToSelectedFolder() {
        val state = _editor.value
        if (state.workingBitmap == null) return
        val folder = _saveFolder.value
        viewModelScope.launch {
            _editor.update { it.copy(isBusy = true, busyMessage = "Verifying Play specs & saving...") }
            val encoded = renderCompliantEditorAsset(state)
            if (encoded == null) {
                _editor.update { it.copy(isBusy = false, busyMessage = "") }
                return@launch
            }
            val baseName = "${state.params.preset.shortTitle.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${encoded.report.widthPx}x${encoded.report.heightPx}_${System.currentTimeMillis()}"
            val saved = PlayExportEngine.saveBytesToDestination(
                appContext,
                encoded.bytes,
                baseName,
                encoded.format,
                folder
            )
            recordExport(
                fileName = saved.fileName,
                dimensions = "${encoded.report.widthPx}×${encoded.report.heightPx}",
                format = encoded.format.name,
                uri = saved.uri,
                destinationLabel = saved.destinationLabel
            )
            _editor.update {
                it.copy(
                    isBusy = false,
                    busyMessage = "",
                    complianceReport = encoded.report
                )
            }
            val complianceTag = if (encoded.report.isCompliant) "Play-compliant" else "Check spec"
            postMessage("Saved $complianceTag (${encoded.report.sizeKb} KB) to ${saved.destinationLabel}")
        }
    }

    fun saveEditorAssetToGoogleDrive() {
        val state = _editor.value
        if (state.workingBitmap == null) return
        viewModelScope.launch {
            _editor.update { it.copy(isBusy = true, busyMessage = "Preparing Play-compliant file for Drive...") }
            val encoded = renderCompliantEditorAsset(state)
            if (encoded == null) {
                _editor.update { it.copy(isBusy = false, busyMessage = "") }
                return@launch
            }
            val fileName = "playcanvas_${state.params.preset.shortTitle.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${encoded.report.widthPx}x${encoded.report.heightPx}.${encoded.format.extension}"
            val shareUri = PlayExportEngine.writeBytesToCacheForShare(appContext, encoded.bytes, fileName)
            _editor.update { it.copy(isBusy = false, busyMessage = "", complianceReport = encoded.report) }
            val openedDrive = PlayExportEngine.launchSaveToGoogleDrive(
                appContext,
                shareUri,
                encoded.format.mimeType,
                fileName
            )
            recordExport(
                fileName = fileName,
                dimensions = "${encoded.report.widthPx}×${encoded.report.heightPx}",
                format = encoded.format.name,
                uri = shareUri,
                destinationLabel = if (openedDrive) "Google Drive" else "Share Sheet"
            )
            if (!openedDrive) {
                postMessage("Google Drive not installed — pick Drive/Cloud from share sheet")
            }
        }
    }

    fun shareEditorAsset() {
        val state = _editor.value
        if (state.workingBitmap == null) return
        viewModelScope.launch {
            _editor.update { it.copy(isBusy = true, busyMessage = "Preparing Play-compliant share...") }
            val encoded = renderCompliantEditorAsset(state)
            if (encoded == null) {
                _editor.update { it.copy(isBusy = false, busyMessage = "") }
                return@launch
            }
            val fileName = "playcanvas_${state.params.preset.shortTitle.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${encoded.report.widthPx}x${encoded.report.heightPx}.${encoded.format.extension}"
            val shareUri = PlayExportEngine.writeBytesToCacheForShare(appContext, encoded.bytes, fileName)
            _editor.update { it.copy(isBusy = false, busyMessage = "", complianceReport = encoded.report) }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = encoded.format.mimeType
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(Intent.createChooser(intent, "Share Play Console Asset").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    // --- Icon Lab ---

    fun sendEditorAssetToIconLab() {
        val working = _editor.value.workingBitmap ?: return
        val cropped = ImageProcessingEngine.applyTransformAndCrop(working, _editor.value.params)
        _iconSourceBitmap.value = cropped
        refreshIconPreview()
        postMessage("Loaded cutout into Icon Lab")
    }

    fun loadUriIntoIconLab(uri: Uri) {
        viewModelScope.launch {
            val bmp = ImageProcessingEngine.loadBitmap(appContext, ImageSource.UriSource(uri, "Icon Source"), 1024)
            if (bmp != null) {
                _iconSourceBitmap.value = bmp
                refreshIconPreview()
            }
        }
    }

    fun runAiCutoutForIconLab() {
        val src = _iconSourceBitmap.value ?: return
        viewModelScope.launch {
            val res = BackgroundRemovalEngine.removeBackgroundAi(src)
            _iconSourceBitmap.value = res.bitmap
            refreshIconPreview()
            postMessage("${res.methodUsed} applied to Icon")
        }
    }

    fun runColorKeyCutoutForIconLab() {
        val src = _iconSourceBitmap.value ?: return
        viewModelScope.launch {
            val out = withContext(Dispatchers.Default) {
                BackgroundRemovalEngine.removeBackgroundColorKey(src, tolerance = 0.20f)
            }
            _iconSourceBitmap.value = out
            refreshIconPreview()
            postMessage("Backdrop removed from Icon")
        }
    }

    fun updateIconLab(transform: (IconLabState) -> IconLabState) {
        _iconLab.update(transform)
        refreshIconPreview()
    }

    private fun refreshIconPreview() {
        iconJob?.cancel()
        val src = _iconSourceBitmap.value ?: return
        val state = _iconLab.value
        iconJob = viewModelScope.launch {
            val (rendered, report) = withContext(Dispatchers.Default) {
                val preview = ImageProcessingEngine.renderIconLabAsset(src, state, targetSize = 512, maskShape = state.previewShape)
                val fullSquare = ImageProcessingEngine.renderIconLabAsset(
                    src,
                    state.copy(cornerRadiusPercent = 0f),
                    targetSize = 512,
                    maskShape = IconMaskShape.NONE
                )
                val estKb = PlayExportEngine.estimateByteSizeKb(fullSquare, ExportFormat.PNG, 100)
                val rep = PlayComplianceEngine.evaluatePreviewCompliance(
                    widthPx = 512,
                    heightPx = 512,
                    preset = PlayAssetPreset.PLAY_STORE_ICON,
                    format = ExportFormat.PNG,
                    estimatedSizeKb = estKb,
                    hasCornerRounding = false
                )
                preview to rep
            }
            _iconPreviewBitmap.value = rendered
            _iconComplianceReport.value = report
        }
    }

    fun exportPlayStore512Icon() {
        val src = _iconSourceBitmap.value ?: return
        val state = _iconLab.value
        val folder = _saveFolder.value
        viewModelScope.launch {
            val encoded = withContext(Dispatchers.Default) {
                val bmp = ImageProcessingEngine.renderIconLabAsset(
                    src,
                    state.copy(cornerRadiusPercent = 0f),
                    targetSize = 512,
                    maskShape = IconMaskShape.NONE
                )
                PlayComplianceEngine.prepareAndEncode(
                    bitmap = bmp,
                    preset = PlayAssetPreset.PLAY_STORE_ICON,
                    requestedFormat = ExportFormat.PNG,
                    requestedQuality = 100,
                    fallbackFillColorArgb = state.backdropColor1
                )
            }
            val baseName = "playstore_icon_512_${System.currentTimeMillis()}"
            val saved = PlayExportEngine.saveBytesToDestination(
                appContext,
                encoded.bytes,
                baseName,
                encoded.format,
                folder
            )
            _iconComplianceReport.value = encoded.report
            recordExport(
                fileName = saved.fileName,
                dimensions = "512×512",
                format = "PNG",
                uri = saved.uri,
                destinationLabel = saved.destinationLabel
            )
            postMessage("Saved 512×512 icon (${encoded.report.sizeKb} KB) to ${saved.destinationLabel}")
        }
    }

    fun saveIconPackToSelectedFolder() {
        val src = _iconSourceBitmap.value ?: return
        val state = _iconLab.value
        val folder = _saveFolder.value
        viewModelScope.launch {
            val (zipBytes, count) = withContext(Dispatchers.Default) {
                PlayExportEngine.buildCompliantIconPackZipBytes(src, state)
            }
            val baseName = "playcanvas_icon_pack_${System.currentTimeMillis()}.zip"
            val saved = PlayExportEngine.saveZipBytesToFolder(appContext, zipBytes, baseName, folder)
            recordExport(saved.fileName, "$count assets", "ZIP", saved.uri, saved.destinationLabel)
            postMessage("Saved $count-file icon pack ZIP to ${saved.destinationLabel}")
        }
    }

    fun saveIconPackToGoogleDrive() {
        val src = _iconSourceBitmap.value ?: return
        val state = _iconLab.value
        viewModelScope.launch {
            val (zipBytes, count) = withContext(Dispatchers.Default) {
                PlayExportEngine.buildCompliantIconPackZipBytes(src, state)
            }
            val fileName = "playcanvas_icon_pack.zip"
            val uri = PlayExportEngine.writeBytesToCacheForShare(appContext, zipBytes, fileName)
            val openedDrive = PlayExportEngine.launchSaveToGoogleDrive(
                appContext,
                uri,
                "application/zip",
                fileName
            )
            recordExport(
                fileName = fileName,
                dimensions = "$count assets",
                format = "ZIP",
                uri = uri,
                destinationLabel = if (openedDrive) "Google Drive" else "Share Sheet"
            )
            if (!openedDrive) {
                postMessage("Google Drive not installed — pick Drive/Cloud from share sheet")
            }
        }
    }

    fun exportIconPackZip(outputUri: Uri) {
        val src = _iconSourceBitmap.value ?: return
        val state = _iconLab.value
        viewModelScope.launch {
            val (zipBytes, count) = withContext(Dispatchers.Default) {
                PlayExportEngine.buildCompliantIconPackZipBytes(src, state)
            }
            PlayExportEngine.writeBytesToUri(appContext, outputUri, zipBytes)
            recordExport("playcanvas_icon_pack.zip", "$count assets", "ZIP", outputUri, "Custom File")
            postMessage("Exported $count Play-compliant icon files to ZIP")
        }
    }

    // --- Batch Studio ---

    fun loadSampleBatchSet() {
        _batchItems.value = listOf(
            BatchItem(
                id = UUID.randomUUID().toString(),
                source = ImageSource.DrawableSource(R.drawable.img_sample_mascot, "Rocket Mascot")
            ),
            BatchItem(
                id = UUID.randomUUID().toString(),
                source = ImageSource.DrawableSource(R.drawable.img_sample_banner, "Feature Ridge Art")
            ),
            BatchItem(
                id = UUID.randomUUID().toString(),
                source = ImageSource.DrawableSource(R.drawable.playcanvas_icon_fg, "Studio Emblem")
            )
        )
    }

    fun addBatchUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val newItems = uris.mapIndexed { idx, uri ->
            val label = uri.lastPathSegment?.substringAfterLast('/') ?: "Asset ${idx + 1}"
            BatchItem(id = UUID.randomUUID().toString(), source = ImageSource.UriSource(uri, label))
        }
        _batchItems.update { it + newItems }
    }

    fun removeBatchItem(id: String) {
        _batchItems.update { list -> list.filterNot { it.id == id } }
    }

    fun clearBatchItems() {
        _batchItems.value = emptyList()
    }

    fun updateBatchConfig(transform: (BatchConfig) -> BatchConfig) {
        _batchConfig.update(transform)
    }

    fun runBatchToSelectedFolder() {
        val items = _batchItems.value
        if (items.isEmpty() || _isBatchRunning.value) return
        val cfg = _batchConfig.value
        val folder = _saveFolder.value

        viewModelScope.launch {
            _isBatchRunning.value = true
            _batchProgress.value = 0f
            var savedCount = 0

            items.forEachIndexed { index, item ->
                markBatchItem(item.id, BatchItemStatus.PROCESSING, "Rendering & validating...")
                val encoded = processSingleBatchItem(item.source, cfg)
                if (encoded != null) {
                    val baseName = "${cfg.filenamePrefix}_${index + 1}_${encoded.report.widthPx}x${encoded.report.heightPx}"
                    val saved = PlayExportEngine.saveBytesToDestination(
                        appContext,
                        encoded.bytes,
                        baseName,
                        encoded.format,
                        folder
                    )
                    recordExport(
                        fileName = saved.fileName,
                        dimensions = "${encoded.report.widthPx}×${encoded.report.heightPx}",
                        format = encoded.format.name,
                        uri = saved.uri,
                        destinationLabel = saved.destinationLabel
                    )
                    savedCount++
                    markBatchItem(
                        item.id,
                        BatchItemStatus.DONE,
                        "${encoded.report.widthPx}×${encoded.report.heightPx} • ${encoded.report.sizeKb} KB • ${encoded.format.extension.uppercase()}"
                    )
                } else {
                    markBatchItem(item.id, BatchItemStatus.ERROR, "Decode failed")
                }
                _batchProgress.value = (index + 1).toFloat() / items.size.toFloat()
            }

            _isBatchRunning.value = false
            postMessage("Batch finished: $savedCount/${items.size} Play-compliant assets saved to ${folder.displayName}")
        }
    }

    fun runBatchToGoogleDrive() {
        val items = _batchItems.value
        if (items.isEmpty() || _isBatchRunning.value) return
        val cfg = _batchConfig.value

        viewModelScope.launch {
            _isBatchRunning.value = true
            _batchProgress.value = 0f
            val uris = ArrayList<Uri>()
            var lastMime = cfg.exportFormat.mimeType

            items.forEachIndexed { index, item ->
                markBatchItem(item.id, BatchItemStatus.PROCESSING, "Preparing for Drive...")
                val encoded = processSingleBatchItem(item.source, cfg)
                if (encoded != null) {
                    val fileName = "${cfg.filenamePrefix}_${index + 1}_${encoded.report.widthPx}x${encoded.report.heightPx}.${encoded.format.extension}"
                    val uri = PlayExportEngine.writeBytesToCacheForShare(appContext, encoded.bytes, fileName)
                    uris.add(uri)
                    lastMime = encoded.format.mimeType
                    markBatchItem(
                        item.id,
                        BatchItemStatus.DONE,
                        "${encoded.report.widthPx}×${encoded.report.heightPx} • ${encoded.report.sizeKb} KB ready"
                    )
                } else {
                    markBatchItem(item.id, BatchItemStatus.ERROR, "Decode failed")
                }
                _batchProgress.value = (index + 1).toFloat() / items.size.toFloat()
            }

            _isBatchRunning.value = false
            if (uris.isNotEmpty()) {
                val openedDrive = PlayExportEngine.launchSaveMultipleToGoogleDrive(
                    appContext,
                    uris,
                    lastMime,
                    "${cfg.filenamePrefix} (${uris.size} Play Console assets)"
                )
                recordExport(
                    fileName = "${cfg.filenamePrefix} (${uris.size} files)",
                    dimensions = "${cfg.preset.widthPx}×${cfg.preset.heightPx}",
                    format = cfg.exportFormat.name,
                    uri = uris.firstOrNull(),
                    destinationLabel = if (openedDrive) "Google Drive" else "Share Sheet"
                )
                if (!openedDrive) {
                    postMessage("Google Drive not installed — pick Drive/Cloud from share sheet")
                }
            }
        }
    }

    fun runBatchToZip(outputUri: Uri) {
        val items = _batchItems.value
        if (items.isEmpty() || _isBatchRunning.value) return
        val cfg = _batchConfig.value

        viewModelScope.launch {
            _isBatchRunning.value = true
            _batchProgress.value = 0f
            val renderedPairs = mutableListOf<Pair<String, ByteArray>>()

            items.forEachIndexed { index, item ->
                markBatchItem(item.id, BatchItemStatus.PROCESSING, "Rendering & validating...")
                val encoded = processSingleBatchItem(item.source, cfg)
                if (encoded != null) {
                    val fileName = "${cfg.filenamePrefix}_${index + 1}_${encoded.report.widthPx}x${encoded.report.heightPx}.${encoded.format.extension}"
                    renderedPairs.add(fileName to encoded.bytes)
                    markBatchItem(
                        item.id,
                        BatchItemStatus.DONE,
                        "${encoded.report.widthPx}×${encoded.report.heightPx} • ${encoded.report.sizeKb} KB packed"
                    )
                } else {
                    markBatchItem(item.id, BatchItemStatus.ERROR, "Decode failed")
                }
                _batchProgress.value = (index + 1).toFloat() / items.size.toFloat()
            }

            if (renderedPairs.isNotEmpty()) {
                val zipBytes = withContext(Dispatchers.Default) {
                    PlayExportEngine.buildZipBytesFromEncoded(renderedPairs)
                }
                PlayExportEngine.writeBytesToUri(appContext, outputUri, zipBytes)
                recordExport(
                    fileName = "${cfg.filenamePrefix}_batch.zip",
                    dimensions = "${renderedPairs.size} files",
                    format = "ZIP",
                    uri = outputUri,
                    destinationLabel = "Custom File"
                )
                postMessage("Exported ${renderedPairs.size} Play-compliant batch assets to ZIP")
            }
            _isBatchRunning.value = false
        }
    }

    private suspend fun processSingleBatchItem(
        source: ImageSource,
        cfg: BatchConfig
    ): com.example.engine.CompliantEncodedAsset? {
        val loaded = ImageProcessingEngine.loadBitmap(appContext, source, maxDimension = 2048) ?: return null
        val cutout = if (cfg.removeBackground) {
            if (cfg.useAiCutout) {
                BackgroundRemovalEngine.removeBackgroundAi(loaded).bitmap
            } else {
                withContext(Dispatchers.Default) {
                    BackgroundRemovalEngine.removeBackgroundColorKey(loaded, tolerance = cfg.colorKeyTolerance)
                }
            }
        } else loaded

        val safeBackdrop = if (!cfg.preset.supportsAlpha && cfg.backdropMode == BackdropMode.TRANSPARENT) {
            BackdropMode.SOLID
        } else cfg.backdropMode

        val params = EditParams(
            preset = cfg.preset,
            cropRect = autoFitCropRect(cutout.width, cutout.height, cfg.preset),
            cropMode = cfg.cropMode,
            brightness = cfg.brightness,
            contrast = cfg.contrast,
            saturation = cfg.saturation,
            paddingPercent = cfg.paddingPercent,
            cornerRadiusPercent = if (cfg.preset == PlayAssetPreset.PLAY_STORE_ICON) 0f else cfg.cornerRadiusPercent,
            backdropMode = safeBackdrop,
            backdropColor1 = cfg.backdropColor1,
            backdropColor2 = cfg.backdropColor2,
            exportFormat = if (cfg.preset == PlayAssetPreset.PLAY_STORE_ICON) ExportFormat.PNG else cfg.exportFormat
        )
        return withContext(Dispatchers.Default) {
            val rendered = ImageProcessingEngine.renderEditedAsset(cutout, params, isPreview = false)
            PlayComplianceEngine.prepareAndEncode(
                bitmap = rendered,
                preset = params.preset,
                requestedFormat = params.exportFormat,
                requestedQuality = 92,
                fallbackFillColorArgb = params.backdropColor1
            )
        }
    }

    private fun markBatchItem(id: String, status: BatchItemStatus, note: String) {
        _batchItems.update { list ->
            list.map { if (it.id == id) it.copy(status = status, outputNote = note) else it }
        }
    }

    private fun recordExport(
        fileName: String,
        dimensions: String,
        format: String,
        uri: Uri?,
        destinationLabel: String = "Pictures/PlayCanvas"
    ) {
        val item = ExportedAsset(
            id = UUID.randomUUID().toString(),
            fileName = fileName,
            dimensions = dimensions,
            format = format,
            uri = uri,
            timestampMs = System.currentTimeMillis(),
            destinationLabel = destinationLabel
        )
        _recentExports.update { (listOf(item) + it).take(12) }
    }

    private fun autoFitCropRect(srcW: Int, srcH: Int, preset: PlayAssetPreset): NormalizedRect {
        val targetRatio = preset.aspectRatio ?: return NormalizedRect()
        val srcRatio = srcW.toFloat() / srcH.coerceAtLeast(1).toFloat()
        return if (srcRatio > targetRatio) {
            val newWidth = (targetRatio / srcRatio).coerceIn(0.1f, 1f)
            val margin = (1f - newWidth) / 2f
            NormalizedRect(margin, 0f, 1f - margin, 1f)
        } else {
            val newHeight = (srcRatio / targetRatio).coerceIn(0.1f, 1f)
            val margin = (1f - newHeight) / 2f
            NormalizedRect(0f, margin, 1f, 1f - margin)
        }
    }
}
