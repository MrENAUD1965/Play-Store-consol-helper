package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import com.example.model.BackdropMode
import com.example.model.CropMode
import com.example.model.EditParams
import com.example.model.IconLabState
import com.example.model.IconMaskShape
import com.example.model.ImageSource
import com.example.model.PlayAssetPreset
import com.example.model.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageProcessingEngine {

    suspend fun loadBitmap(
        context: Context,
        source: ImageSource,
        maxDimension: Int = 1440
    ): Bitmap? = withContext(Dispatchers.IO) {
        when (source) {
            is ImageSource.DrawableSource -> decodeDrawable(context, source.resId, maxDimension)
            is ImageSource.UriSource -> decodeUri(context, source.uri, maxDimension)
        }
    }

    private fun decodeDrawable(context: Context, resId: Int, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, opts)
        val sampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeResource(context.resources, resId, decodeOpts) ?: return null
        return scaleDownIfNeeded(raw, maxDim)
    }

    private fun decodeUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: return null

        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val oriented = applyExifOrientation(context, uri, decoded)
        return scaleDownIfNeeded(oriented, maxDim)
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }

    private fun calculateInSampleSize(w: Int, h: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val largest = max(w, h)
        while (largest / inSampleSize > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        val mutable = if (bitmap.config != Bitmap.Config.ARGB_8888 || !bitmap.isMutable) {
            bitmap.copy(Bitmap.Config.ARGB_8888, true)
        } else bitmap
        if (largest <= maxDim) return mutable

        val scale = maxDim.toFloat() / largest.toFloat()
        val nw = max(1, (mutable.width * scale).roundToInt())
        val nh = max(1, (mutable.height * scale).roundToInt())
        return Bitmap.createScaledBitmap(mutable, nw, nh, true)
    }

    fun applyTransformAndCrop(source: Bitmap, params: EditParams): Bitmap {
        val matrix = Matrix()
        if (params.rotationDeg != 0) {
            matrix.postRotate(params.rotationDeg.toFloat())
        }
        val sx = if (params.flipHorizontal) -1f else 1f
        val sy = if (params.flipVertical) -1f else 1f
        if (sx != 1f || sy != 1f) {
            matrix.postScale(sx, sy)
        }
        val transformed = if (!matrix.isIdentity) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else source

        val crop = params.cropRect.clamped()
        val cx = (crop.left * transformed.width).roundToInt().coerceIn(0, transformed.width - 1)
        val cy = (crop.top * transformed.height).roundToInt().coerceIn(0, transformed.height - 1)
        val cw = (crop.width * transformed.width).roundToInt().coerceIn(1, transformed.width - cx)
        val ch = (crop.height * transformed.height).roundToInt().coerceIn(1, transformed.height - cy)

        return if (cx == 0 && cy == 0 && cw == transformed.width && ch == transformed.height) {
            transformed
        } else {
            Bitmap.createBitmap(transformed, cx, cy, cw, ch)
        }
    }

    fun renderEditedAsset(
        source: Bitmap,
        params: EditParams,
        isPreview: Boolean = true
    ): Bitmap {
        val cropped = applyTransformAndCrop(source, params)
        val adjusted = applyColorAdjustments(
            cropped,
            brightness = params.brightness,
            contrast = params.contrast,
            saturation = params.saturation
        )

        val (targetW, targetH) = computeOutputDimensions(
            sourceW = adjusted.width,
            sourceH = adjusted.height,
            preset = params.preset,
            isPreview = isPreview
        )

        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Backdrop
        val effectiveBackdrop = if (!params.preset.supportsAlpha && params.backdropMode == BackdropMode.TRANSPARENT) {
            BackdropMode.SOLID
        } else params.backdropMode

        drawBackdrop(
            canvas = canvas,
            w = targetW,
            h = targetH,
            mode = effectiveBackdrop,
            color1 = params.backdropColor1,
            color2 = params.backdropColor2,
            blurSource = adjusted
        )

        // 2. Inset & placement
        val padPx = (min(targetW, targetH) * (params.paddingPercent / 100f) * 0.5f)
        val availRect = RectF(padPx, padPx, targetW - padPx, targetH - padPx)
        val destRect = computePlacementRect(
            srcW = adjusted.width.toFloat(),
            srcH = adjusted.height.toFloat(),
            avail = availRect,
            cropMode = params.cropMode
        )

        val radiusPx = min(availRect.width(), availRect.height()) * (params.cornerRadiusPercent / 100f)
        val saveCount = canvas.save()
        val clipRect = if (params.cropMode == CropMode.FILL_CROP) availRect else destRect
        if (radiusPx > 0.5f) {
            val clipPath = Path().apply {
                addRoundRect(clipRect, radiusPx, radiusPx, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
        } else {
            canvas.clipRect(availRect)
        }

        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(adjusted, null, destRect, bitmapPaint)
        canvas.restoreToCount(saveCount)

        // 3. Optional Play Store headline badge overlay
        if (params.textOverlay.enabled && (params.textOverlay.headline.isNotBlank() || params.textOverlay.subtitle.isNotBlank())) {
            drawTextOverlay(canvas, targetW, targetH, params)
        }

        return out
    }

    fun renderIconLabAsset(
        source: Bitmap,
        state: IconLabState,
        targetSize: Int = 512,
        maskShape: IconMaskShape = state.previewShape
    ): Bitmap {
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val saveCount = canvas.save()
        applyIconShapeClip(canvas, targetSize.toFloat(), maskShape, state.cornerRadiusPercent)

        drawBackdrop(
            canvas = canvas,
            w = targetSize,
            h = targetSize,
            mode = state.backdropMode,
            color1 = state.backdropColor1,
            color2 = state.backdropColor2,
            blurSource = source
        )

        val scale = (state.foregroundScalePercent / 100f).coerceIn(0.35f, 1.0f)
        val maxBox = targetSize * scale
        val srcRatio = source.width.toFloat() / max(1, source.height).toFloat()
        val drawW: Float
        val drawH: Float
        if (srcRatio >= 1f) {
            drawW = maxBox
            drawH = maxBox / srcRatio
        } else {
            drawH = maxBox
            drawW = maxBox * srcRatio
        }
        val left = (targetSize - drawW) / 2f
        val top = (targetSize - drawH) / 2f
        val destRect = RectF(left, top, left + drawW, top + drawH)

        if (state.addDropShadow) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(72, 0, 0, 0)
                setShadowLayer(targetSize * 0.04f, 0f, targetSize * 0.025f, Color.argb(95, 0, 0, 0))
            }
            val shadowRect = RectF(destRect).apply { inset(drawW * 0.06f, drawH * 0.06f) }
            canvas.drawRoundRect(shadowRect, drawW * 0.16f, drawW * 0.16f, shadowPaint)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, null, destRect, paint)
        canvas.restoreToCount(saveCount)
        return out
    }

    fun renderAdaptiveForeground(source: Bitmap, scalePercent: Float, size: Int = 432): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        // Map 100% scale to the 66/108 safe zone (~61.1% of 432px)
        val safeFraction = 66f / 108f
        val box = size * safeFraction * (scalePercent / 75f).coerceIn(0.45f, 1.35f)
        val srcRatio = source.width.toFloat() / max(1, source.height).toFloat()
        val drawW = if (srcRatio >= 1f) box else box * srcRatio
        val drawH = if (srcRatio >= 1f) box / srcRatio else box
        val left = (size - drawW) / 2f
        val top = (size - drawH) / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, null, RectF(left, top, left + drawW, top + drawH), paint)
        return out
    }

    fun renderAdaptiveBackground(state: IconLabState, size: Int = 432): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val mode = if (state.backdropMode == BackdropMode.TRANSPARENT) BackdropMode.SOLID else state.backdropMode
        drawBackdrop(canvas, size, size, mode, state.backdropColor1, state.backdropColor2, null)
        return out
    }

    fun maskCircleBitmap(source: Bitmap, size: Int): Bitmap {
        val scaled = if (source.width == size && source.height == size) source
        else Bitmap.createScaledBitmap(source, size, size, true)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val path = Path().apply {
            addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
        }
        canvas.clipPath(path)
        canvas.drawBitmap(scaled, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun applyIconShapeClip(
        canvas: Canvas,
        size: Float,
        shape: IconMaskShape,
        cornerPercent: Float
    ) {
        val path = Path()
        val rect = RectF(0f, 0f, size, size)
        when (shape) {
            IconMaskShape.CIRCLE -> path.addOval(rect, Path.Direction.CW)
            IconMaskShape.SQUIRCLE -> {
                val r = size * 0.28f
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            }
            IconMaskShape.ROUNDED_SQUARE -> {
                val r = size * 0.18f
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            }
            IconMaskShape.TEARDROP -> {
                val r = size * 0.48f
                val small = size * 0.12f
                path.addRoundRect(
                    rect,
                    floatArrayOf(r, r, r, r, small, small, r, r),
                    Path.Direction.CW
                )
            }
            IconMaskShape.NONE -> {
                path.addRect(rect, Path.Direction.CW)
            }
            IconMaskShape.SAFE_ZONE_ONLY -> {
                val r = size * (cornerPercent / 100f).coerceIn(0f, 0.5f)
                if (r > 0.5f) path.addRoundRect(rect, r, r, Path.Direction.CW)
                else path.addRect(rect, Path.Direction.CW)
            }
        }
        canvas.clipPath(path)
    }

    private fun applyColorAdjustments(
        source: Bitmap,
        brightness: Float,
        contrast: Float,
        saturation: Float
    ): Bitmap {
        if (brightness == 0f && contrast == 1f && saturation == 1f) return source

        val cm = ColorMatrix()
        cm.setSaturation(saturation)

        val translate = brightness * 1.4f + (1f - contrast) * 128f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun drawBackdrop(
        canvas: Canvas,
        w: Int,
        h: Int,
        mode: BackdropMode,
        color1: Int,
        color2: Int,
        blurSource: Bitmap?
    ) {
        when (mode) {
            BackdropMode.TRANSPARENT -> Unit
            BackdropMode.SOLID -> {
                canvas.drawColor(color1)
            }
            BackdropMode.GRADIENT -> {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w.toFloat(), h.toFloat(),
                        color1, color2, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            }
            BackdropMode.BLURRED_SOURCE -> {
                if (blurSource != null) {
                    val blurred = fastBlurBackdrop(blurSource)
                    val rect = computePlacementRect(
                        blurred.width.toFloat(),
                        blurred.height.toFloat(),
                        RectF(0f, 0f, w.toFloat(), h.toFloat()),
                        CropMode.FILL_CROP
                    )
                    canvas.drawBitmap(blurred, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
                    canvas.drawColor(Color.argb(60, 10, 12, 20))
                } else {
                    canvas.drawColor(color1)
                }
            }
        }
    }

    private fun fastBlurBackdrop(source: Bitmap): Bitmap {
        val tinyW = max(16, source.width / 16)
        val tinyH = max(16, source.height / 16)
        val tiny = Bitmap.createScaledBitmap(source, tinyW, tinyH, true)
        return Bitmap.createScaledBitmap(tiny, max(32, tinyW * 4), max(32, tinyH * 4), true)
    }

    private fun drawTextOverlay(canvas: Canvas, w: Int, h: Int, params: EditParams) {
        val cfg = params.textOverlay
        val minSide = min(w, h).toFloat()
        val scale = cfg.scale.coerceIn(0.6f, 1.8f)

        val titleSize = (minSide * 0.068f * scale).coerceAtLeast(14f)
        val subSize = (minSide * 0.036f * scale).coerceAtLeast(10f)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cfg.textColorArgb
            textSize = titleSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cfg.textColorArgb
            alpha = 215
            textSize = subSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }

        val hasTitle = cfg.headline.isNotBlank()
        val hasSub = cfg.subtitle.isNotBlank()
        val titleW = if (hasTitle) titlePaint.measureText(cfg.headline) else 0f
        val subW = if (hasSub) subPaint.measureText(cfg.subtitle) else 0f
        val boxW = min(w * 0.88f, max(titleW, subW) + minSide * 0.14f)
        val padY = minSide * 0.038f
        val lineGap = if (hasTitle && hasSub) minSide * 0.018f else 0f
        val boxH = padY * 2f + (if (hasTitle) titleSize else 0f) + lineGap + (if (hasSub) subSize else 0f)

        val centerY = when (cfg.position) {
            TextPosition.TOP -> h * 0.14f + boxH / 2f
            TextPosition.CENTER -> h * 0.5f
            TextPosition.BOTTOM -> h * 0.86f - boxH / 2f
        }
        val pillRect = RectF(
            (w - boxW) / 2f,
            centerY - boxH / 2f,
            (w + boxW) / 2f,
            centerY + boxH / 2f
        )
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cfg.pillColorArgb
        }
        canvas.drawRoundRect(pillRect, minSide * 0.045f, minSide * 0.045f, pillPaint)

        var cursorY = pillRect.top + padY
        if (hasTitle) {
            cursorY += titleSize * 0.86f
            canvas.drawText(cfg.headline, w / 2f, cursorY, titlePaint)
            cursorY += lineGap
        }
        if (hasSub) {
            cursorY += subSize * 0.9f
            canvas.drawText(cfg.subtitle, w / 2f, cursorY, subPaint)
        }
    }

    private fun computeOutputDimensions(
        sourceW: Int,
        sourceH: Int,
        preset: PlayAssetPreset,
        isPreview: Boolean
    ): Pair<Int, Int> {
        if (preset == PlayAssetPreset.FREE_CROP) {
            val limit = if (isPreview) 840 else 2400
            val largest = max(sourceW, sourceH)
            return if (largest <= limit) sourceW to sourceH
            else {
                val s = limit.toFloat() / largest.toFloat()
                max(1, (sourceW * s).roundToInt()) to max(1, (sourceH * s).roundToInt())
            }
        }
        if (!isPreview) return preset.widthPx to preset.heightPx

        val limit = 860f
        val largest = max(preset.widthPx, preset.heightPx).toFloat()
        return if (largest <= limit) preset.widthPx to preset.heightPx
        else {
            val s = limit / largest
            max(1, (preset.widthPx * s).roundToInt()) to max(1, (preset.heightPx * s).roundToInt())
        }
    }

    private fun computePlacementRect(
        srcW: Float,
        srcH: Float,
        avail: RectF,
        cropMode: CropMode
    ): RectF {
        val availW = avail.width().coerceAtLeast(1f)
        val availH = avail.height().coerceAtLeast(1f)
        val scale = when (cropMode) {
            CropMode.FILL_CROP -> max(availW / srcW, availH / srcH)
            CropMode.FIT_PAD -> min(availW / srcW, availH / srcH)
        }
        val drawW = srcW * scale
        val drawH = srcH * scale
        val left = avail.centerX() - drawW / 2f
        val top = avail.centerY() - drawH / 2f
        return RectF(left, top, left + drawW, top + drawH)
    }
}
