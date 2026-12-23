package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleOverlayTest {

    private fun cue(start: Int, end: Int, text: String, words: List<WordTiming> = emptyList()) =
        CueTiming(start, end, start, end - start, text, words)

    private val sampleWords = listOf(
        WordTiming("سلام", 0, 400),
        WordTiming("دنیا", 400, 800),
    )

    @Test
    fun buildJs_containsCuesWordsAndOptions() {
        val js = SubtitleOverlay.buildJs(
            listOf(cue(500, 2000, "سلام دنیا", sampleWords), cue(2500, 4000, "جمله دوم")),
            SubtitleStyle.BAR,
            AspectRatio.TALL,
        )
        assertTrue(js.contains("\"start\":0.500"))
        assertTrue(js.contains("\"end\":2.000"))
        assertTrue(js.contains("\"s\":0.500,\"e\":0.900,\"w\":\"سلام\""))
        assertTrue(js.contains("\"s\":0.900,\"e\":1.300,\"w\":\"دنیا\""))
        assertTrue(js.contains("\"style\":\"bar\""))
        assertTrue(js.contains("\"bottom\":\"18%\""))
        assertTrue(js.contains("ps-sub-overlay"))
        assertTrue(js.contains("window.__seek"))
        assertTrue(js.contains("window.__pixelStudioSubtitles"))
        assertFalse(js.contains("__CUES__"))
        assertFalse(js.contains("__OPTS__"))
        assertFalse(js.contains("__FONT_CSS__"))
    }

    @Test
    fun wordTimings_areAbsoluteVideoTimesNotRelativeToCue() {
        val js = SubtitleOverlay.buildJs(
            listOf(cue(2000, 4000, "سلام دنیا", listOf(WordTiming("سلام", 0, 500), WordTiming("دنیا", 500, 1200)))),
        )
        assertTrue(js.contains("\"s\":2.000,\"e\":2.500,\"w\":\"سلام\""))
        assertTrue(js.contains("\"s\":2.500,\"e\":3.200,\"w\":\"دنیا\""))
    }

    @Test
    fun letterSpacing_isNeverUsedBecauseItBreaksPersianJoining() {
        for (style in SubtitleStyle.entries) {
            val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), style)
            assertFalse(js.contains("letterSpacing"))
            assertFalse(js.contains("letter-spacing"))
        }
    }

    @Test
    fun templates_areRtlAndHaveNoLineClampClipping() {
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")))
        assertTrue(js.contains("direction:rtl"))
        assertTrue(js.contains("text-align:center"))
        assertTrue(js.contains("dir', 'rtl'"))
        assertFalse(js.contains("webkitLineClamp"))
        assertTrue(js.contains("overflow:visible"))
        assertTrue(js.contains("white-space:normal"))
    }

    @Test
    fun safeAreas_differForTallReelsAndWide() {
        assertEquals("18%", SubtitleOverlay.bottomSafeArea(AspectRatio.TALL))
        assertEquals("7%", SubtitleOverlay.bottomSafeArea(AspectRatio.WIDE))
        assertEquals("10%", SubtitleOverlay.bottomSafeArea(AspectRatio.SQUARE))
        assertEquals("7%", SubtitleOverlay.sideSafeArea(AspectRatio.TALL))
        val tallJs = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleStyle.BAR, AspectRatio.TALL)
        assertTrue(tallJs.contains("\"bottom\":\"18%\""))
        assertTrue(tallJs.contains("\"side\":\"7%\""))
    }

    @Test
    fun styles_produceDistinctCssAndHighlightColors() {
        val styles = SubtitleStyle.entries.map { it.id }
        assertEquals(styles.size, styles.distinct().size)
        val pixel = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleStyle.PIXEL)
        assertTrue(pixel.contains("PSNoqte"))
        assertTrue(pixel.contains("ps-pixel"))
        val bold = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleStyle.BOLD)
        assertTrue(bold.contains("text-shadow"))
        val minimal = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleStyle.MINIMAL)
        assertTrue(minimal.contains("rgba"))
        assertTrue(SubtitleOverlay.highlightColor(SubtitleStyle.BAR) != SubtitleOverlay.highlightColor(SubtitleStyle.MINIMAL))
    }

    @Test
    fun fontCss_isEmbeddedAsJsString() {
        val css = "@font-face{font-family:'PSNoqte';src:url(data:font/woff2;base64,AAA=)}"
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleStyle.PIXEL, AspectRatio.TALL, css)
        assertTrue(js.contains("FONT_CSS = \"@font-face"))
        assertTrue(js.contains("data:font/woff2;base64,AAA="))
    }

    @Test
    fun buildJs_filtersEmptyAndZeroLengthCues() {
        val js = SubtitleOverlay.buildJs(
            listOf(cue(0, 0, "بی‌مدت"), cue(1000, 2000, "   "), cue(2000, 3000, "معتبر")),
        )
        assertFalse(js.contains("بی‌مدت"))
        assertTrue(js.contains("معتبر"))
        assertTrue(js.contains("var CUES = [{\"start\":2.000"))
    }

    @Test
    fun buildJs_escapesSpecialCharactersSafely() {
        val tricky = "سلام \"نقل قول\" \\ نقل\nخط دوم </script>"
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, tricky)))
        assertFalse(js.contains("</script>"))
        assertTrue(js.contains("\\\"نقل قول\\\""))
        assertTrue(js.contains("\\\\"))
        assertTrue(js.contains("\\n"))
        assertTrue(js.contains("\\u003c/script\\u003e"))
    }

    @Test
    fun jsString_handlesControlCharacters() {
        val s = SubtitleOverlay.jsString("a\u0001b\tc'd")
        assertTrue(s.startsWith("\""))
        assertTrue(s.endsWith("\""))
        assertTrue(s.contains("\\u0001"))
        assertTrue(s.contains("\\t"))
        assertTrue(s.contains("\\'"))
    }

    @Test
    fun template_hasMarkersUsedByNodeTest() {
        assertTrue(SubtitleOverlay.TEMPLATE.contains(SubtitleOverlay.TEMPLATE_START))
        assertTrue(SubtitleOverlay.TEMPLATE.contains(SubtitleOverlay.TEMPLATE_END))
        assertTrue(SubtitleOverlay.TEMPLATE.contains("__CUES__"))
        assertTrue(SubtitleOverlay.TEMPLATE.contains("__OPTS__"))
        assertTrue(SubtitleOverlay.TEMPLATE.contains("__FONT_CSS__"))
    }
}
