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
            PX.init(document.getElementById('stage'));
            window.__duration = 30;
            window.__seek = function(t) {
              c.fillStyle = '#101820'; c.fillRect(0, 0, 180, 320);
              var x = Math.floor((t * 10) % 180);
              c.fillStyle = '#ff5a5f'; c.fillRect(x, 100, 8, 8);
            };
            </script></body></html>
        """.trimIndent()

        val VALID_MOTION_HTML = VALID_HTML.replace("PX.init(document.getElementById('stage'));", "PS.init(document.getElementById('stage'));")
    }

    @Test
    fun validSelfContainedHtml_passes() {
        val r = ContractValidator.validate(VALID_HTML)
        assertTrue(r.message, r.valid)
        assertTrue(r.errors.isEmpty())
    }

    @Test
    fun validMotionHtml_passes() {
        val r = ContractValidator.validate(VALID_MOTION_HTML, style = VideoStyle.MOTION_GRAPHICS)
        assertTrue(r.message, r.valid)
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
        val text = f.readText()
        val style = if (text.contains("PS.") || text.contains("window.PS")) VideoStyle.MOTION_GRAPHICS else VideoStyle.PIXEL_ART
        val r = ContractValidator.validate(text, style = style)
        assertTrue(r.message, r.valid)
    }

    @Test
    fun extractHtml_withoutFences() {
        val raw = "Sure! <html><body>hi</body></html> done"
        assertEquals("<html><body>hi</body></html>", ContractValidator.extractHtml(raw))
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
    fun durationToleranceBoundary() {
        assertTrue(ContractValidator.validate(VALID_HTML, expectedDurationSeconds = 30.05).valid)
        assertFalse(ContractValidator.validate(VALID_HTML, expectedDurationSeconds = 30.06).valid)
        assertEquals(0.05, ContractValidator.DURATION_TOLERANCE_SECONDS, 0.0001)
    }

    @Test
    fun nonNumericDurationFails() {
        val html = VALID_HTML.replace("window.__duration = 30;", "window.__duration = getDuration();")
        val r = ContractValidator.validate(html)
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("__duration"))
    }

    @Test
    fun veryLargeHtmlFails() {
        val big = VALID_HTML + "<!--" + "x".repeat(ContractValidator.MAX_HTML_CHARS) + "-->"
        val r = ContractValidator.validate(big)
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("بزرگ"))
    }

    // --- style engine contract ---

    @Test
    fun pixelHtmlFailsWhenMotionStyleIsSelected() {
        val r = ContractValidator.validate(VALID_HTML, style = VideoStyle.MOTION_GRAPHICS)
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("موتور موشن‌گرافیک (PS)"))
    }

    @Test
    fun motionHtmlFailsWhenPixelStyleIsSelected() {
        val r = ContractValidator.validate(VALID_MOTION_HTML, style = VideoStyle.PIXEL_ART)
        assertFalse(r.valid)
        assertTrue(r.message, r.message.contains("موتور پیکسل‌آرت (PX)"))
    }

    @Test
    fun styleEngineAcceptsWindowGlobal() {
        val pixel = VALID_HTML.replace("PX.init(document.getElementById('stage'));", "window.PX = window.PX;")
        assertTrue(ContractValidator.validate(pixel, style = VideoStyle.PIXEL_ART).valid)
        val motion = VALID_MOTION_HTML.replace("PS.init(document.getElementById('stage'));", "window.PS = window.PS;")
        assertTrue(ContractValidator.validate(motion, style = VideoStyle.MOTION_GRAPHICS).valid)
    }
}
