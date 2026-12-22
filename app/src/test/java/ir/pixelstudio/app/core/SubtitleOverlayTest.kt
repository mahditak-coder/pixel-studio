package ir.pixelstudio.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleOverlayTest {

    private fun cue(start: Int, end: Int, text: String) =
        CueTiming(start, end, start, end - start, text, emptyList())

    @Test
    fun buildJs_containsCuesInSecondsAndHooksSeek() {
        val js = SubtitleOverlay.buildJs(listOf(cue(500, 2000, "سلام دنیا"), cue(2500, 4000, "جمله دوم")))
        assertTrue(js.contains("{\"start\":0.500,\"end\":2.000,\"text\":\"سلام دنیا\"}"))
        assertTrue(js.contains("{\"start\":2.500,\"end\":4.000,\"text\":\"جمله دوم\"}"))
        assertTrue(js.contains("ps-sub-overlay"))
        assertTrue(js.contains("window.__seek"))
        assertTrue(js.contains("psOrigSeek"))
        assertFalse(js.contains("__CUES__"))
        assertTrue(js.contains("window.__pixelStudioSubtitles"))
    }

    @Test
    fun buildJs_isPixelStyleRtlWithTwoLineClamp() {
        val js = SubtitleOverlay.buildJs(listOf(cue(0, 1000, "متن")))
        assertTrue(js.contains("direction = 'rtl'"))
        assertTrue(js.contains("unicodeBidi = 'plaintext'"))
        assertTrue(js.contains("textAlign = 'center'"))
        assertTrue(js.contains("webkitLineClamp = '2'"))
        assertTrue(js.contains("fontFamily = '\"Courier New\", Courier, monospace'"))
        assertTrue(js.contains("fontWeight = '900'"))
        assertTrue(js.contains("background = '#000000'"))
        assertTrue(js.contains("color = '#ffffff'"))
        assertTrue(js.contains("bottom = '4%'"))
    }

    @Test
    fun buildJs_filtersEmptyAndZeroLengthCues() {
        val js = SubtitleOverlay.buildJs(
            listOf(
                cue(0, 0, "بی‌مدت"),
                cue(1000, 2000, "   "),
                cue(2000, 3000, "معتبر"),
            ),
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
        assertFalse(js.contains("__CUES__"))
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
    }
}
