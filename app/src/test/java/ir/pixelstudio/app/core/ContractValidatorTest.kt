package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractValidatorTest {

    companion object {
        val VALID_HTML = """
            <!DOCTYPE html>
            <html><head><style>
            html,body{margin:0;background:#000;overflow:hidden}
            canvas#stage{image-rendering:pixelated;width:100vw;height:100vh}
            </style></head><body>
            <canvas id="stage" width="180" height="320"></canvas>
            <script>
            var c = document.getElementById('stage').getContext('2d');
            window.__duration = 30;
            window.__seek = function(t) {
              c.fillStyle = '#101820'; c.fillRect(0, 0, 180, 320);
              var x = Math.floor((t * 10) % 180);
              c.fillStyle = '#ff5a5f'; c.fillRect(x, 100, 8, 8);
            };
            </script></body></html>
        """.trimIndent()
    }

    @Test
    fun validSelfContainedHtml_passes() {
        val r = ContractValidator.validate(VALID_HTML)
        assertTrue(r.message, r.valid)
        assertTrue(r.errors.isEmpty())
    }

    @Test
    fun missingCanvasFails() {
        val html = VALID_HTML.replace("<canvas id=\"stage\" width=\"180\" height=\"320\"></canvas>", "")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message.contains("canvas"))
    }

    @Test
    fun missingSeekFails() {
        val html = VALID_HTML.replace("window.__seek = function(t)", "window.__other = function(t)")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message.contains("__seek"))
    }

    @Test
    fun missingDurationFails() {
        val html = VALID_HTML.replace("window.__duration = 30;", "")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message.contains("__duration"))
    }

    @Test
    fun emptyFails() {
        val r = ContractValidator.validate("   ")
        assertFalse(r.valid)
        assertEquals("خروجی خالی است.", r.message)
    }

    @Test
    fun notACompleteHtmlFails() {
        val r = ContractValidator.validate("console.log('hi')")
        assertFalse(r.valid)
    }

    @Test
    fun externalUrlFails() {
        val html = VALID_HTML.replace("</head>", "<script src=\"https://cdn.example.com/x.js\"></script></head>")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message.contains("شبکه"))
    }

    @Test
    fun mathRandomFails() {
        val html = VALID_HTML.replace("Math.floor((t * 10) % 180)", "Math.floor(Math.random() * 180)")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message.contains("Math.random"))
    }

    @Test
    fun dateNowAndPerformanceNowFail() {
        val withDate = VALID_HTML.replace("var x = Math.floor((t * 10) % 180);", "var x = Date.now() % 180;")
        assertFalse(ContractValidator.validate(withDate).valid)
        val withPerf = VALID_HTML.replace("var x = Math.floor((t * 10) % 180);", "var x = performance.now() % 180;")
        assertFalse(ContractValidator.validate(withPerf).valid)
    }

    @Test
    fun fetchFails() {
        val html = VALID_HTML.replace("</script>", "fetch('x');\n</script>")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message.contains("fetch"))
    }

    @Test
    fun xmlNamespaceIsNotTreatedAsNetwork() {
        val html = VALID_HTML.replace("</script>", "var ns = 'http://www.w3.org/2000/svg';\n</script>")
        assertTrue(ContractValidator.validate(html).valid)
    }

    @Test
    fun extractHtml_removesFencesAndProse() {
        val raw = "Here is your animation:\n```html\n<!DOCTYPE html>\n<html><body><canvas id=\"stage\"></canvas></body></html>\n```\nEnjoy!"
        val html = ContractValidator.extractHtml(raw)
        assertEquals("<!DOCTYPE html>\n<html><body><canvas id=\"stage\"></canvas></body></html>", html)
    }

    @Test
    fun bundledSampleHtml_passesContract() {
        val f = java.io.File("../samples/sample-volcano.html")
        assertTrue("sample file missing: ${f.absolutePath}", f.exists())
        val r = ContractValidator.validate(f.readText())
        assertTrue(r.message, r.valid)
    }

    @Test
    fun extractHtml_withoutFences() {
        val raw = "Sure! <html><body>hi</body></html> done"
        assertEquals("<html><body>hi</body></html>", ContractValidator.extractHtml(raw))
    }

    // --- window.__narration contract ---

    private fun withNarration(js: String): String =
        VALID_HTML.replace("window.__duration = 30;", "window.__duration = 30;\nwindow.__narration = $js;")

    @Test
    fun narration_isOptional_absentMeansValidAndNoCues() {
        assertTrue(ContractValidator.validate(VALID_HTML).valid)
        assertTrue(NarrationParser.parse(VALID_HTML) is NarrationParse.Absent)
    }

    @Test
    fun narration_jsStyleArrayParsesAndPasses() {
        val html = withNarration(
            "[{ start: 0, text: 'جمله اول' }, {start: 2.5, text: \"جمله دوم \\\"نقل\\\"\"}]"
        )
        val r = ContractValidator.validate(html)
        assertTrue(r.message, r.valid)
        val parsed = NarrationParser.parse(html) as NarrationParse.Ok
        assertEquals(2, parsed.cues.size)
        assertEquals(0.0, parsed.cues[0].start, 0.0)
        assertEquals("جمله اول", parsed.cues[0].text)
        assertEquals(2.5, parsed.cues[1].start, 0.0)
        assertEquals("جمله دوم \"نقل\"", parsed.cues[1].text)
    }

    @Test
    fun narration_strictJsonArrayAlsoParses() {
        val html = withNarration(
            "[{\"start\": 1, \"text\": \"سلام\\u0021\"}, {\"start\": 3.5, \"text\": \"پایان\"}]"
        )
        val r = ContractValidator.validate(html)
        assertTrue(r.message, r.valid)
        val parsed = NarrationParser.parse(html) as NarrationParse.Ok
        assertEquals("سلام!", parsed.cues[0].text)
        assertEquals(3.5, parsed.cues[1].start, 0.0)
    }

    @Test
    fun narration_emptyArrayIsValid() {
        val html = withNarration("[]")
        assertTrue(ContractValidator.validate(html).valid)
        assertTrue((NarrationParser.parse(html) as NarrationParse.Ok).cues.isEmpty())
    }

    @Test
    fun narration_notAnArrayFails() {
        val html = withNarration("{ start: 0, text: 'سلام' }")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("آرایه"))
    }

    @Test
    fun narration_stringOrPrimitiveArrayFails() {
        val r = ContractValidator.validate(withNarration("['سلام']"))
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("قرارداد روایت"))
    }

    @Test
    fun narration_unclosedArrayFails() {
        val r = ContractValidator.validate(withNarration("[{ start: 0, text: 'سلام'"))
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("بسته نشده"))
    }

    @Test
    fun narration_startMustBeStrictlyIncreasing() {
        val r = ContractValidator.validate(
            withNarration("[{ start: 2, text: 'اول' }, { start: 1.5, text: 'دوم' }]")
        )
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("صعودی"))
        val equal = ContractValidator.validate(
            withNarration("[{ start: 1, text: 'اول' }, { start: 1, text: 'دوم' }]")
        )
        assertFalse(equal.valid)
        assertTrue(equal.message, equal.message.contains("صعودی"))
    }

    @Test
    fun narration_emptyTextFails() {
        val r = ContractValidator.validate(withNarration("[{ start: 0, text: '   ' }]"))
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("خالی"))
    }

    @Test
    fun narration_startMustBeBeforeDuration() {
        val r = ContractValidator.validate(withNarration("[{ start: 30, text: 'آخر' }]"))
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("__duration"))
        val after = ContractValidator.validate(withNarration("[{ start: 0, text: 'اول' }, { start: 31, text: 'بعد' }]"))
        assertFalse(after.valid)
    }

    @Test
    fun narration_negativeStartFails() {
        val r = ContractValidator.validate(withNarration("[{ start: -1, text: 'منفی' }]"))
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("منفی"))
    }

    @Test
    fun narration_nonNumericStartFails() {
        val r = ContractValidator.validate(withNarration("[{ start: 'یک', text: 'اول' }]"))
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("start"))
    }

    @Test
    fun durationMismatchWithProjectFails() {
        val ok = ContractValidator.validate(VALID_HTML, expectedDurationSeconds = 30.0)
        assertTrue(ok.message, ok.valid)
        val bad = ContractValidator.validate(VALID_HTML, expectedDurationSeconds = 45.0)
        assertFalse(bad.valid)
        assertTrue(bad.message, bad.message.contains("مدت"))
        // Small floating point differences are tolerated.
        assertTrue(ContractValidator.validate(VALID_HTML, expectedDurationSeconds = 30.02).valid)
    }

    @Test
    fun nonNumericDurationFails() {
        val html = VALID_HTML.replace("window.__duration = 30;", "window.__duration = getDuration();")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("__duration"))
    }

    @Test
    fun narration_missingTextFieldFails() {
        val r = ContractValidator.validate(withNarration("[{ start: 0 }]"))
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("text"))
    }
}
