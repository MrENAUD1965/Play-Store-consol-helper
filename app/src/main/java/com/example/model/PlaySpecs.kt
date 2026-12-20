package com.example.model

import android.net.Uri
import androidx.annotation.DrawableRes

enum class ExportFormat(val label: String, val mimeType: String, val extension: String) {
    PNG("PNG (Lossless)", "image/png", "png"),
    JPEG("JPEG (24-bit)", "image/jpeg", "jpg")
}

enum class PlayAssetPreset(
    val title: String,
    val shortTitle: String,
    val widthPx: Int,
    val heightPx: Int,
    val ratioLabel: String,
    val defaultFormat: ExportFormat,
    val supportsAlpha: Boolean,
    val maxFileSizeKb: Int,
    val specHint: String
) {
    PLAY_STORE_ICON(
        title = "App Icon (Hi-res)",
        shortTitle = "512 Icon",
        widthPx = 512,
        heightPx = 512,
        ratioLabel = "1:1",
        defaultFormat = ExportFormat.PNG,
        supportsAlpha = true,
        maxFileSizeKb = 1024,
        specHint = "32-bit PNG • 512×512 px • sRGB • Full square • Max 1024 KB"
    ),
    FEATURE_GRAPHIC(
        title = "Feature Graphic",
        shortTitle = "Feature",
        widthPx = 1024,
        heightPx = 500,
        ratioLabel = "1024:500",
        defaultFormat = ExportFormat.JPEG,
        supportsAlpha = false,
        maxFileSizeKb = 15360,
        specHint = "JPEG or 24-bit PNG • 1024×500 px • No alpha • Max 15 MB"
    ),
    PHONE_PORTRAIT(
        title = "Phone Screenshot",
        shortTitle = "Phone 9:16",
        widthPx = 1080,
        heightPx = 1920,
        ratioLabel = "9:16",
        defaultFormat = ExportFormat.JPEG,
        supportsAlpha = false,
        maxFileSizeKb = 8192,
        specHint = "JPEG or 24-bit PNG • 1080×1920 px • No alpha • Max 8 MB"
    ),
    PHONE_LANDSCAPE(
        title = "Phone Landscape",
        shortTitle = "Phone 16:9",
        widthPx = 1920,
        heightPx = 1080,
        ratioLabel = "16:9",
        defaultFormat = ExportFormat.JPEG,
        supportsAlpha = false,
        maxFileSizeKb = 8192,
        specHint = "JPEG or 24-bit PNG • 1920×1080 px • No alpha • Max 8 MB"
    ),
    TABLET_7(
        title = "7\" Tablet",
        shortTitle = "7\" Tablet",
        widthPx = 1200,
        heightPx = 1920,
        ratioLabel = "5:8",
        defaultFormat = ExportFormat.JPEG,
        supportsAlpha = false,
        maxFileSizeKb = 8192,
        specHint = "JPEG or 24-bit PNG • 1200×1920 px • No alpha • Max 8 MB"
    ),
    TABLET_10(
        title = "10\" Tablet",
        shortTitle = "10\" Tablet",
        widthPx = 1600,
        heightPx = 2560,
        ratioLabel = "5:8",
        defaultFormat = ExportFormat.JPEG,
        supportsAlpha = false,
        maxFileSizeKb = 8192,
        specHint = "JPEG or 24-bit PNG • 1600×2560 px • No alpha • Max 8 MB"
    ),
    TV_BANNER(
        title = "Android TV Banner",
        shortTitle = "TV Banner",
        widthPx = 1280,
        heightPx = 720,
        ratioLabel = "16:9",
        defaultFormat = ExportFormat.PNG,
        supportsAlpha = false,
        maxFileSizeKb = 8192,
        specHint = "JPEG or 24-bit PNG • 1280×720 px • No alpha • Max 8 MB"
    ),
    SQUARE_PROMO(
        title = "Square Promo",
        shortTitle = "1:1 Promo",
        widthPx = 1080,
        heightPx = 1080,
        ratioLabel = "1:1",
        defaultFormat = ExportFormat.JPEG,
        supportsAlpha = false,
        maxFileSizeKb = 8192,
        specHint = "JPEG or 24-bit PNG • 1080×1080 px • No alpha • Max 8 MB"
    ),
    FREE_CROP(
        title = "Free / Custom",
        shortTitle = "Free",
        widthPx = 0,
        heightPx = 0,
        ratioLabel = "Free",
        defaultFormat = ExportFormat.JPEG,
        supportsAlpha = false,
        maxFileSizeKb = 8192,
        specHint = "320–3840 px/side • Ratio ≤ 2:1 • sRGB • No alpha • Max 8 MB"
    );

    val aspectRatio: Float?
        get() = if (widthPx > 0 && heightPx > 0) widthPx.toFloat() / heightPx.toFloat() else null
}

data class ComplianceCheckItem(
    val label: String,
    val detail: String,
    val passed: Boolean
)

data class ComplianceReport(
    val isCompliant: Boolean,
    val finalFormat: ExportFormat,
    val widthPx: Int,
    val heightPx: Int,
    val sizeKb: Int,
    val hasAlpha: Boolean,
    val checks: List<ComplianceCheckItem>
)

data class SaveFolderState(
    val treeUri: Uri? = null,
    val displayName: String = "Pictures/PlayCanvas"
) {
    val isCustomFolder: Boolean get() = treeUri != null
}

enum class IconMaskShape(val label: String) {
    NONE("Full Square"),
    SAFE_ZONE_ONLY("Safe Zone"),
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded"),
    TEARDROP("Teardrop")
}

enum class BackdropMode(val label: String) {
    TRANSPARENT("Transparent"),
    SOLID("Solid"),
    GRADIENT("Gradient"),
    BLURRED_SOURCE("Blur Fill")
}

enum class CropMode(val label: String) {
    FILL_CROP("Fill & Crop"),
    FIT_PAD("Fit Inside")
}

enum class CutoutTool(val label: String) {
    NONE("Off"),
    AI_SUBJECT("AI Auto"),
    COLOR_KEY("Color Key"),
    MAGIC_WAND("Magic Wand"),
    BRUSH_ERASE("Eraser"),
    BRUSH_RESTORE("Restore")
}

enum class EditorToolTab(val label: String) {
    SPEC_CROP("Spec & Crop"),
    CUTOUT("Cutout"),
    ADJUST("Adjust"),
    BACKDROP("Backdrop"),
    TEXT("Text"),
    EXPORT("Export")
}

enum class TextPosition(val label: String) {
    TOP("Top"),
    CENTER("Center"),
    BOTTOM("Bottom")
}

data class NormalizedRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val width: Float get() = (right - left).coerceAtLeast(0.05f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.05f)

    fun clamped(): NormalizedRect {
        val l = left.coerceIn(0f, 0.92f)
        val t = top.coerceIn(0f, 0.92f)
        val r = right.coerceIn(l + 0.08f, 1f)
        val b = bottom.coerceIn(t + 0.08f, 1f)
        return NormalizedRect(l, t, r, b)
    }
}

data class TextOverlayConfig(
    val enabled: Boolean = false,
    val headline: String = "New App Update",
    val subtitle: String = "Available on Google Play",
    val textColorArgb: Int = 0xFFFFFFFF.toInt(),
    val pillColorArgb: Int = 0xCC111827.toInt(),
    val position: TextPosition = TextPosition.BOTTOM,
    val scale: Float = 1f
)

data class EditParams(
    val preset: PlayAssetPreset = PlayAssetPreset.PLAY_STORE_ICON,
    val cropRect: NormalizedRect = NormalizedRect(),
    val cropMode: CropMode = CropMode.FILL_CROP,
    val rotationDeg: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val brightness: Float = 0f,      // -100..100
    val contrast: Float = 1f,        // 0.5..1.8
    val saturation: Float = 1f,      // 0..2.0
    val paddingPercent: Float = 0f,  // 0..35
    val cornerRadiusPercent: Float = 0f, // 0..50
    val backdropMode: BackdropMode = BackdropMode.TRANSPARENT,
    val backdropColor1: Int = 0xFF171B27.toInt(),
    val backdropColor2: Int = 0xFF4F46E5.toInt(),
    val iconMaskOverlay: IconMaskShape = IconMaskShape.SAFE_ZONE_ONLY,
    val showRuleOfThirds: Boolean = true,
    val exportFormat: ExportFormat = ExportFormat.PNG,
    val jpegQuality: Int = 92,
    val textOverlay: TextOverlayConfig = TextOverlayConfig()
)

sealed class ImageSource(val label: String) {
    data class UriSource(val uri: Uri, val displayName: String) : ImageSource(displayName)
    data class DrawableSource(@DrawableRes val resId: Int, val displayName: String) : ImageSource(displayName)
}

enum class BatchItemStatus {
    PENDING,
    PROCESSING,
    DONE,
    ERROR
}

data class BatchItem(
    val id: String,
    val source: ImageSource,
    val status: BatchItemStatus = BatchItemStatus.PENDING,
    val outputNote: String = ""
)

data class BatchConfig(
    val preset: PlayAssetPreset = PlayAssetPreset.PHONE_PORTRAIT,
    val cropMode: CropMode = CropMode.FIT_PAD,
    val removeBackground: Boolean = false,
    val useAiCutout: Boolean = true,
    val colorKeyTolerance: Float = 0.16f,
    val paddingPercent: Float = 8f,
    val cornerRadiusPercent: Float = 8f,
    val backdropMode: BackdropMode = BackdropMode.GRADIENT,
    val backdropColor1: Int = 0xFF0F172A.toInt(),
    val backdropColor2: Int = 0xFF4F46E5.toInt(),
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val exportFormat: ExportFormat = ExportFormat.JPEG,
    val filenamePrefix: String = "play_asset",
    val alsoGenerateIconPack: Boolean = false
)

data class IconLabState(
    val foregroundScalePercent: Float = 72f, // 40..100 (% inside 108dp canvas; 61% = 66dp safe zone)
    val cornerRadiusPercent: Float = 0f,     // Play Store 512x512 icon MUST be full square (0%)
    val backdropMode: BackdropMode = BackdropMode.GRADIENT,
    val backdropColor1: Int = 0xFF171B27.toInt(),
    val backdropColor2: Int = 0xFF4338CA.toInt(),
    val addDropShadow: Boolean = true,
    val showSafeZoneRing: Boolean = true,
    val previewShape: IconMaskShape = IconMaskShape.SQUIRCLE,
    val appLabelPreview: String = "PlayCanvas"
)

data class ExportedAsset(
    val id: String,
    val fileName: String,
    val dimensions: String,
    val format: String,
    val uri: Uri?,
    val timestampMs: Long,
    val destinationLabel: String = "Pictures/PlayCanvas"
)
