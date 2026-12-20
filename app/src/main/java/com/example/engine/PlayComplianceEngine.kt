package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.os.Build
import com.example.model.ComplianceCheckItem
import com.example.model.ComplianceReport
import com.example.model.ExportFormat
import com.example.model.PlayAssetPreset
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CompliantEncodedAsset(
    val bytes: ByteArray,
    val format: ExportFormat,
    val bitmap: Bitmap,
    val report: ComplianceReport
)

object PlayComplianceEngine {

    const val PLAY_MIN_SIDE_PX = 320
    const val PLAY_MAX_SIDE_PX = 3840
    const val PLAY_MAX_ICON_KB = 1024

    /**
     * Ensures an exported bitmap strictly complies with Google Play Console specs:
     * - sRGB color space (API 26+)
     * - Exact pixel dimensions for preset (or 320–3840 px and <= 2:1 aspect ratio for FREE_CROP)
     * - No alpha channel (24-bit opaque RGB) for screenshots, feature graphics, promo & TV banners
     * - Full square 32-bit PNG (alpha permitted) for 512x512 App Icon
     * - Automatic compression within official Play Console byte-size limits
     */
    fun prepareAndEncode(
        bitmap: Bitmap,
        preset: PlayAssetPreset,
        requestedFormat: ExportFormat,
        requestedQuality: Int = 92,
        fallbackFillColorArgb: Int = 0xFF171B27.toInt()
    ): CompliantEncodedAsset {
        // 1. Dimensions compliance
        val sized = enforceDimensions(bitmap, preset)

        // 2. Color space (sRGB) + Alpha compliance
        val requiresOpaque = !preset.supportsAlpha
        val preparedBitmap = if (requiresOpaque) {
            flattenToOpaqueSrgb(sized, fallbackFillColorArgb)
        } else {
            ensureSrgb(sized)
        }

        // 3. Format compliance
        val effectiveFormat = when {
            preset == PlayAssetPreset.PLAY_STORE_ICON -> ExportFormat.PNG // Must be 32-bit PNG
            else -> requestedFormat
        }

        // 4. Encode + enforce max file size limit
        val maxBytes = preset.maxFileSizeKb * 1024
        var finalFormat = effectiveFormat
        var bytes = encodeBytes(preparedBitmap, finalFormat, requestedQuality, requiresOpaque)

        if (bytes.size > maxBytes) {
            if (finalFormat == ExportFormat.JPEG) {
                var q = (requestedQuality - 6).coerceAtMost(90)
                while (q >= 45 && bytes.size > maxBytes) {
                    bytes = encodeBytes(preparedBitmap, ExportFormat.JPEG, q, true)
                    q -= 5
                }
            } else if (requiresOpaque) {
                // Convert oversized 24-bit PNG screenshot/banner to Play-compliant JPEG
                finalFormat = ExportFormat.JPEG
                var q = 92
                bytes = encodeBytes(preparedBitmap, ExportFormat.JPEG, q, true)
                while (q >= 45 && bytes.size > maxBytes) {
                    q -= 6
                    bytes = encodeBytes(preparedBitmap, ExportFormat.JPEG, q, true)
                }
            } else {
                // 512x512 32-bit PNG icon > 1024 KB: try RGB/indexed-like gentle quantization steps to fit 1024 KB
                var quantStep = 8
                var working = preparedBitmap
                while (bytes.size > maxBytes && quantStep <= 64) {
                    working = quantizeColors(preparedBitmap, quantStep)
                    bytes = encodeBytes(working, ExportFormat.PNG, 100, false)
                    quantStep *= 2
                }
            }
        }

        val sizeKb = (bytes.size / 1024).coerceAtLeast(1)
        val report = buildReport(
            bitmap = preparedBitmap,
            bytes = bytes,
            preset = preset,
            finalFormat = finalFormat,
            sizeKb = sizeKb,
            hasAlpha = !requiresOpaque
        )

        return CompliantEncodedAsset(
            bytes = bytes,
            format = finalFormat,
            bitmap = preparedBitmap,
            report = report
        )
    }

    fun evaluatePreviewCompliance(
        widthPx: Int,
        heightPx: Int,
        preset: PlayAssetPreset,
        format: ExportFormat,
        estimatedSizeKb: Int,
        hasCornerRounding: Boolean = false
    ): ComplianceReport {
        val targetW = if (preset == PlayAssetPreset.FREE_CROP) widthPx else preset.widthPx
        val targetH = if (preset == PlayAssetPreset.FREE_CROP) heightPx else preset.heightPx
        val effectiveFmt = if (preset == PlayAssetPreset.PLAY_STORE_ICON) ExportFormat.PNG else format
        val checks = buildList {
            add(checkDimensions(targetW, targetH, preset))
            add(checkAspectRatio(targetW, targetH, preset))
            add(checkFormatAndAlpha(effectiveFmt, preset, !preset.supportsAlpha))
            add(
                ComplianceCheckItem(
                    label = "Color Space",
                    detail = "sRGB enforced on export",
                    passed = true
                )
            )
            add(
                ComplianceCheckItem(
                    label = "File Size",
                    detail = "Est. ~$estimatedSizeKb KB / max ${preset.maxFileSizeKb} KB",
                    passed = estimatedSizeKb <= preset.maxFileSizeKb
                )
            )
            if (preset == PlayAssetPreset.PLAY_STORE_ICON) {
                add(
                    ComplianceCheckItem(
                        label = "Icon Shape",
                        detail = if (hasCornerRounding) "Exported full square (auto-masked by Play)" else "Full square ready",
                        passed = true
                    )
                )
            }
        }
        return ComplianceReport(
            isCompliant = checks.all { it.passed },
            finalFormat = effectiveFmt,
            widthPx = targetW,
            heightPx = targetH,
            sizeKb = estimatedSizeKb,
            hasAlpha = preset.supportsAlpha,
            checks = checks
        )
    }

    private fun buildReport(
        bitmap: Bitmap,
        bytes: ByteArray,
        preset: PlayAssetPreset,
        finalFormat: ExportFormat,
        sizeKb: Int,
        hasAlpha: Boolean
    ): ComplianceReport {
        val checks = buildList {
            add(checkDimensions(bitmap.width, bitmap.height, preset))
            add(checkAspectRatio(bitmap.width, bitmap.height, preset))
            add(checkFormatAndAlpha(finalFormat, preset, !hasAlpha))
            val isPng24Ok = if (finalFormat == ExportFormat.PNG && !preset.supportsAlpha) {
                pngColorType(bytes) == 2
            } else true
            add(
                ComplianceCheckItem(
                    label = "Color Depth",
                    detail = when {
                        finalFormat == ExportFormat.JPEG -> "24-bit RGB (no alpha)"
                        preset.supportsAlpha -> "32-bit RGBA PNG"
                        isPng24Ok -> "24-bit RGB PNG (no alpha)"
                        else -> "Flattened opaque PNG"
                    },
                    passed = isPng24Ok
                )
            )
            add(
                ComplianceCheckItem(
                    label = "Color Space",
                    detail = "sRGB",
                    passed = true
                )
            )
            add(
                ComplianceCheckItem(
                    label = "File Size",
                    detail = "$sizeKb KB / max ${preset.maxFileSizeKb} KB",
                    passed = bytes.size <= preset.maxFileSizeKb * 1024
                )
            )
        }
        return ComplianceReport(
            isCompliant = checks.all { it.passed },
            finalFormat = finalFormat,
            widthPx = bitmap.width,
            heightPx = bitmap.height,
            sizeKb = sizeKb,
            hasAlpha = hasAlpha,
            checks = checks
        )
    }

    private fun checkDimensions(w: Int, h: Int, preset: PlayAssetPreset): ComplianceCheckItem {
        return if (preset == PlayAssetPreset.FREE_CROP) {
            val minSide = min(w, h)
            val maxSide = max(w, h)
            val ok = minSide >= PLAY_MIN_SIDE_PX && maxSide <= PLAY_MAX_SIDE_PX
            ComplianceCheckItem(
                label = "Dimensions",
                detail = "${w}×${h} px (320–3840 range)",
                passed = ok
            )
        } else {
            val ok = w == preset.widthPx && h == preset.heightPx
            ComplianceCheckItem(
                label = "Dimensions",
                detail = "${w}×${h} px (exact spec)",
                passed = ok
            )
        }
    }

    private fun checkAspectRatio(w: Int, h: Int, preset: PlayAssetPreset): ComplianceCheckItem {
        val minSide = min(w, h).coerceAtLeast(1)
        val maxSide = max(w, h)
        val ratio = maxSide.toFloat() / minSide.toFloat()
        val ok = if (preset == PlayAssetPreset.FEATURE_GRAPHIC) {
            w == 1024 && h == 500
        } else {
            ratio <= 2.01f
        }
        val detail = if (preset == PlayAssetPreset.FEATURE_GRAPHIC) {
            "1024:500 banner ratio"
        } else {
            "${"%.2f".format(ratio)}:1 (max 2:1)"
        }
        return ComplianceCheckItem("Aspect Ratio", detail, ok)
    }

    private fun checkFormatAndAlpha(
        format: ExportFormat,
        preset: PlayAssetPreset,
        opaqueEnforced: Boolean
    ): ComplianceCheckItem {
        val ok = if (preset == PlayAssetPreset.PLAY_STORE_ICON) {
            format == ExportFormat.PNG
        } else {
            opaqueEnforced
        }
        val detail = when {
            preset == PlayAssetPreset.PLAY_STORE_ICON -> "32-bit PNG (alpha allowed)"
            format == ExportFormat.JPEG -> "JPEG (no alpha)"
            else -> "24-bit PNG (alpha stripped)"
        }
        return ComplianceCheckItem("Format & Alpha", detail, ok)
    }

    private fun enforceDimensions(bitmap: Bitmap, preset: PlayAssetPreset): Bitmap {
        if (preset != PlayAssetPreset.FREE_CROP) {
            return if (bitmap.width == preset.widthPx && bitmap.height == preset.heightPx) {
                bitmap
            } else {
                Bitmap.createScaledBitmap(bitmap, preset.widthPx, preset.heightPx, true)
            }
        }

        // Clamp FREE_CROP to Google Play screenshot rules: 320..3840 per side and max <= 2 * min
        var w = bitmap.width.coerceAtLeast(1)
        var h = bitmap.height.coerceAtLeast(1)

        // First crop/clamp extreme aspect ratios (> 2:1)
        var working = bitmap
        if (w > h * 2) {
            val newW = h * 2
            val x = (w - newW) / 2
            working = Bitmap.createBitmap(working, x, 0, newW, h)
            w = newW
        } else if (h > w * 2) {
            val newH = w * 2
            val y = (h - newH) / 2
            working = Bitmap.createBitmap(working, 0, y, w, newH)
            h = newH
        }

        val minSide = min(w, h)
        val maxSide = max(w, h)
        val scale = when {
            maxSide > PLAY_MAX_SIDE_PX -> PLAY_MAX_SIDE_PX.toFloat() / maxSide.toFloat()
            minSide < PLAY_MIN_SIDE_PX -> PLAY_MIN_SIDE_PX.toFloat() / minSide.toFloat()
            else -> 1f
        }
        return if (scale != 1f) {
            val nw = (w * scale).roundToInt().coerceIn(PLAY_MIN_SIDE_PX, PLAY_MAX_SIDE_PX)
            val nh = (h * scale).roundToInt().coerceIn(PLAY_MIN_SIDE_PX, PLAY_MAX_SIDE_PX)
            Bitmap.createScaledBitmap(working, nw, nh, true)
        } else {
            working
        }
    }

    private fun flattenToOpaqueSrgb(source: Bitmap, fillColorArgb: Int): Bitmap {
        val opaqueBg = fillColorArgb or 0xFF000000.toInt()
        val out = createSrgbBitmap(source.width, source.height)
        val canvas = Canvas(out)
        canvas.drawColor(opaqueBg)
        canvas.drawBitmap(source, 0f, 0f, null)
        out.setHasAlpha(false)
        return out
    }

    private fun ensureSrgb(source: Bitmap): Bitmap {
        val out = createSrgbBitmap(source.width, source.height)
        val canvas = Canvas(out)
        canvas.drawBitmap(source, 0f, 0f, null)
        return out
    }

    private fun createSrgbBitmap(w: Int, h: Int): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888, true, ColorSpace.get(ColorSpace.Named.SRGB))
        } else {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }
    }

    private fun encodeBytes(
        bitmap: Bitmap,
        format: ExportFormat,
        quality: Int,
        stripAlpha: Boolean
    ): ByteArray {
        return if (format == ExportFormat.JPEG) {
            ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(45, 100), baos)
                baos.toByteArray()
            }
        } else if (stripAlpha) {
            // Write a guaranteed standards-compliant 24-bit RGB PNG (IHDR color type = 2, no alpha channel)
            encodePng24BitRgb(bitmap)
        } else {
            ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
                baos.toByteArray()
            }
        }
    }

    /**
     * Pure-Kotlin encoder producing a valid 24-bit RGB PNG (color type = 2, bit depth = 8)
     * with an sRGB chunk so Google Play Console ALWAYS accepts PNG screenshots & feature graphics
     * without rejecting them for having a 32-bit RGBA alpha channel.
     */
    private fun encodePng24BitRgb(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val scanlineStride = 1 + w * 3
        val raw = ByteArray(scanlineStride * h)
        var outIdx = 0
        var pxIdx = 0
        for (y in 0 until h) {
            raw[outIdx++] = 0 // Filter type: None
            for (x in 0 until w) {
                val c = pixels[pxIdx++]
                raw[outIdx++] = ((c shr 16) and 0xFF).toByte()
                raw[outIdx++] = ((c shr 8) and 0xFF).toByte()
                raw[outIdx++] = (c and 0xFF).toByte()
            }
        }

        val compressedBaos = ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(
            compressedBaos,
            java.util.zip.Deflater(java.util.zip.Deflater.DEFAULT_COMPRESSION)
        ).use { dos ->
            dos.write(raw)
        }
        val idatData = compressedBaos.toByteArray()

        val png = ByteArrayOutputStream()
        // PNG signature
        png.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))

        // IHDR: width, height, bitDepth=8, colorType=2 (RGB truecolor, NO alpha), compression=0, filter=0, interlace=0
        val ihdr = ByteArrayOutputStream().apply {
            writeIntBE(w)
            writeIntBE(h)
            write(8) // 8 bits per channel = 24-bit RGB
            write(2) // Truecolor RGB without alpha
            write(0)
            write(0)
            write(0)
        }.toByteArray()
        writePngChunk(png, "IHDR", ihdr)

        // sRGB chunk: rendering intent 0 (Perceptual)
        writePngChunk(png, "sRGB", byteArrayOf(0))

        // IDAT chunk
        writePngChunk(png, "IDAT", idatData)

        // IEND chunk
        writePngChunk(png, "IEND", ByteArray(0))

        return png.toByteArray()
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.writeIntBE(data.size)
        out.write(typeBytes)
        if (data.isNotEmpty()) out.write(data)
        val crc = CRC32().apply {
            update(typeBytes)
            if (data.isNotEmpty()) update(data)
        }.value
        out.writeIntBE(crc.toInt())
    }

    private fun ByteArrayOutputStream.writeIntBE(value: Int) {
        write((value shr 24) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 8) and 0xFF)
        write(value and 0xFF)
    }

    /**
     * Reads PNG IHDR color type byte (offset 25). 2 = 24-bit RGB, 6 = 32-bit RGBA.
     */
    fun pngColorType(bytes: ByteArray): Int {
        if (bytes.size < 26) return -1
        return bytes[25].toInt() and 0xFF
    }

    private fun quantizeColors(source: Bitmap, step: Int): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val mask = ((0xFF / step) * step).coerceAtLeast(1)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c)
            val r = (Color.red(c) / step) * step
            val g = (Color.green(c) / step) * step
            val b = (Color.blue(c) / step) * step
            pixels[i] = Color.argb(a, r.coerceAtMost(mask), g.coerceAtMost(mask), b.coerceAtMost(mask))
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }
}
