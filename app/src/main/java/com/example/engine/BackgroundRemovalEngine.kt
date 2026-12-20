package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class CutoutResult(
    val bitmap: Bitmap,
    val methodUsed: String
)

object BackgroundRemovalEngine {

    /**
     * Attempts on-device ML Kit Subject Segmentation first. If the ML Kit module is unavailable
     * (for example on an offline emulator without Play Services), falls back seamlessly to
     * corner-seeded edge cutout.
     */
    suspend fun removeBackgroundAi(source: Bitmap): CutoutResult {
        val mlKitMask = runCatching { requestMlKitMask(source) }.getOrNull()
        if (mlKitMask != null) {
            val out = withContext(Dispatchers.Default) {
                applyConfidenceMask(source, mlKitMask)
            }
            return CutoutResult(out, "AI Subject Cutout")
        }
        val fallback = withContext(Dispatchers.Default) {
            removeBackgroundAutoEdge(source)
        }
        return CutoutResult(fallback, "Smart Edge Cutout")
    }

    private suspend fun requestMlKitMask(bitmap: Bitmap): FloatBuffer? {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        val client = SubjectSegmentation.getClient(options)
        val image = InputImage.fromBitmap(bitmap, 0)

        return suspendCancellableCoroutine { cont ->
            client.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) {
                        cont.resume(result.foregroundConfidenceMask)
                    }
                    client.close()
                }
                .addOnFailureListener {
                    if (cont.isActive) {
                        cont.resume(null)
                    }
                    client.close()
                }
        }
    }

    private fun applyConfidenceMask(source: Bitmap, mask: FloatBuffer): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        mask.rewind()

        val count = min(pixels.size, mask.remaining())
        for (i in 0 until count) {
            val conf = mask.get().coerceIn(0f, 1f)
            // Soft ramp between 0.25 and 0.72 for clean anti-aliased edges
            val alphaFactor = when {
                conf <= 0.22f -> 0f
                conf >= 0.72f -> 1f
                else -> ((conf - 0.22f) / 0.50f)
            }
            val c = pixels[i]
            val origA = Color.alpha(c)
            val newA = (origA * alphaFactor).toInt().coerceIn(0, 255)
            pixels[i] = (c and 0x00FFFFFF) or (newA shl 24)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Border-connected flood cutout starting from image edges using sampled border color.
     * Works 100% offline on logos, product renders, and clean backgrounds.
     */
    fun removeBackgroundAutoEdge(source: Bitmap, tolerance: Float = 0.20f): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val seeds = intArrayOf(
            0, w - 1, (h - 1) * w, w * h - 1,
            w / 2, (h - 1) * w + w / 2, (h / 2) * w, (h / 2) * w + w - 1
        )
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        val maxDistSq = (tolerance * 442f) * (tolerance * 442f)

        // Seed from all 4 corners + edge midpoints
        for (seedIdx in seeds) {
            if (seedIdx in pixels.indices && !visited[seedIdx]) {
                val seedColor = pixels[seedIdx]
                if (Color.alpha(seedColor) < 16) continue
                val sr = Color.red(seedColor)
                val sg = Color.green(seedColor)
                val sb = Color.blue(seedColor)

                visited[seedIdx] = true
                queue[tail++] = seedIdx

                while (head < tail) {
                    val idx = queue[head++]
                    pixels[idx] = pixels[idx] and 0x00FFFFFF

                    val x = idx % w
                    val y = idx / w
                    val neighbors = intArrayOf(
                        if (x > 0) idx - 1 else -1,
                        if (x < w - 1) idx + 1 else -1,
                        if (y > 0) idx - w else -1,
                        if (y < h - 1) idx + w else -1
                    )
                    for (n in neighbors) {
                        if (n >= 0 && !visited[n]) {
                            val nc = pixels[n]
                            val dr = Color.red(nc) - sr
                            val dg = Color.green(nc) - sg
                            val db = Color.blue(nc) - sb
                            val distSq = (dr * dr + dg * dg + db * db).toFloat()
                            if (distSq <= maxDistSq) {
                                visited[n] = true
                                queue[tail++] = n
                            }
                        }
                    }
                }
            }
        }

        // Feather 1-pixel edge halo adjacent to erased pixels
        val outPixels = pixels.copyOf()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                val a = Color.alpha(pixels[idx])
                if (a > 0) {
                    val erasedNeighbors =
                        (if (Color.alpha(pixels[idx - 1]) == 0) 1 else 0) +
                        (if (Color.alpha(pixels[idx + 1]) == 0) 1 else 0) +
                        (if (Color.alpha(pixels[idx - w]) == 0) 1 else 0) +
                        (if (Color.alpha(pixels[idx + w]) == 0) 1 else 0)
                    if (erasedNeighbors >= 2) {
                        val softened = (a * 0.45f).toInt()
                        outPixels[idx] = (pixels[idx] and 0x00FFFFFF) or (softened shl 24)
                    }
                }
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Removes a uniform or corner-sampled background color across the entire image with smooth feathering.
     */
    fun removeBackgroundColorKey(
        source: Bitmap,
        targetColor: Int? = null,
        tolerance: Float = 0.18f,
        feather: Float = 0.07f
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val keyColor = targetColor ?: sampleCornerColor(pixels, w, h)
        val kr = Color.red(keyColor)
        val kg = Color.green(keyColor)
        val kb = Color.blue(keyColor)

        val low = (tolerance - feather).coerceAtLeast(0.01f) * 442f
        val high = ((tolerance + feather) * 442f).coerceAtLeast(low + 2f)

        for (i in pixels.indices) {
            val c = pixels[i]
            val origA = Color.alpha(c)
            if (origA == 0) continue

            val dr = Color.red(c) - kr
            val dg = Color.green(c) - kg
            val db = Color.blue(c) - kb
            val dist = sqrt((dr * dr + dg * dg + db * db).toFloat())

            val factor = when {
                dist <= low -> 0f
                dist >= high -> 1f
                else -> (dist - low) / (high - low)
            }
            val newA = (origA * factor).toInt().coerceIn(0, 255)
            pixels[i] = (c and 0x00FFFFFF) or (newA shl 24)
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Magic Wand flood-fill erase starting at normalized coordinates [0..1].
     */
    fun magicWandErase(
        source: Bitmap,
        normX: Float,
        normY: Float,
        tolerance: Float = 0.18f
    ): Bitmap {
        val w = source.width
        val h = source.height
        val startX = (normX * w).toInt().coerceIn(0, w - 1)
        val startY = (normY * h).toInt().coerceIn(0, h - 1)

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val startIdx = startY * w + startX
        val seedColor = pixels[startIdx]
        if (Color.alpha(seedColor) < 10) return source.copy(Bitmap.Config.ARGB_8888, true)

        val sr = Color.red(seedColor)
        val sg = Color.green(seedColor)
        val sb = Color.blue(seedColor)
        val maxDistSq = (tolerance * 442f) * (tolerance * 442f)

        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0

        visited[startIdx] = true
        queue[tail++] = startIdx

        while (head < tail) {
            val idx = queue[head++]
            pixels[idx] = pixels[idx] and 0x00FFFFFF

            val x = idx % w
            val y = idx / w
            if (x > 0) {
                val n = idx - 1
                if (!visited[n] && Color.alpha(pixels[n]) > 0 && colorDistSq(pixels[n], sr, sg, sb) <= maxDistSq) {
                    visited[n] = true; queue[tail++] = n
                }
            }
            if (x < w - 1) {
                val n = idx + 1
                if (!visited[n] && Color.alpha(pixels[n]) > 0 && colorDistSq(pixels[n], sr, sg, sb) <= maxDistSq) {
                    visited[n] = true; queue[tail++] = n
                }
            }
            if (y > 0) {
                val n = idx - w
                if (!visited[n] && Color.alpha(pixels[n]) > 0 && colorDistSq(pixels[n], sr, sg, sb) <= maxDistSq) {
                    visited[n] = true; queue[tail++] = n
                }
            }
            if (y < h - 1) {
                val n = idx + w
                if (!visited[n] && Color.alpha(pixels[n]) > 0 && colorDistSq(pixels[n], sr, sg, sb) <= maxDistSq) {
                    visited[n] = true; queue[tail++] = n
                }
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Soft circular brush erase or restore between two normalized coordinates.
     */
    fun applyBrushStroke(
        working: Bitmap,
        original: Bitmap,
        fromNormX: Float,
        fromNormY: Float,
        toNormX: Float,
        toNormY: Float,
        radiusNorm: Float,
        isRestore: Boolean
    ): Bitmap {
        val w = working.width
        val h = working.height
        val out = working.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val origScaled = if (isRestore) {
            if (original.width == w && original.height == h) original
            else Bitmap.createScaledBitmap(original, w, h, true)
        } else null
        val origPixels = if (origScaled != null) {
            IntArray(w * h).also { origScaled.getPixels(it, 0, w, 0, 0, w, h) }
        } else null

        val radiusPx = max(4f, radiusNorm * min(w, h))
        val x0 = fromNormX * w
        val y0 = fromNormY * h
        val x1 = toNormX * w
        val y1 = toNormY * h

        val dist = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
        val steps = max(1, (dist / (radiusPx * 0.3f)).toInt())

        for (s in 0..steps) {
            val t = if (steps == 0) 0f else s.toFloat() / steps
            val cx = x0 + (x1 - x0) * t
            val cy = y0 + (y1 - y0) * t

            val minX = max(0, (cx - radiusPx).toInt())
            val maxX = min(w - 1, (cx + radiusPx).toInt())
            val minY = max(0, (cy - radiusPx).toInt())
            val maxY = min(h - 1, (cy + radiusPx).toInt())

            for (py in minY..maxY) {
                val dy = py - cy
                for (px in minX..maxX) {
                    val dx = px - cx
                    val d = sqrt(dx * dx + dy * dy)
                    if (d <= radiusPx) {
                        val idx = py * w + px
                        val edge = (1f - (d / radiusPx)).coerceIn(0f, 1f)
                        val strength = (edge * 1.8f).coerceIn(0f, 1f)
                        if (isRestore && origPixels != null) {
                            val origC = origPixels[idx]
                            val curA = Color.alpha(pixels[idx])
                            val targetA = Color.alpha(origC)
                            val newA = (curA + (targetA - curA) * strength).toInt().coerceIn(0, 255)
                            pixels[idx] = (origC and 0x00FFFFFF) or (newA shl 24)
                        } else {
                            val curC = pixels[idx]
                            val curA = Color.alpha(curC)
                            val newA = (curA * (1f - strength)).toInt().coerceIn(0, 255)
                            pixels[idx] = (curC and 0x00FFFFFF) or (newA shl 24)
                        }
                    }
                }
            }
        }

        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun colorDistSq(c: Int, sr: Int, sg: Int, sb: Int): Float {
        val dr = Color.red(c) - sr
        val dg = Color.green(c) - sg
        val db = Color.blue(c) - sb
        return (dr * dr + dg * dg + db * db).toFloat()
    }

    private fun sampleCornerColor(pixels: IntArray, w: Int, h: Int): Int {
        val samples = listOf(
            pixels[0],
            pixels[w - 1],
            pixels[(h - 1) * w],
            pixels[w * h - 1]
        )
        var r = 0
        var g = 0
        var b = 0
        for (c in samples) {
            r += Color.red(c)
            g += Color.green(c)
            b += Color.blue(c)
        }
        return Color.rgb(r / samples.size, g / samples.size, b / samples.size)
    }
}
