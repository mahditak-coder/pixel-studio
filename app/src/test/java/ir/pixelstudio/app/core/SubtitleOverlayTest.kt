package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleOverlayTest {

    private fun cue(
        start: Int,
        end: Int,
        text: String,
        words: List<WordTimingDto> = emptyList(),
        highlight: String = "",
    ) = CueTiming(start, end, text, highlight = highlight, words = words)

    private val sampleWords = listOf(
        WordTimingDto("سلام", 0, 400),
        WordTimingDto("دنیا", 400, 800),
    )

    @Test
    fun buildJs_containsCuesWordsAndOptions() {
        val js = SubtitleOverlay.buildJs(
            listOf(
                cue(500, 2000, "سلام دنیا", listOf(WordTimingDto("سلام", 500, 900), WordTimingDto("دنیا", 900, 1300))),
                cue(2500, 4000, "جمله دوم"),
            ),
            SubtitleSettings(style = SubtitleStyle.BAR),
            AspectRatio.TALL,
        )
        assertTrue(js.contains("\"start\":0.500"))
        assertTrue(js.contains("\"end\":2.000"))
        assertTrue(js.contains("\"s\":0.500,\"e\":0.900,\"w\":\"سلام\""))
        assertTrue(js.contains("\"s\":0.900,\"e\":1.300,\"w\":\"دنیا\""))
        assertTrue(js.contains("\"style\":\"bar\""))
        assertTrue(js.contains("\"size\":\"md\""))
        assertTrue(js.contains("\"position\":\"bottom\""))
        assertTrue(js.contains("\"opacity\":0.550"))
        assertTrue(js.contains("\"highlight\":true"))
        assertTrue(js.contains("\"bottom\":\"16%\""))
        assertTrue(js.contains("\"top\":\"10%\""))
        assertTrue(js.contains("\"side\":\"6%\""))
        assertTrue(js.contains("\"fade\":0.180"))
        assertTrue(js.contains("ps-sub-overlay"))
        assertTrue(js.contains("window.__seek"))
        assertTrue(js.contains("window.__pixelStudioSubtitles"))
        assertFalse(js.contains("__CUES__"))
        assertFalse(js.contains("__OPTS__"))
        assertFalse(js.contains("__FONT_CSS__"))
    }

    @Test
    fun buildJs_highlightFlagAndStyleOptionsAreSerialized() {
        val js = SubtitleOverlay.buildJs(
            listOf(cue(0, 1000, "متن")),
            SubtitleSettings(
                style = SubtitleStyle.ACCENT,
                size = SubtitleSize.LARGE,
                position = SubtitlePosition.TOP,
                bgOpacity = 0.8f,
                highlight = false,
            ),
            AspectRatio.SQUARE,
        )
        assertTrue(js.contains("\"style\":\"accent\""))
        assertTrue(js.contains("\"size\":\"lg\""))
        assertTrue(js.contains("\"position\":\"top\""))
        assertTrue(js.contains("\"opacity\":0.800"))
        assertTrue(js.contains("\"highlight\":false"))
        assertTrue(js.contains("\"bottom\":\"10%\""))
        assertTrue(js.contains("\"top\":\"8%\""))
        assertTrue(js.contains("\"highlightColor\":\"#ffffff\""))
    }

    @Test
    fun buildJs_highlightTextIsSerialized() {
        val js = SubtitleOverlay.buildJs(
            listOf(cue(0, 1000, "سلام دنیا", sampleWords, highlight = "دنیا")),
        )
        assertTrue(js.contains("\"hl\":\"دنیا\""))
    }

    @Test
    fun wordTimings_areAbsoluteVideoTimesNotRelativeToCue() {
        val js = SubtitleOverlay.buildJs(
            listOf(
                cue(
                    2000, 4000, "سلام دنیا",
                    listOf(WordTimingDto("سلام", 2000, 2500), WordTimingDto("دنیا", 2500, 3200)),
                ),
            ),
        )
        assertTrue(js.contains("\"s\":2.000,\"e\":2.500,\"w\":\"سلام\""))
        assertTrue(js.contains("\"s\":2.500,\"e\":3.200,\"w\":\"دنیا\""))
    }

    @Test
    fun letterSpacing_isNeverUsedBecauseItBreaksPersianJoining() {
        for (style in SubtitleStyle.entries) {
            val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = style))
            assertFalse(js.contains("letterSpacing"))
            assertFalse(js.contains("letter-spacing"))
        }
    }

    @Test
    fun templates_areRtlAndHaveNoLineClampClipping() {
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")))
        assertTrue(js.contains("direction:rtl"))
        assertTrue(js.contains("text-align:center"))
        assertTrue(js.contains("'dir', 'rtl'"))
        assertFalse(js.contains("webkitLineClamp"))
        assertTrue(js.contains("overflow:visible"))
        assertTrue(js.contains("white-space:normal"))
        assertTrue(js.contains("Vazirmatn"))
    }

    @Test
    fun safeAreas_differForTallReelsAndWide() {
        assertEquals("16%", SubtitleOverlay.bottomSafeArea(AspectRatio.TALL))
        assertEquals("7%", SubtitleOverlay.bottomSafeArea(AspectRatio.WIDE))
        assertEquals("10%", SubtitleOverlay.bottomSafeArea(AspectRatio.SQUARE))
        assertEquals("10%", SubtitleOverlay.topSafeArea(AspectRatio.TALL))
        assertEquals("8%", SubtitleOverlay.topSafeArea(AspectRatio.WIDE))
        assertEquals("8%", SubtitleOverlay.topSafeArea(AspectRatio.SQUARE))
        assertEquals("6%", SubtitleOverlay.sideSafeArea(AspectRatio.TALL))
        assertEquals("6%", SubtitleOverlay.sideSafeArea(AspectRatio.WIDE))

        val tallJs = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = SubtitleStyle.BAR), AspectRatio.TALL)
        assertTrue(tallJs.contains("\"bottom\":\"16%\""))
        assertTrue(tallJs.contains("\"side\":\"6%\""))
        val wideJs = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = SubtitleStyle.BAR), AspectRatio.WIDE)
        assertTrue(wideJs.contains("\"bottom\":\"7%\""))
        assertTrue(wideJs.contains("\"top\":\"8%\""))
    }

    @Test
    fun styles_produceDistinctCssAndHighlightColors() {
        val styles = SubtitleStyle.entries.map { it.id }
        assertEquals(styles.size, styles.distinct().size)
        assertEquals(
            listOf("#ffe066", "#ffd24a", "#7ef9ff", "#ffffff"),
            listOf(
                SubtitleOverlay.highlightColor(SubtitleStyle.BAR),
                SubtitleOverlay.highlightColor(SubtitleStyle.BOLD),
                SubtitleOverlay.highlightColor(SubtitleStyle.MINIMAL),
                SubtitleOverlay.highlightColor(SubtitleStyle.ACCENT),
            ),
        )
        val bar = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = SubtitleStyle.BAR))
        assertTrue(bar.contains("ps-style-bar .ps-box{background:rgba(0,0,0,'"))
        assertTrue(bar.contains("\"highlightColor\":\"#ffe066\""))
        val bold = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = SubtitleStyle.BOLD))
        assertTrue(bold.contains("text-shadow"))
        assertTrue(bold.contains("\"highlightColor\":\"#ffd24a\""))
        val minimal = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = SubtitleStyle.MINIMAL))
        assertTrue(minimal.contains("ps-style-minimal .ps-box{background:rgba(8,10,20,'"))
        assertTrue(minimal.contains("\"highlightColor\":\"#7ef9ff\""))
        val accent = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = SubtitleStyle.ACCENT))
        assertTrue(accent.contains("ps-style-accent .ps-box{background:rgba(124,58,237,'"))
        assertTrue(accent.contains("\"highlightColor\":\"#ffffff\""))
    }

    @Test
    fun styles_haveNoOldFontOrPixelReferences() {
        for (style in SubtitleStyle.entries) {
            val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = style), AspectRatio.TALL, SubtitleOverlay.DEFAULT_FONT_CSS)
            assertFalse(js.contains("PSNoqte"))
            assertFalse(js.contains("ps-pixel"))
        }
        assertTrue(SubtitleOverlay.DEFAULT_FONT_CSS.contains("Vazirmatn"))
        assertFalse(SubtitleOverlay.DEFAULT_FONT_CSS.contains("PSNoqte"))
    }

    @Test
    fun styleAndEnums_fromIdMapLegacyPixelToBarAndDefaultSafely() {
        assertEquals(SubtitleStyle.BAR, SubtitleStyle.fromId("pixel"))
        assertEquals(SubtitleStyle.BAR, SubtitleStyle.fromId("bar"))
        assertEquals(SubtitleStyle.BOLD, SubtitleStyle.fromId("bold"))
        assertEquals(SubtitleStyle.MINIMAL, SubtitleStyle.fromId("minimal"))
        assertEquals(SubtitleStyle.ACCENT, SubtitleStyle.fromId("accent"))
        assertEquals(SubtitleStyle.BAR, SubtitleStyle.fromId(null))
        assertEquals(SubtitleStyle.BAR, SubtitleStyle.fromId("unknown"))

        assertEquals(SubtitleSize.SMALL, SubtitleSize.fromId("sm"))
        assertEquals(SubtitleSize.MEDIUM, SubtitleSize.fromId("md"))
        assertEquals(SubtitleSize.LARGE, SubtitleSize.fromId("lg"))
        assertEquals(SubtitleSize.MEDIUM, SubtitleSize.fromId(null))
        assertEquals(SubtitleSize.MEDIUM, SubtitleSize.fromId("xl"))

        assertEquals(SubtitlePosition.TOP, SubtitlePosition.fromId("top"))
        assertEquals(SubtitlePosition.CENTER, SubtitlePosition.fromId("center"))
        assertEquals(SubtitlePosition.BOTTOM, SubtitlePosition.fromId("bottom"))
        assertEquals(SubtitlePosition.BOTTOM, SubtitlePosition.fromId(null))
        assertEquals(SubtitlePosition.BOTTOM, SubtitlePosition.fromId("elsewhere"))
    }

    @Test
    fun settings_normalizedClampsOpacity() {
        assertEquals(0f, SubtitleSettings(bgOpacity = -1f).normalized().bgOpacity, 0.0001f)
        assertEquals(1f, SubtitleSettings(bgOpacity = 5f).normalized().bgOpacity, 0.0001f)
        assertEquals(0.55f, SubtitleSettings(bgOpacity = Float.NaN).normalized().bgOpacity, 0.0001f)
        assertEquals(0.7f, SubtitleSettings(bgOpacity = 0.7f).normalized().bgOpacity, 0.0001f)
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(bgOpacity = 2f))
        assertTrue(js.contains("\"opacity\":1.000"))
    }

    @Test
    fun fontCss_isEmbeddedAsJsString() {
        val css = "@font-face{font-family:'Vazirmatn';src:url(data:font/ttf;base64,AAA=)}"
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")), SubtitleSettings(style = SubtitleStyle.BAR), AspectRatio.TALL, css)
        assertTrue(js.contains("FONT_CSS = \"@font-face"))
        assertTrue(js.contains("data:font/ttf;base64,AAA="))
    }

    @Test
    fun buildJs_filtersEmptyAndZeroLengthCues() {
        val js = SubtitleOverlay.buildJs(
            listOf(cue(0, 0, "بی‌مدت"), cue(1000, 2000, "   "), cue(2000, 3000, "معتبر")),
        )
        assertFalse(js.contains("بی‌مدت"))
        assertTrue(js.contains("معتبر"))
        assertTrue(js.contains("var CUES = [{\"start\":2.000"))
        assertFalse(js.contains("\"start\":1.000,\"end\":2.000"))
    }

    @Test
    fun buildJs_filtersBlankAndZeroLengthWordsButKeepsCue() {
        val js = SubtitleOverlay.buildJs(
            listOf(
                cue(
                    1000, 2000, "سلام",
                    listOf(WordTimingDto("سلام", 1000, 1000), WordTimingDto("  ", 1000, 1500), WordTimingDto("دنیا", 1500, 2000)),
                ),
            ),
        )
        assertTrue(js.contains("\"start\":1.000,\"end\":2.000"))
        assertTrue(js.contains("\"s\":1.500,\"e\":2.000,\"w\":\"دنیا\""))
        assertFalse(js.contains("\"w\":\"  \""))
        assertFalse(js.contains("\"s\":1.000,\"e\":1.000"))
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
    fun buildJs_trimsCueText() {
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "   متن تمیز   ")))
        assertTrue(js.contains("\"text\":\"متن تمیز\""))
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
        assertEquals("ps-sub-overlay", SubtitleOverlay.OVERLAY_ID)
        assertEquals(0.18, SubtitleOverlay.FADE_SECONDS, 0.0001)
        assertEquals("// <overlay-js>", SubtitleOverlay.TEMPLATE_START)
        assertEquals("// </overlay-js>", SubtitleOverlay.TEMPLATE_END)
    }
}
