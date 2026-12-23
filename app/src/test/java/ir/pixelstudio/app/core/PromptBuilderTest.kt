package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {

    @Test
    fun systemPrompt_usesLogicalResolutionPerAspectAndIntegerScale() {
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.WIDE, 30).contains("320x180"))
        val tall = PromptBuilder.systemPrompt(AspectRatio.TALL, 30)
        assertTrue(tall.contains("180x320"))
        assertTrue(tall.contains("1080x1920"))
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.SQUARE, 30).contains("270x270"))
    }

    @Test
    fun systemPrompt_containsTimeContractEngineAndNoPersianCanvasText() {
        val p = PromptBuilder.systemPrompt(AspectRatio.TALL, 45)
        assertTrue(p.contains("<canvas id=\"stage\""))
        assertTrue(p.contains("window.__seek"))
        assertTrue(p.contains("window.__duration = 45"))
        assertTrue(p.contains("window.PX"))
        assertTrue(p.contains("PX.init"))
        assertTrue(p.contains("NEVER draw Persian/Arabic text on the canvas"))
        assertTrue(p.contains("Do NOT start your own requestAnimationFrame"))
        assertTrue(p.contains("No network"))
        assertTrue(p.contains("Math.random"))
        assertTrue(p.contains("Date.now"))
        assertTrue(p.contains("performance.now"))
        assertTrue(p.contains("HARD RESTRICTIONS"))
        assertTrue(p.contains("NARRATION CONTRACT"))
        assertTrue(p.contains("strictly increasing"))
    }

    @Test
    fun systemPrompt_withMeasuredTimings_requiresExactTimings() {
        val p = PromptBuilder.systemPrompt(AspectRatio.TALL, 30, hasMeasuredTimings = true)
        assertTrue(p.contains("EXACT TIMINGS ALREADY MEASURED"))
        assertTrue(p.contains("Do not change the text or the times"))
        assertFalse(p.contains("Speech takes about 15 characters per second"))
    }

    @Test
    fun userPrompt_withTimings_listsScenesAndFixedNarration() {
        val plan = ScriptPlan(
            title = "آتشفشان",
            scenes = listOf(
                ScriptScene("زیر زمین سنگ مذاب جمع می‌شود.", "Magma under ground"),
                ScriptScene("گدازه از دهانه بیرون می‌ریزد.", "Lava flows"),
            ),
        )
        val timings = listOf(
            SceneTiming(0, plan.scenes[0].narration, 0, 2500, 2500),
            SceneTiming(1, plan.scenes[1].narration, 2620, 5000, 2380),
        )
        val u = PromptBuilder.userPrompt("موضوع", AspectRatio.TALL, 30, plan, timings)
        assertTrue(u.contains("Scene 1: start=0.00s end=2.50s"))
        assertTrue(u.contains("Scene 2: start=2.62s end=5.00s"))
        assertTrue(u.contains("Magma under ground"))
        assertTrue(u.contains("window.__narration MUST be exactly"))
        assertTrue(u.contains("{ start: 2.62, text: \"گدازه از دهانه بیرون می‌ریزد.\" }"))
    }

    @Test
    fun userPrompt_withoutScript_mentionsTimeContract() {
        val u = PromptBuilder.userPrompt("  فتوسنتز  ", AspectRatio.SQUARE, 60)
        assertTrue(u.contains("Topic: فتوسنتز"))
        assertTrue(u.contains("60-second"))
        assertTrue(u.contains("270x270"))
        assertTrue(u.contains("1:1"))
        assertTrue(u.contains("window.__narration"))
        assertTrue(u.contains("window.PX"))
    }

    @Test
    fun scriptPrompts_requireJsonScenesFactsAndUncertainFlags() {
        val sys = PromptBuilder.scriptSystemPrompt()
        assertTrue(sys.contains("JSON FORMAT"))
        assertTrue(sys.contains("uncertain"))
        assertTrue(sys.contains("factCheck"))
        assertTrue(sys.contains("Never ask the animator to draw Persian text"))
        assertTrue(sys.contains("scientifically accurate"))
        val user = PromptBuilder.scriptUserPrompt("سیاه‌چاله", AspectRatio.TALL, 30)
        assertTrue(user.contains("Topic: سیاه‌چاله"))
        assertTrue(user.contains("30 seconds"))
        val repair = PromptBuilder.scriptRepairPrompt("{}", "خطای تست")
        assertTrue(repair.contains("خطای تست"))
    }

    @Test
    fun repairPrompt_listsErrorsAndHtml() {
        val r = PromptBuilder.repairPrompt("<html></html>", listOf("خطای اول", "خطای دوم"))
        assertTrue(r.contains("خطای اول"))
        assertTrue(r.contains("خطای دوم"))
        assertTrue(r.contains("<html></html>"))
    }

    @Test
    fun aspectRatios_report1080pOutputSizesWithIntegerScale() {
        assertEquals(1920, AspectRatio.WIDE.outputWidth)
        assertEquals(1080, AspectRatio.WIDE.outputHeight)
        assertEquals(6, AspectRatio.WIDE.integerScale)
        assertEquals(1080, AspectRatio.TALL.outputWidth)
        assertEquals(1920, AspectRatio.TALL.outputHeight)
        assertEquals(6, AspectRatio.TALL.integerScale)
        assertEquals(1080, AspectRatio.SQUARE.outputWidth)
        assertEquals(1080, AspectRatio.SQUARE.outputHeight)
        assertEquals(4, AspectRatio.SQUARE.integerScale)
        for (a in AspectRatio.ALL) {
            assertEquals(a.outputWidth, a.logicalWidth * a.integerScale)
            assertEquals(a.outputHeight, a.logicalHeight * a.integerScale)
        }
    }
}
