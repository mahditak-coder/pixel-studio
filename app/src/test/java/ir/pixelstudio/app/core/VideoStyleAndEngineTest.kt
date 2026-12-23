package ir.pixelstudio.app.core

import ir.pixelstudio.app.render.MotionGraphicsRenderer
import ir.pixelstudio.app.render.PixelArtRenderer
import ir.pixelstudio.app.render.SceneRenderers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoStyleAndEngineTest {

    @Test
    fun videoStyle_fromIdMapsKnownIdsAndFallsBackToDefault() {
        assertEquals(VideoStyle.PIXEL_ART, VideoStyle.fromId("pixel_art"))
        assertEquals(VideoStyle.MOTION_GRAPHICS, VideoStyle.fromId("motion_graphics"))
        assertEquals(VideoStyle.DEFAULT, VideoStyle.fromId("unknown"))
        assertEquals(VideoStyle.DEFAULT, VideoStyle.fromId(null))
        assertEquals(VideoStyle.DEFAULT, VideoStyle.fromId(""))
        assertEquals("pixel_art", VideoStyle.PIXEL_ART.id)
        assertEquals("motion_graphics", VideoStyle.MOTION_GRAPHICS.id)
        assertEquals(VideoStyle.entries.size, VideoStyle.entries.map { it.id }.toSet().size)
        assertEquals(VideoStyle.entries.size, VideoStyle.entries.map { it.label }.toSet().size)
        assertEquals(VideoStyle.PIXEL_ART, VideoStyle.DEFAULT)
        for (style in VideoStyle.entries) {
            assertEquals(style, VideoStyle.fromId(style.id))
            assertTrue(style.label.isNotBlank())
        }
    }

    @Test
    fun motionEngine_templateIsWrappedAndExposesGlobal() {
        val t = MotionGraphicsEngine.source()
        assertTrue(t.startsWith(MotionGraphicsEngine.TEMPLATE_START))
        assertTrue(t.trimEnd().endsWith(MotionGraphicsEngine.TEMPLATE_END))
        assertTrue(t.contains("window.PS = PS;"))
        assertTrue(t.contains("var PALETTES = {"))
        assertTrue(t.contains("PS.init = function"))
        assertTrue(t.contains("PS.transition = function"))
        // No Kotlin string interpolation left in the JS.
        assertFalse(t.contains("\${"))
        assertEquals(MotionGraphicsEngine.TEMPLATE, t)
    }

    @Test
    fun pixelEngine_templateExposesGlobalAndMarkers() {
        val t = PixelEngine.source()
        assertTrue(t.startsWith(PixelEngine.TEMPLATE_START))
        assertTrue(t.trimEnd().endsWith(PixelEngine.TEMPLATE_END))
        assertTrue(t.contains("window.PX = PX;"))
        assertFalse(t.contains("\${"))
    }

    @Test
    fun motionEngine_apiSummaryListsMainHelpers() {
        val s = MotionGraphicsEngine.API_SUMMARY
        for (name in listOf(
            "PS.init", "PS.PALETTES", "PS.bg", "PS.rect", "PS.circle", "PS.text", "PS.paragraph",
            "PS.barChart", "PS.lineChart", "PS.donut", "PS.camera", "PS.particles", "PS.transition",
        )) {
            assertTrue("missing $name", s.contains(name))
        }
        assertTrue(s.contains("Vazirmatn"))
    }

    @Test
    fun sceneRenderers_selectEngineAndScalingPerStyle() {
        val pixel = SceneRenderers.forStyle(VideoStyle.PIXEL_ART)
        assertTrue(pixel is PixelArtRenderer)
        assertEquals(VideoStyle.PIXEL_ART, pixel.style)
        assertEquals(PixelEngine.GLOBAL, pixel.engineGlobal)
        assertEquals("window.PX", pixel.engineGlobal)
        assertTrue(pixel.requiresPixelScaling)
        assertEquals(PixelEngine.API_SUMMARY, pixel.promptApiSummary())

        val motion = SceneRenderers.forStyle(VideoStyle.MOTION_GRAPHICS)
        assertTrue(motion is MotionGraphicsRenderer)
        assertEquals(VideoStyle.MOTION_GRAPHICS, motion.style)
        assertEquals(MotionGraphicsEngine.GLOBAL, motion.engineGlobal)
        assertEquals("window.PS", motion.engineGlobal)
        assertFalse(motion.requiresPixelScaling)
        assertEquals(MotionGraphicsEngine.API_SUMMARY, motion.promptApiSummary())

        assertFalse(pixel.engineGlobal == motion.engineGlobal)
        assertFalse(pixel.requiresPixelScaling == motion.requiresPixelScaling)
    }

    @Test
    fun sceneRenderers_prepareHtmlUsesCorrectEngineAndBaseCss() {
        val html = ContractValidatorTest.VALID_HTML
        val pixelHtml = SceneRenderers.forStyle(VideoStyle.PIXEL_ART).prepareHtml(html)
        assertTrue(pixelHtml.contains("window.PX = PX"))
        assertFalse(pixelHtml.contains("window.PS = PS"))
        assertTrue(pixelHtml.contains("image-rendering:pixelated"))

        val motionHtml = SceneRenderers.forStyle(VideoStyle.MOTION_GRAPHICS).prepareHtml(html)
        assertTrue(motionHtml.contains("window.PS = PS"))
        assertFalse(motionHtml.contains("window.PX = PX"))
        assertTrue(motionHtml.contains("text-rendering:geometricPrecision"))

        assertFalse(
            SceneRenderers.forStyle(VideoStyle.PIXEL_ART).baseCss() ==
                SceneRenderers.forStyle(VideoStyle.MOTION_GRAPHICS).baseCss(),
        )
    }

    @Test
    fun sceneRenderers_prepareHtmlDoesNotDuplicateEngineOwnedByPage() {
        val motionOwn = "<html><head><script>window.PS = {};</script></head><body><canvas id=\"stage\"></canvas><script>window.__duration = 10; window.__seek = function(t) {};</script></body></html>"
        val prepared = SceneRenderers.forStyle(VideoStyle.MOTION_GRAPHICS).prepareHtml(motionOwn)
        assertFalse(prepared.contains("window.PS = PS"))
        assertTrue(prepared.contains(PagePreparer.HARNESS_ID))
        assertNotNull(prepared)
    }
}
