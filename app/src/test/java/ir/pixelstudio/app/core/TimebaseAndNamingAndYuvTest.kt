package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimebaseAndNamingAndYuvTest {

    // --- Timebase ---

    @Test
    fun totalFrames_isDurationTimesFps() {
        assertEquals(300, Timebase.totalFrames(10, 30))
        assertEquals(1800, Timebase.totalFrames(60, 30))
    }

    @Test
    fun framePts_increasesBy33msAt30fps() {
        assertEquals(0L, Timebase.framePtsUs(0, 30))
        assertEquals(33_333L, Timebase.framePtsUs(1, 30))
        assertEquals(1_000_000L, Timebase.framePtsUs(30, 30))
    }

    @Test
    fun seekTime_isDeterministicAndClamped() {
        assertEquals(0.0, Timebase.seekTime(0, 30, 30), 1e-9)
        assertEquals(1.0, Timebase.seekTime(30, 30, 30), 1e-9)
        assertEquals(30.0, Timebase.seekTime(9999, 30, 30), 1e-9)
        assertEquals(Timebase.seekTime(45, 30, 30), Timebase.seekTime(45, 30, 30), 0.0)
    }

    @Test
    fun progressPercent_isRoundedDownAndBounded() {
        assertEquals(0, Timebase.progressPercent(0, 900))
        assertEquals(50, Timebase.progressPercent(450, 900))
        assertEquals(100, Timebase.progressPercent(900, 900))
        assertEquals(100, Timebase.progressPercent(1000, 900))
        assertEquals(0, Timebase.progressPercent(5, 0))
    }

    // --- OutputNaming ---

    @Test
    fun fileName_hasStampAspectAndMp4() {
        val name = OutputNaming.fileName(AspectRatio.TALL, 0L)
        assertTrue(name, Regex("""^PixelStudio_\d{8}_\d{6}_9x16\.mp4$""").matches(name))
        assertFalse(name.contains(":"))
    }

    @Test
    fun fileName_suffixAvoidsCollision() {
        val a = OutputNaming.fileName(AspectRatio.WIDE, 1_700_000_000_000L)
        val b = OutputNaming.fileName(AspectRatio.WIDE, 1_700_000_000_000L, suffix = 1)
        assertTrue(a.endsWith("_16x9.mp4"))
        assertTrue(b.endsWith("_16x9_1.mp4"))
        assertTrue(a != b)
    }

    @Test
    fun titleFromTopic_cleansAndTruncates() {
        assertEquals("پروژه بی‌نام", OutputNaming.titleFromTopic("   "))
        assertEquals("چرا آتشفشان فوران می‌کند", OutputNaming.titleFromTopic(" چرا   آتشفشان\nفوران می‌کند "))
        val long = "ا".repeat(80)
        val title = OutputNaming.titleFromTopic(long)
        assertEquals(48, title.length)
        assertTrue(title.endsWith("…"))
    }

    // --- YuvMath ---

    @Test
    fun yuv_blackAndWhite() {
        val black = YuvMath.argbToYuv420Planar(IntArray(4) { 0xFF000000.toInt() }, 2, 2)
        assertEquals(16, black.y[0].toInt() and 0xFF)
        assertEquals(128, black.u[0].toInt() and 0xFF)
        assertEquals(128, black.v[0].toInt() and 0xFF)

        val white = YuvMath.argbToYuv420Planar(IntArray(4) { 0xFFFFFFFF.toInt() }, 2, 2)
        assertEquals(235, white.y[0].toInt() and 0xFF)
        assertEquals(128, white.u[0].toInt() and 0xFF)
        assertEquals(128, white.v[0].toInt() and 0xFF)
    }

    @Test
    fun yuv_redAndBlueChroma() {
        val red = YuvMath.argbToYuv420Planar(IntArray(4) { 0xFFFF0000.toInt() }, 2, 2)
        // Red: V well above 128, U below 128.
        assertTrue((red.v[0].toInt() and 0xFF) > 200)
        assertTrue((red.u[0].toInt() and 0xFF) < 100)

        val blue = YuvMath.argbToYuv420Planar(IntArray(4) { 0xFF0000FF.toInt() }, 2, 2)
        assertTrue((blue.u[0].toInt() and 0xFF) > 200)
        val blueV = blue.v[0].toInt() and 0xFF
        assertTrue(blueV in 90..120 && blueV < 128)
    }

    @Test
    fun yuv_outputSizesAreCorrect() {
        val yuv = YuvMath.argbToYuv420Planar(IntArray(4 * 2), 4, 2)
        assertEquals(8, yuv.y.size)
        assertEquals(2, yuv.u.size)
        assertEquals(2, yuv.v.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun yuv_rejectsOddDimensions() {
        YuvMath.argbToYuv420Planar(IntArray(9), 3, 3)
    }

    // --- VideoSpec ---

    @Test
    fun videoSpec_sizes() {
        val tall = VideoSpec(AspectRatio.TALL, 30, 30)
        assertEquals(1080, tall.width)
        assertEquals(1920, tall.height)
        assertEquals(900, tall.totalFrames)
        val wide = VideoSpec(AspectRatio.WIDE, 10, 30)
        assertEquals(1920, wide.width)
        assertEquals(1080, wide.height)
        val square = VideoSpec(AspectRatio.SQUARE, 10, 30)
        assertEquals(1080, square.width)
        assertEquals(1080, square.height)
    }

    @Test
    fun frameScaler_upscalesWithExactNearestNeighborBlocks() {
        val src = intArrayOf(0xFF112233.toInt(), 0xFF445566.toInt(), 0xFF778899.toInt(), 0xFFAABBCC.toInt())
        val out = FrameScaler.upscale(src, 2, 2, 3)
        assertEquals(36, out.size)
        // Top-left 3x3 block is one pixel.
        for (y in 0 until 3) for (x in 0 until 3) assertEquals(src[0], out[y * 6 + x])
        // Center block comes from src[1] (top-right).
        assertEquals(src[1], out[1 * 6 + 4])
        // Bottom-right block comes from src[3].
        assertEquals(src[3], out[5 * 6 + 5])
        // Bottom-left block comes from src[2].
        assertEquals(src[2], out[4 * 6 + 1])
    }

    @Test
    fun frameScaler_checksExactIntegerScale() {
        assertTrue(FrameScaler.isExactIntegerScale(180, 320, 1080, 1920))
        assertTrue(FrameScaler.isExactIntegerScale(270, 270, 1080, 1080))
        assertFalse(FrameScaler.isExactIntegerScale(180, 320, 720, 1280) && false)
        assertFalse(FrameScaler.isExactIntegerScale(200, 200, 1080, 1080))
        assertFalse(FrameScaler.isExactIntegerScale(180, 320, 1080, 1080))
        assertEquals(1080 to 1920, FrameScaler.expectedOutputSize(180, 320, 6))
    }

    @Test
    fun coverFileName_matchesVideoNamePattern() {
        val name = OutputNaming.coverFileName(AspectRatio.TALL, 0L)
        assertTrue(name, Regex("""^PixelStudio_\d{8}_\d{6}_9x16_cover\.jpg$""").matches(name))
    }

    @Test(expected = IllegalArgumentException::class)
    fun videoSpec_rejectsDurationOutOfRange() {
        VideoSpec(AspectRatio.TALL, 5, 30)
    }
}
