package ir.pixelstudio.app.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationFlowTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun plan(vararg narrations: String) = ScriptPlan(
        title = "چرخه آب",
        scenes = narrations.mapIndexed { i, text -> ScriptScene(narration = text, visual = "صحنه ${i + 1}") },
    )

    private fun timingsFor(p: ScriptPlan) = p.scenes.mapIndexed { i, s ->
        SceneTiming(index = i, text = s.narration.trim(), startMs = i * 1000, endMs = (i + 1) * 1000, audioDurationMs = 1000)
    }

    private fun baseProject(p: ScriptPlan = plan("آب تبخیر می‌شود. سپس بخار بالا می‌رود.", "باران می‌بارد!")) = Project(
        id = "p1",
        title = "چرخه آب",
        topic = "چرخه آب",
        html = "",
        scriptJson = ScriptValidator.encode(p),
        createdAt = 1,
        updatedAt = 1,
    )

    @Test
    fun firstSentence_stopsAtPersianAndLatinPunctuation() {
        assertEquals("آب تبخیر می‌شود.", ConversationFlow.firstSentence("  آب تبخیر می‌شود. سپس بخار بالا می‌رود.  "))
        assertEquals("چرا آسمان آبی است؟", ConversationFlow.firstSentence("چرا آسمان آبی است؟ چون نور پراکنده می‌شود."))
        assertEquals("Rain falls!", ConversationFlow.firstSentence("Rain falls! Then rivers grow."))
        assertEquals("بدون علامت پایان", ConversationFlow.firstSentence("بدون علامت پایان"))
        assertEquals("", ConversationFlow.firstSentence("   "))
        assertEquals("خط اول", ConversationFlow.firstSentence("خط اول\nخط دوم. جمله دوم"))
    }

    @Test
    fun firstSentence_usesFirstNonBlankSceneAndNormalizesForSpeech() {
        val p = plan("   ", "عدد ۱۲ مهم است. ادامه")
        assertEquals("عدد ۱۲ مهم است.", ConversationFlow.firstSentence(p))
        assertEquals(
            PersianText.normalizeForSpeech("عدد ۱۲ مهم است."),
            ConversationFlow.sampleSpeechText(p),
        )
        assertEquals("", ConversationFlow.sampleSpeechText(null))
    }

    @Test
    fun frameTimes_areStartMiddleAndNearEnd() {
        val times = ConversationFlow.frameTimes(30)
        assertEquals(3, times.size)
        assertEquals(0.0, times[0], 0.0001)
        assertEquals(15.0, times[1], 0.0001)
        assertEquals(29.8, times[2], 0.0001)
        val shortTimes = ConversationFlow.frameTimes(1)
        assertTrue(shortTimes.all { it >= 0.0 })
        assertEquals(3, shortTimes.size)
        assertEquals(3, ConversationFlow.FRAME_LABELS.size)
        assertEquals(3, ConversationFlow.FRAME_FILE_NAMES.size)
    }

    @Test
    fun timingsFresh_comparesSceneCountAndTrimmedText() {
        val p = plan("صحنه اول.", "صحنه دوم.")
        assertFalse(ConversationFlow.timingsFresh(baseProject(p)))
        val withTimings = baseProject(p).copy(timingsJson = json.encodeToString(timingsFor(p)))
        assertTrue(ConversationFlow.timingsFresh(withTimings))
        val changed = withTimings.copy(scriptJson = ScriptValidator.encode(plan("صحنه اول.", "تغییر یافته.")))
        assertFalse(ConversationFlow.timingsFresh(changed))
    }

    @Test
    fun resolvedStep_followsApprovalGatesInOrder() {
        val p = baseProject(plan("صحنه اول.", "صحنه دوم."))
        val exists: (String) -> Boolean = { true }

        assertEquals(ConversationStep.SCENARIO, ConversationFlow.resolvedStep(p, exists))

        val scenarioOk = ProjectOps.approveScenario(p, p.script!!, 10)
        assertEquals(ConversationStep.SAMPLE, ConversationFlow.resolvedStep(scenarioOk, exists))

        val sampleOk = ProjectOps.approveSample(scenarioOk.copy(sampleAudioPath = "/tmp/sample.wav"), 20)
        assertEquals(ConversationStep.FULL_AUDIO, ConversationFlow.resolvedStep(sampleOk, exists))

        val fullOk = ProjectOps.setFullNarration(sampleOk, json.encodeToString(timingsFor(p.script!!)), "/tmp/full.wav", 30)
        assertEquals(ConversationStep.FRAMES, ConversationFlow.resolvedStep(fullOk, exists))

        val framesOk = ProjectOps.setFrames(fullOk, listOf("/a.png", "/b.png", "/c.png"), 40)
        assertEquals(ConversationStep.FRAMES, ConversationFlow.resolvedStep(framesOk, exists))

        val approved = ProjectOps.approveFrames(framesOk, 50)
        assertEquals(ConversationStep.PREVIEW, ConversationFlow.resolvedStep(approved, exists))

        val exported = ProjectOps.recordExport(
            approved, "PixelStudio.mp4", 60, uri = "content://video/1",
            displayPath = "Movies/PixelStudio/PixelStudio.mp4",
            conversationStep = ConversationStep.DONE.id,
        )
        assertEquals(ConversationStep.DONE, ConversationFlow.resolvedStep(exported, exists))
    }

    @Test
    fun resolvedStep_missingFilesOnlyRecaptureThatStage() {
        val p = plan("صحنه اول.", "صحنه دوم.")
        val exists: (String) -> Boolean = { true }
        val scenarioOk = ProjectOps.approveScenario(baseProject(p), baseProject(p).script!!, 10)
        val sampleOk = ProjectOps.approveSample(scenarioOk.copy(sampleAudioPath = "/sample.wav"), 20)
        val fullOk = ProjectOps.setFullNarration(sampleOk, json.encodeToString(timingsFor(p)), "/full.wav", 30)
        val framesOk = ProjectOps.setFrames(fullOk, listOf("/a.png", "/b.png", "/c.png"), 40)
        val approved = ProjectOps.approveFrames(framesOk, 50)

        // Missing full audio goes back to full audio, without reopening the approved sample.
        assertEquals(
            ConversationStep.FULL_AUDIO,
            ConversationFlow.resolvedStep(approved) { it != "/full.wav" },
        )
        // Missing frame goes back to frames, without redoing audio.
        assertEquals(
            ConversationStep.FRAMES,
            ConversationFlow.resolvedStep(approved) { it != "/b.png" },
        )
        // A missing sample file does not reopen the sample step after it was approved.
        assertEquals(
            ConversationStep.PREVIEW,
            ConversationFlow.resolvedStep(approved) { it != "/sample.wav" },
        )
    }

    @Test
    fun resolvedStep_staleTimingsOrMissingScriptReopensEarlierStep() {
        val p = plan("صحنه اول.", "صحنه دوم.")
        val scenarioOk = ProjectOps.approveScenario(baseProject(p), baseProject(p).script!!, 10)
        val sampleOk = ProjectOps.approveSample(scenarioOk, 20)
        val fullOk = ProjectOps.setFullNarration(sampleOk, json.encodeToString(timingsFor(p)), "/full.wav", 30)
        val noScript = fullOk.copy(scriptJson = "")
        assertEquals(ConversationStep.SCENARIO, ConversationFlow.resolvedStep(noScript) { true })
        val staleTimings = fullOk.copy(timingsJson = "")
        assertEquals(ConversationStep.FULL_AUDIO, ConversationFlow.resolvedStep(staleTimings) { true })
    }

    @Test
    fun isCompleted_marksOnlyStepsBeforeCurrent() {
        assertTrue(ConversationFlow.isCompleted(ConversationStep.SCENARIO, ConversationStep.SAMPLE))
        assertFalse(ConversationFlow.isCompleted(ConversationStep.SAMPLE, ConversationStep.SAMPLE))
        assertTrue(ConversationFlow.isCompleted(ConversationStep.FRAMES, ConversationStep.PREVIEW))
        assertFalse(ConversationFlow.isCompleted(ConversationStep.DONE, ConversationStep.PREVIEW))
    }

    @Test
    fun projectOps_approveScenarioTrimsTextClearsCodeAndResetsGates() {
        val p = plan("  صحنه اول.  ", "صحنه دوم.").let { it }
        val withOld = baseProject(p).copy(
            html = "<html>old</html>",
            timingsJson = "[]",
            sampleAudioPath = "/old-sample.wav",
            fullAudioPath = "/old-full.wav",
            framePaths = listOf("/old1.png", "/old2.png", "/old3.png"),
            sampleApproved = true,
            framesApproved = true,
            conversationStep = ConversationStep.DONE.id,
            lastExportName = "old.mp4",
            lastExportAt = 99,
            lastExportUri = "content://old",
            lastExportDisplayPath = "Movies/PixelStudio/old.mp4",
        )
        val approved = ProjectOps.approveScenario(withOld, withOld.script!!, 500)
        assertTrue(approved.scenarioApproved)
        assertFalse(approved.sampleApproved)
        assertFalse(approved.framesApproved)
        assertEquals(ConversationStep.SAMPLE.id, approved.conversationStep)
        assertEquals("", approved.html)
        assertEquals("<html>old</html>", approved.htmlHistory.first().html)
        assertEquals("صحنه اول.", approved.script!!.scenes[0].narration)
        assertEquals("", approved.timingsJson)
        assertEquals("", approved.sampleAudioPath)
        assertEquals("", approved.fullAudioPath)
        assertTrue(approved.framePaths.isEmpty())
        assertEquals("", approved.lastExportName)
        assertEquals(0L, approved.lastExportAt)
        assertEquals("", approved.lastExportUri)
        assertEquals(500L, approved.updatedAt)
    }

    @Test
    fun projectOps_updateScenarioNarrationInvalidatesDownstreamAndKeepsRawTyping() {
        val p = baseProject().copy(
            timingsJson = "[]",
            sampleAudioPath = "/s.wav",
            fullAudioPath = "/f.wav",
            framePaths = listOf("/a.png"),
            sampleApproved = true,
            lastExportName = "old.mp4",
        )
        val edited = ProjectOps.updateScenarioNarration(p, 0, "متن تازه ", 700)
        assertEquals("متن تازه ", edited.script!!.scenes[0].narration)
        assertEquals("", edited.timingsJson)
        assertEquals("", edited.fullAudioPath)
        assertTrue(edited.framePaths.isEmpty())
        assertFalse(edited.sampleApproved)
        assertFalse(edited.scenarioApproved)
        assertEquals(ConversationStep.SCENARIO.id, edited.conversationStep)
        assertEquals("", edited.lastExportName)
        // Out-of-range edits are ignored.
        assertEquals(edited, ProjectOps.updateScenarioNarration(edited, 99, "x", 800))
    }

    @Test
    fun projectOps_sampleFramesAndExportTransitions() {
        val scenarioOk = ProjectOps.approveScenario(baseProject(), baseProject().script!!, 10)
        val withSample = ProjectOps.setSampleAudio(scenarioOk, "/sample.wav", 20)
        assertEquals("/sample.wav", withSample.sampleAudioPath)
        assertEquals(ConversationStep.SAMPLE.id, withSample.conversationStep)

        val sampleOk = ProjectOps.approveSample(withSample, 30)
        assertTrue(sampleOk.sampleApproved)
        assertEquals(ConversationStep.FULL_AUDIO.id, sampleOk.conversationStep)

        val full = ProjectOps.setFullNarration(sampleOk, "[]", "/full.wav", 40)
        assertEquals("/full.wav", full.fullAudioPath)
        assertEquals(ConversationStep.FRAMES.id, full.conversationStep)

        val frames = ProjectOps.setFrames(full, listOf("/1.png", "/2.png", "/3.png", "/4.png"), 50)
        assertEquals(3, frames.framePaths.size)
        assertEquals(ConversationStep.FRAMES.id, frames.conversationStep)

        val approved = ProjectOps.approveFrames(frames, 60)
        assertTrue(approved.framesApproved)
        assertEquals(ConversationStep.PREVIEW.id, approved.conversationStep)

        val invalidated = ProjectOps.invalidateFrames(approved, 70)
        assertFalse(invalidated.framesApproved)
        assertTrue(invalidated.framePaths.isEmpty())
        assertEquals(ConversationStep.FRAMES.id, invalidated.conversationStep)

        val exported = ProjectOps.recordExport(
            approved, "new.mp4", 80, uri = "content://video/2",
            displayPath = "Movies/PixelStudio/new.mp4", conversationStep = ConversationStep.DONE.id,
        )
        assertEquals("content://video/2", exported.lastExportUri)
        assertEquals("Movies/PixelStudio/new.mp4", exported.lastExportDisplayPath)
        assertEquals(ConversationStep.DONE.id, exported.conversationStep)
        assertEquals("new.mp4", exported.lastExportName)
    }

    @Test
    fun projectOps_duplicateResetsConversationStateAndMediaPaths() {
        val p = baseProject().copy(
            scenarioApproved = true,
            sampleApproved = true,
            framesApproved = true,
            conversationStep = ConversationStep.DONE.id,
            sampleAudioPath = "/s.wav",
            fullAudioPath = "/f.wav",
            framePaths = listOf("/a.png", "/b.png", "/c.png"),
            lastExportName = "old.mp4",
            lastExportAt = 5,
            lastExportUri = "content://old",
            lastExportDisplayPath = "Movies/PixelStudio/old.mp4",
        )
        val copy = ProjectOps.duplicate(p, "p2", 900)
        assertEquals("p2", copy.id)
        assertEquals(ConversationStep.SCENARIO.id, copy.conversationStep)
        assertFalse(copy.scenarioApproved)
        assertFalse(copy.sampleApproved)
        assertFalse(copy.framesApproved)
        assertEquals("", copy.sampleAudioPath)
        assertEquals("", copy.fullAudioPath)
        assertTrue(copy.framePaths.isEmpty())
        assertEquals("", copy.lastExportName)
        assertEquals(0L, copy.lastExportAt)
        assertEquals("", copy.lastExportUri)
        assertEquals("", copy.lastExportDisplayPath)
        assertEquals(900L, copy.updatedAt)
    }
}
