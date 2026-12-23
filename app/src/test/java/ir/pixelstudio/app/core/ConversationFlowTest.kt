package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationFlowTest {

    private fun project(
        styleChosen: Boolean = false,
        scriptJson: String = "",
        timingsJson: String = "",
        html: String = "",
        scenarioApproved: Boolean = false,
        animationApproved: Boolean = false,
        step: String = ConversationStep.STYLE.id,
        lastExportName: String = "",
        lastExportAt: Long = 0L,
        durationSeconds: Int = 30,
    ) = Project(
        id = "p1",
        title = "پروژه آزمایشی",
        topic = "فتوسنتز",
        html = html,
        styleChosen = styleChosen,
        scriptJson = scriptJson,
        timingsJson = timingsJson,
        scenarioApproved = scenarioApproved,
        animationApproved = animationApproved,
        conversationStep = step,
        lastExportName = lastExportName,
        lastExportAt = lastExportAt,
        durationSeconds = durationSeconds,
    )

    private val plan = ScriptPlan(
        title = "فتوسنتز",
        scenes = listOf(
            ScriptScene(subtitle = "اول", visual = "برگ"),
            ScriptScene(subtitle = "دوم", visual = "نور"),
        ),
    )
    private val planJson = ScriptValidator.encode(plan)
    private val timingsJson = ScriptValidator.encodeTimings(SceneTimeline.build(plan.scenes, 30.0))

    @Test
    fun stepLabels_coverSevenSteps() {
        assertEquals(7, ConversationStep.entries.size)
        assertEquals("گام 1 از 7", ConversationFlow.stepLabel(ConversationStep.STYLE))
        assertEquals("گام 2 از 7", ConversationFlow.stepLabel(ConversationStep.SCRIPT))
        assertEquals("گام 3 از 7", ConversationFlow.stepLabel(ConversationStep.ANIMATION))
        assertEquals("گام 4 از 7", ConversationFlow.stepLabel(ConversationStep.PREVIEW))
        assertEquals("گام 5 از 7", ConversationFlow.stepLabel(ConversationStep.SETTINGS))
        assertEquals("گام 6 از 7", ConversationFlow.stepLabel(ConversationStep.FINAL_PREVIEW))
        assertEquals("گام 7 از 7", ConversationFlow.stepLabel(ConversationStep.DONE))
    }

    @Test
    fun stepIds_roundTrip_andUnknownFallsBackToStyle() {
        for (step in ConversationStep.entries) assertEquals(step, ConversationStep.fromId(step.id))
        assertEquals(ConversationStep.STYLE, ConversationStep.fromId("unknown"))
        assertEquals(ConversationStep.STYLE, ConversationStep.fromId(null))
        assertEquals(ConversationStep.SCRIPT, ConversationStep.STYLE.next)
        assertEquals(ConversationStep.DONE, ConversationStep.DONE.next)
    }

    @Test
    fun noSpeechStepExists() {
        assertFalse(ConversationStep.entries.any { it.id.contains("voice") || it.id.contains("audio") || it.id.contains("sample") })
    }

    @Test
    fun frameTimes_areStartMiddleAndJustBeforeEnd() {
        assertEquals(listOf(0.0, 15.0, 29.8), ConversationFlow.frameTimes(30))
        assertEquals(listOf(0.0, 5.0, 9.8), ConversationFlow.frameTimes(10))
        assertEquals(listOf(0.0, 0.5, 0.8), ConversationFlow.frameTimes(1))
    }

    @Test
    fun timingsFresh_matchesScriptAndDuration() {
        val fresh = project(styleChosen = true, scriptJson = planJson, timingsJson = timingsJson)
        assertTrue(ConversationFlow.timingsFresh(fresh))
        assertFalse(ConversationFlow.timingsFresh(fresh.copy(durationSeconds = 45)))
        assertFalse(ConversationFlow.timingsFresh(fresh.copy(scriptJson = "")))
        assertFalse(ConversationFlow.timingsFresh(fresh.copy(timingsJson = "")))
        val changedPlan = ScriptValidator.encode(plan.copy(scenes = plan.scenes.map { it.copy(subtitle = "تغییر") }))
        assertFalse(ConversationFlow.timingsFresh(fresh.copy(scriptJson = changedPlan)))
    }

    @Test
    fun resolvedStep_walksThroughAllGates() {
        val start = project()
        assertEquals(ConversationStep.STYLE, ConversationFlow.resolvedStep(start))

        val styled = ProjectOps.setStyle(start, VideoStyle.MOTION_GRAPHICS, 100L)
        assertEquals("motion_graphics", styled.style)
        assertEquals(ConversationStep.SCRIPT, ConversationFlow.resolvedStep(styled))

        val drafted = ProjectOps.setScript(styled, plan, 110L)
        assertFalse(drafted.scenarioApproved)
        assertEquals(ConversationStep.SCRIPT, ConversationFlow.resolvedStep(drafted))

        val approved = ProjectOps.approveScenario(drafted, plan, 120L)
        assertTrue(approved.scenarioApproved)
        assertEquals(2, approved.timings.size)
        assertEquals(30_000, approved.timings.last().endMs)
        assertEquals(ConversationStep.ANIMATION, ConversationFlow.resolvedStep(approved))

        val animated = ProjectOps.setAnimation(approved, "<html>anim</html>", "ساخت انیمیشن", 130L)
        assertEquals(ConversationStep.PREVIEW, ConversationFlow.resolvedStep(animated))

        val animationApproved = ProjectOps.approveAnimation(animated, 140L)
        assertTrue(animationApproved.animationApproved)
        assertEquals(ConversationStep.SETTINGS, ConversationFlow.resolvedStep(animationApproved))

        val finalPreview = ProjectOps.openFinalPreview(animationApproved, 150L)
        assertEquals(ConversationStep.FINAL_PREVIEW, ConversationFlow.resolvedStep(finalPreview))

        val exported = ProjectOps.recordExport(
            finalPreview, "video.mp4", 160L,
            conversationStep = ConversationStep.DONE.id,
        )
        assertEquals(ConversationStep.DONE, ConversationFlow.resolvedStep(exported))
    }

    @Test
    fun resolvedStep_doneWithoutExportFallsBackToSettings() {
        val doneNoExport = project(
            styleChosen = true, scriptJson = planJson, timingsJson = timingsJson,
            html = "<html></html>", scenarioApproved = true, animationApproved = true,
            step = ConversationStep.DONE.id,
        )
        assertEquals(ConversationStep.SETTINGS, ConversationFlow.resolvedStep(doneNoExport))
    }

    @Test
    fun resolvedStep_unapprovedAnimationReviewStaysOnPreview() {
        val reviewing = project(
            styleChosen = true, scriptJson = planJson, timingsJson = timingsJson,
            html = "<html></html>", scenarioApproved = true, animationApproved = false,
            step = ConversationStep.FINAL_PREVIEW.id,
        )
        assertEquals(ConversationStep.PREVIEW, ConversationFlow.resolvedStep(reviewing))
    }

    @Test
    fun isCompleted_comparesStepOrder() {
        assertTrue(ConversationFlow.isCompleted(ConversationStep.STYLE, ConversationStep.SCRIPT))
        assertTrue(ConversationFlow.isCompleted(ConversationStep.SCRIPT, ConversationStep.FINAL_PREVIEW))
        assertFalse(ConversationFlow.isCompleted(ConversationStep.SETTINGS, ConversationStep.SETTINGS))
        assertFalse(ConversationFlow.isCompleted(ConversationStep.DONE, ConversationStep.SETTINGS))
    }

    @Test
    fun fullFlow_keepsScriptTimingsInSync() {
        var p = project()
        p = ProjectOps.setStyle(p, VideoStyle.PIXEL_ART, 1L)
        p = ProjectOps.setScript(p, plan, 2L)
        p = ProjectOps.approveScenario(p, plan, 3L)
        p = ProjectOps.setAnimation(p, "<html>a</html>", "ساخت", 4L)
        p = ProjectOps.approveAnimation(p, 5L)
        p = ProjectOps.setSubtitlesOn(p, false, 6L)
        p = ProjectOps.setMusicOn(p, true, 7L)
        p = ProjectOps.setSfxOn(p, false, 8L)
        p = ProjectOps.setMusicVolume(p, 0.4f, 9L)
        assertEquals(ConversationStep.SETTINGS, ConversationFlow.resolvedStep(p))
        assertTrue(ConversationFlow.timingsFresh(p))
        assertEquals("پروژه آزمایشی", p.title)
    }
}
