package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.engine.BackgroundRemovalEngine
import com.example.engine.ImageProcessingEngine
import com.example.model.EditParams
import com.example.model.IconLabState
import com.example.model.IconMaskShape
import com.example.model.PlayAssetPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayCanvasEngineTest {

    private fun createSubjectOnWhiteBitmap(size: Int = 100): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.rgb(99, 102, 241) }
        canvas.drawRect(size * 0.25f, size * 0.25f, size * 0.75f, size * 0.75f, paint)
        return bmp
    }

    @Test
    fun `renderEditedAsset outputs exact Play Store icon and feature graphic dimensions`() {
        val src = createSubjectOnWhiteBitmap(200)

        val icon512 = ImageProcessingEngine.renderEditedAsset(
            source = src,
            params = EditParams(preset = PlayAssetPreset.PLAY_STORE_ICON),
            isPreview = false
        )
        assertEquals(512, icon512.width)
        assertEquals(512, icon512.height)

        val feature1024 = ImageProcessingEngine.renderEditedAsset(
            source = src,
            params = EditParams(preset = PlayAssetPreset.FEATURE_GRAPHIC),
            isPreview = false
        )
        assertEquals(1024, feature1024.width)
        assertEquals(500, feature1024.height)
    }

    @Test
    fun `color key background removal clears white corners and keeps center subject`() {
        val src = createSubjectOnWhiteBitmap(100)
        val cutout = BackgroundRemovalEngine.removeBackgroundColorKey(src, tolerance = 0.18f)

        assertEquals(0, Color.alpha(cutout.getPixel(2, 2)))
        assertTrue(Color.alpha(cutout.getPixel(50, 50)) > 240)
    }

    @Test
    fun `magic wand erases connected background without erasing center subject`() {
        val src = createSubjectOnWhiteBitmap(100)
        val wand = BackgroundRemovalEngine.magicWandErase(src, normX = 0.05f, normY = 0.05f)

        assertEquals(0, Color.alpha(wand.getPixel(5, 5)))
        assertTrue(Color.alpha(wand.getPixel(50, 50)) > 240)
    }

    @Test
    fun `icon lab renders adaptive foreground and circular mipmap`() {
        val src = createSubjectOnWhiteBitmap(120)
        val fg = ImageProcessingEngine.renderAdaptiveForeground(src, scalePercent = 72f, size = 432)
        assertEquals(432, fg.width)
        assertEquals(432, fg.height)

        val rendered512 = ImageProcessingEngine.renderIconLabAsset(
            source = src,
            state = IconLabState(),
            targetSize = 512,
            maskShape = IconMaskShape.NONE
        )
        val round192 = ImageProcessingEngine.maskCircleBitmap(rendered512, 192)
        assertEquals(192, round192.width)
        assertEquals(0, Color.alpha(round192.getPixel(0, 0)))
    }

    @Test
    fun `feature graphic and screenshots encode as true 24-bit RGB PNG without alpha`() {
        val src = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.argb(0, 0, 0, 0)) // fully transparent input

        val feature = com.example.engine.PlayComplianceEngine.prepareAndEncode(
            bitmap = src,
            preset = PlayAssetPreset.FEATURE_GRAPHIC,
            requestedFormat = com.example.model.ExportFormat.PNG
        )
        assertEquals(1024, feature.report.widthPx)
        assertEquals(500, feature.report.heightPx)
        assertEquals(2, com.example.engine.PlayComplianceEngine.pngColorType(feature.bytes))
        assertTrue(feature.report.isCompliant)

        val phoneShot = com.example.engine.PlayComplianceEngine.prepareAndEncode(
            bitmap = src,
            preset = PlayAssetPreset.PHONE_PORTRAIT,
            requestedFormat = com.example.model.ExportFormat.PNG
        )
        assertEquals(1080, phoneShot.report.widthPx)
        assertEquals(1920, phoneShot.report.heightPx)
        assertEquals(2, com.example.engine.PlayComplianceEngine.pngColorType(phoneShot.bytes))
        assertTrue(phoneShot.report.isCompliant)
    }

    @Test
    fun `play store 512 icon enforces PNG format and fits under 1024 KB`() {
        val src = createSubjectOnWhiteBitmap(600)
        val icon = com.example.engine.PlayComplianceEngine.prepareAndEncode(
            bitmap = src,
            preset = PlayAssetPreset.PLAY_STORE_ICON,
            requestedFormat = com.example.model.ExportFormat.JPEG // should coerce to PNG
        )
        assertEquals(com.example.model.ExportFormat.PNG, icon.format)
        assertEquals(512, icon.report.widthPx)
        assertEquals(512, icon.report.heightPx)
        assertTrue(icon.bytes.size <= 1024 * 1024)
        assertTrue(icon.report.isCompliant)
    }
}
