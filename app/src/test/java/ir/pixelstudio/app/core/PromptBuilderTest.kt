package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {

    // --- system prompt: pixel art (default) ---

    @Test
    fun systemPrompt_usesLogicalResolutionPerAspectAndIntegerScale() {
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.WIDE, 30).contains("320x180"))
        val tall = PromptBuilder.systemPrompt(AspectRatio.TALL, 30)
        assertTrue(tall.contains("180x320"))
        assertTrue(tall.contains("1080x1920"))
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.SQUARE, 30).contains("270x270"))
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.TALL, 30, VideoStyle.PIXEL_ART).contains("1080x1920"))
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.TALL, 30, VideoStyle.PIXEL_ART).contains("180x320"))
    }

    @Test
    fun systemPrompt_containsTimeContractEngineAndNoPersianCanvasText() {
        val p = PromptBuilder.systemPrompt(AspectRatio.TALL, 45, VideoStyle.PIXEL_ART)
        assertTrue(p.contains("<canvas id=\"stage\""))
        assertTrue(p.contains("window.__seek = function(t)"))
        assertTrue(p.contains("window.__duration = 45"))
        assertTrue(p.contains("window.PX"))
        assertTrue(p.contains("PX.init"))
        assertTrue(p.contains("Never draw Persian/Arabic text on the canvas"))
        assertTrue(p.contains("Do NOT start your own requestAnimationFrame"))
        assertTrue(p.contains("No network"))
        assertTrue(p.contains("Math.random"))
        assertTrue(p.contains("Date.now"))
        assertTrue(p.contains("performance.now"))
        assertTrue(p.contains("No localStorage"))
        assertTrue(p.contains("HARD RESTRICTIONS"))
        assertTrue(p.contains("TIME CONTRACT (MANDATORY)"))
        assertTrue(p.contains("پیکسل آرت"))
        assertFalse(p.contains("window.PS"))
        assertFalse(p.contains("PS.init"))
        assertFalse(p.contains("PS.PALETTES"))
    }

    @Test
    fun systemPrompt_motionStyleUsesMotionEngineAndOutputResolution() {
        val p = PromptBuilder.systemPrompt(AspectRatio.TALL, 30, VideoStyle.MOTION_GRAPHICS)
        assertTrue(p.contains("window.PS"))
        assertTrue(p.contains("PS.init"))
        assertTrue(p.contains("PS.PALETTES"))
        assertTrue(p.contains("1080x1920"))
        assertTrue(p.contains("PS.transition"))
        assertTrue(p.contains("PS.easeOut"))
        assertTrue(p.contains("PS.easeInOut"))
        assertTrue(p.contains("موشن گرافیک"))
        assertTrue(p.contains("window.__duration = 30"))
        assertTrue(p.contains("window.__seek"))
        assertFalse(p.contains("window.PX"))
        assertFalse(p.contains("PX.init"))
        assertFalse(p.contains("180x320"))
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.WIDE, 30, VideoStyle.MOTION_GRAPHICS).contains("1920x1080"))
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.SQUARE, 30, VideoStyle.MOTION_GRAPHICS).contains("1080x1080"))
    }

    @Test
    fun systemPrompt_hasNoNarrationContractOrSpeechInstructions() {
        for (style in VideoStyle.entries) {
            val p = PromptBuilder.systemPrompt(AspectRatio.TALL, 30, style)
            assertFalse(p.contains("NARRATION CONTRACT"))
            assertFalse(p.contains("window.__narration"))
            assertFalse(p.contains("hasMeasuredTimings"))
            assertFalse(p.contains("Speech takes about 15 characters per second"))
        }
    }

    @Test
    fun systemPrompt_differsBetweenStyles() {
        val pixel = PromptBuilder.systemPrompt(AspectRatio.TALL, 30, VideoStyle.PIXEL_ART)
        val motion = PromptBuilder.systemPrompt(AspectRatio.TALL, 30, VideoStyle.MOTION_GRAPHICS)
        assertNotEquals(pixel, motion)
        assertTrue(PromptBuilder.systemPrompt(AspectRatio.TALL, 30) == pixel)
    }

    // --- user prompt ---

    @Test
    fun userPrompt_withTimings_listsScenesAndSubtitles() {
        val plan = ScriptPlan(
            title = "آتشفشان",
            scenes = listOf(
                ScriptScene("زیر زمین سنگ مذاب جمع می‌شود.", "Magma under ground"),
                ScriptScene("گدازه از دهانه بیرون می‌ریزد.", "Lava flows"),
            ),
        )
        val timings = listOf(
            SceneTiming(0, plan.scenes[0].subtitle, plan.scenes[0].visual, 0, 2500),
            SceneTiming(1, plan.scenes[1].subtitle, plan.scenes[1].visual, 2620, 5000),
        )
        val u = PromptBuilder.userPrompt("موضوع", AspectRatio.TALL, 30, plan, timings)
        assertTrue(u.contains("Scene 1: start=0.00s end=2.50s"))
        assertTrue(u.contains("Scene 2: start=2.62s end=5.00s"))
        assertTrue(u.contains("Magma under ground"))
        assertTrue(u.contains("Lava flows"))
        assertTrue(u.contains("subtitle: \"زیر زمین سنگ مذاب جمع می‌شود.\""))
        assertTrue(u.contains("subtitle: \"گدازه از دهانه بیرون می‌ریزد.\""))
        assertTrue(u.contains("uses window.PX"))
        assertFalse(u.contains("window.__narration"))
        assertFalse(u.contains("NARRATION CONTRACT"))
    }

    @Test
    fun userPrompt_withPlanButNoTimings_splitsDurationEvenly() {
        val plan = ScriptPlan(
            title = "آتشفشان",
            scenes = listOf(
                ScriptScene("اول", "First"),
                ScriptScene("دوم", "Second"),
                ScriptScene("سوم", "Third"),
            ),
        )
        val u = PromptBuilder.userPrompt("موضوع", AspectRatio.TALL, 30, plan, null)
        assertTrue(u.contains("Scene 1: start=0.00s end=10.00s"))
        assertTrue(u.contains("Scene 2: start=10.00s end=20.00s"))
        assertTrue(u.contains("Scene 3: start=20.00s end=30.00s"))
    }

    @Test
    fun userPrompt_withoutScript_mentionsTimeContract() {
        val u = PromptBuilder.userPrompt("  فتوسنتز  ", AspectRatio.SQUARE, 60)
        assertTrue(u.contains("Topic: فتوسنتز"))
        assertTrue(u.contains("60-second"))
        assertTrue(u.contains("270x270"))
        assertTrue(u.contains("1:1"))
        assertTrue(u.contains("window.PX"))
        assertFalse(u.contains("SCENES AND EXACT TIMINGS"))
        assertFalse(u.contains("window.__narration"))
    }

    @Test
    fun userPrompt_motionStyleMentionsMotionEngineAndOutputSize() {
        val u = PromptBuilder.userPrompt("فتوسنتز", AspectRatio.SQUARE, 60, style = VideoStyle.MOTION_GRAPHICS)
        assertTrue(u.contains("Canvas resolution: 1080x1080 (1:1)"))
        assertTrue(u.contains("uses window.PS"))
        assertTrue(u.contains("موشن گرافیک"))
        assertFalse(u.contains("uses window.PX"))
    }

    // --- script prompts ---

    @Test
    fun scriptPrompts_requireJsonScenesFactsAndUncertainFlags() {
        val sys = PromptBuilder.scriptSystemPrompt()
        assertTrue(sys.contains("JSON FORMAT (exact keys)"))
        assertTrue(sys.contains("uncertain"))
        assertTrue(sys.contains("factCheck"))
        assertTrue(sys.contains("Never ask the animator to draw Persian text"))
        assertTrue(sys.contains("scientifically accurate"))
        assertTrue(sys.contains("NO voice-over"))
        assertFalse(sys.contains("window.__narration"))
        val user = PromptBuilder.scriptUserPrompt("سیاه‌چاله", AspectRatio.TALL, 30)
        assertTrue(user.contains("Topic: سیاه‌چاله"))
        assertTrue(user.contains("30 seconds"))
        assertTrue(user.contains("پیکسل آرت (pixel_art)"))
        val repair = PromptBuilder.scriptRepairPrompt("{}", "خطای تست")
        assertTrue(repair.contains("خطای تست"))
        assertTrue(repair.contains("{}"))
    }

    @Test
    fun scriptPrompts_motionStyleIsLabeled() {
        val sys = PromptBuilder.scriptSystemPrompt(VideoStyle.MOTION_GRAPHICS)
        assertTrue(sys.contains("modern flat motion-graphics"))
        assertNotEquals(PromptBuilder.scriptSystemPrompt(VideoStyle.PIXEL_ART), sys)
        val user = PromptBuilder.scriptUserPrompt("سیاه‌چاله", AspectRatio.TALL, 30, VideoStyle.MOTION_GRAPHICS)
        assertTrue(user.contains("موشن گرافیک (motion_graphics)"))
    }

    @Test
    fun sceneRegeneratePrompt_containsSceneContextAndInstruction() {
        val plan = ScriptPlan(
            title = "آتشفشان",
            scenes = listOf(
                ScriptScene("اول", "First"),
                ScriptScene("دوم", "Second"),
                ScriptScene("سوم", "Third"),
            ),
        )
        val p = PromptBuilder.sceneRegeneratePrompt(plan, 1, 30, "  کوتاه‌تر بنویس  ", VideoStyle.MOTION_GRAPHICS)
        assertTrue(p.contains("Rewrite ONLY scene 2"))
        assertTrue(p.contains("30-second موشن گرافیک"))
        assertTrue(p.contains("کوتاه‌تر بنویس"))
        assertTrue(p.contains("Previous scene 2 subtitle: دوم"))
        assertTrue(p.contains("Previous scene 2 visual: Second"))
        assertTrue(p.contains("Neighbour before: اول"))
        assertTrue(p.contains("Neighbour after: سوم"))
        assertTrue(p.contains("Topic/title: آتشفشان"))
    }

    @Test
    fun sceneRegeneratePrompt_handlesEdgeScenes() {
        val plan = ScriptPlan(title = "ت", scenes = listOf(ScriptScene("اول", "First")))
        val p = PromptBuilder.sceneRegeneratePrompt(plan, 0, 20, "")
        assertTrue(p.contains("Neighbour before: (none)"))
        assertTrue(p.contains("Neighbour after: (none)"))
        assertFalse(p.contains("Extra instruction from the user"))
    }

    // --- repair & connection ---

    @Test
    fun repairPrompt_listsErrorsAndHtml() {
        val r = PromptBuilder.repairPrompt("<html></html>", listOf("خطای اول", "خطای دوم"))
        assertTrue(r.contains("خطای اول"))
        assertTrue(r.contains("خطای دوم"))
        assertTrue(r.contains("<html></html>"))
        assertTrue(r.contains("Fix ALL of these errors"))
    }

    @Test
    fun connectionTestPrompt_asksForOkOnly() {
        assertEquals("Reply with the single word: OK. Do not add anything else.", PromptBuilder.connectionTestPrompt())
    }

    // --- geometry ---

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
