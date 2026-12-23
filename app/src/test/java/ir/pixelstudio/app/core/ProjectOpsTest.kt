package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectOpsTest {

    private fun base(html: String = ContractValidatorTest.VALID_HTML) = Project(
        id = "p1",
        title = "آتشفشان",
        topic = "چرا آتشفشان فوران می‌کند",
        html = html,
        aspectId = AspectRatio.TALL.id,
        durationSeconds = 30,
        createdAt = 1000,
        updatedAt = 1000,
    )

    private fun plan() = ScriptPlan(
        title = "آتشفشان",
        scenes = listOf(
            ScriptScene(subtitle = "اول", visual = "a"),
            ScriptScene(subtitle = "دوم", visual = "b"),
        ),
    )

    // --- setHtml / history ---

    @Test
    fun setHtml_pushesOldHtmlToHistory() {
        val old = "<html>old</html>"
        val p = base(old)
        val updated = ProjectOps.setHtml(p, "<html>new</html>", "قبل از ساخت دوباره", 2000)
        assertEquals("<html>new</html>", updated.html)
        assertEquals(1, updated.htmlHistory.size)
        val v = updated.htmlHistory[0]
        assertEquals(old, v.html)
        assertEquals(2000L, v.savedAt)
        assertEquals("قبل از ساخت دوباره", v.note)
        assertEquals(2000L, updated.updatedAt)
        assertEquals("آتشفشان", updated.title)
    }

    @Test
    fun setHtml_sameHtmlDoesNotAddHistory() {
        val p = base()
        val same = ProjectOps.setHtml(p, p.html, "هرچی", 3000)
        assertTrue(same.htmlHistory.isEmpty())
        assertEquals(3000L, same.updatedAt)
        assertEquals(p.html, same.html)
    }

    @Test
    fun setHtml_blankOldHtmlIsNotArchived() {
        val p = base("")
        val updated = ProjectOps.setHtml(p, "<html>first</html>", "تولید", 2000)
        assertTrue(updated.htmlHistory.isEmpty())
        assertEquals("<html>first</html>", updated.html)
    }

    @Test
    fun setHtml_historyIsCappedAndNewestFirst() {
        var p = base("<html>v0</html>")
        for (i in 1..15) {
            p = ProjectOps.setHtml(p, "<html>v$i</html>", "تغییر $i", 1000L + i)
        }
        assertEquals(ProjectOps.HISTORY_LIMIT, p.htmlHistory.size)
        assertEquals("<html>v14</html>", p.htmlHistory.first().html)
        assertEquals("<html>v5</html>", p.htmlHistory.last().html)
        assertEquals("<html>v15</html>", p.html)
    }

    @Test
    fun setHtml_coalescingCodeEditsKeepsOnlyOriginalBeforeEdit() {
        val p = base("<html>v0</html>")
        val e1 = ProjectOps.setHtml(p, "<html>v1</html>", ProjectOps.CODE_EDIT_NOTE, 10_000, ProjectOps.CODE_EDIT_COALESCE_MS)
        val e2 = ProjectOps.setHtml(e1, "<html>v2</html>", ProjectOps.CODE_EDIT_NOTE, 15_000, ProjectOps.CODE_EDIT_COALESCE_MS)
        val e3 = ProjectOps.setHtml(e2, "<html>v3</html>", ProjectOps.CODE_EDIT_NOTE, 20_000, ProjectOps.CODE_EDIT_COALESCE_MS)
        assertEquals("<html>v3</html>", e3.html)
        assertEquals(1, e3.htmlHistory.size)
        assertEquals("<html>v0</html>", e3.htmlHistory[0].html)
        // After the window a new history entry is made.
        val later = ProjectOps.setHtml(e3, "<html>v4</html>", ProjectOps.CODE_EDIT_NOTE, 200_000, ProjectOps.CODE_EDIT_COALESCE_MS)
        assertEquals(2, later.htmlHistory.size)
        assertEquals("<html>v3</html>", later.htmlHistory[0].html)
        assertEquals("<html>v0</html>", later.htmlHistory[1].html)
        // A different note never coalesces.
        val other = ProjectOps.setHtml(e1, "<html>gen</html>", "قبل از ساخت انیمیشن", 12_000, ProjectOps.CODE_EDIT_COALESCE_MS)
        assertEquals(2, other.htmlHistory.size)
    }

    // --- restoreVersion ---

    @Test
    fun restoreVersion_swapsCurrentIntoHistoryAndRestoresEntry() {
        val p = base("<html>v0</html>")
        val v1 = ProjectOps.setHtml(p, "<html>v1</html>", "تغییر", 2000)
        val v2 = ProjectOps.setHtml(v1, "<html>v2</html>", "تغییر", 3000)
        // history: [v1 (at 2000), v0 (at 1000)]
        val restored = ProjectOps.restoreVersion(v2, 1, 4000)
        assertEquals("<html>v0</html>", restored.html)
        // current v2 was archived, v1 stays, v0 removed from history.
        assertEquals(2, restored.htmlHistory.size)
        assertEquals("<html>v2</html>", restored.htmlHistory[0].html)
        assertEquals("قبل از برگشت به نسخه", restored.htmlHistory[0].note)
        assertEquals("<html>v1</html>", restored.htmlHistory[1].html)
        assertEquals(4000L, restored.updatedAt)
        assertFalse(restored.animationApproved)
    }

    @Test
    fun restoreVersion_invalidIndexReturnsSameProject() {
        val p = base("<html>v0</html>")
        assertEquals(p, ProjectOps.restoreVersion(p, 3, 5000))
        assertEquals(p, ProjectOps.restoreVersion(p, -1, 5000))
    }

    @Test
    fun restoreVersion_thenRestoreAgainCanGoForward() {
        val p = base("<html>v0</html>")
        val v1 = ProjectOps.setHtml(p, "<html>v1</html>", "تغییر", 2000)
        val back = ProjectOps.restoreVersion(v1, 0, 3000)
        assertEquals("<html>v0</html>", back.html)
        // v1 is now first in history, so it can be restored again.
        val forward = ProjectOps.restoreVersion(back, 0, 4000)
        assertEquals("<html>v1</html>", forward.html)
    }

    // --- rename / duplicate ---

    @Test
    fun rename_trimsAndRejectsBlank() {
        val p = base()
        val r = ProjectOps.rename(p, "  نام   تازه  ", 2000)
        assertEquals("نام تازه", r.title)
        assertEquals(2000L, r.updatedAt)
        val blank = ProjectOps.rename(p, "   ", 2000)
        assertEquals(p, blank)
        val long = ProjectOps.rename(p, "ا".repeat(100), 2000)
        assertEquals(60, long.title.length)
    }

    @Test
    fun duplicate_getsNewIdCopyTitleAndCleanHistoryAndExport() {
        var p = base()
        p = ProjectOps.setHtml(p, "<html>v1</html>", "تغییر", 2000)
        p = ProjectOps.recordExport(p, "PixelStudio_1.mp4", 2500)
        val copy = ProjectOps.duplicate(p, "p2", 9000)
        assertEquals("p2", copy.id)
        assertEquals("آتشفشان (کپی)", copy.title)
        assertEquals("<html>v1</html>", copy.html)
        assertTrue(copy.htmlHistory.isEmpty())
        assertFalse(copy.hasExport)
        assertEquals("", copy.lastExportName)
        assertEquals(0L, copy.lastExportAt)
        assertEquals(9000L, copy.createdAt)
        assertEquals(9000L, copy.updatedAt)
        // Original is untouched.
        assertEquals("p1", p.id)
        assertEquals(1, p.htmlHistory.size)
        assertTrue(p.hasExport)
    }

    @Test
    fun duplicate_resetsStyleChoiceAndStep() {
        var p = base()
        p = ProjectOps.setStyle(p, VideoStyle.MOTION_GRAPHICS, 100)
        p = ProjectOps.setScript(p, plan(), 200)
        p = ProjectOps.approveScenario(p, plan(), 300)
        p = ProjectOps.setAnimation(p, "<html>new</html>", "تولید", 400)
        p = ProjectOps.approveAnimation(p, 500)
        val copy = ProjectOps.duplicate(p, "p2", 9000)
        assertFalse(copy.styleChosen)
        assertEquals(ConversationStep.STYLE.id, copy.conversationStep)
        assertFalse(copy.scenarioApproved)
        assertFalse(copy.animationApproved)
    }

    // --- 7-step flow ops ---

    @Test
    fun flow_styleAndScriptApprovalBuildsTimingsAndClearsHtml() {
        val p = base()
        assertEquals(ConversationStep.STYLE.id, p.conversationStep)

        val styled = ProjectOps.setStyle(p, VideoStyle.MOTION_GRAPHICS, 10)
        assertEquals("motion_graphics", styled.style)
        assertTrue(styled.styleChosen)
        assertEquals(ConversationStep.SCRIPT.id, styled.conversationStep)
        assertEquals(10L, styled.updatedAt)

        val drafted = ProjectOps.setScript(styled, plan(), 20)
        assertFalse(drafted.scenarioApproved)
        assertNotNull(drafted.script)
        assertEquals(2, drafted.script!!.scenes.size)

        val approved = ProjectOps.approveScenario(drafted, plan(), 30)
        assertTrue(approved.scenarioApproved)
        assertFalse(approved.animationApproved)
        assertEquals(ConversationStep.ANIMATION.id, approved.conversationStep)
        assertEquals("", approved.html)
        assertEquals(1, approved.htmlHistory.size)
        assertEquals(ContractValidatorTest.VALID_HTML, approved.htmlHistory[0].html)
        assertEquals(2, approved.timings.size)
        assertEquals(0, approved.timings.first().startMs)
        assertEquals(30_000, approved.timings.last().endMs)
    }

    @Test
    fun flow_updateSceneSubtitleAndVisual() {
        var p = base()
        p = ProjectOps.setStyle(p, VideoStyle.PIXEL_ART, 10)
        p = ProjectOps.approveScenario(p, plan(), 20)
        p = ProjectOps.setAnimation(p, "<html>anim</html>", "تولید", 30)

        val edited = ProjectOps.updateSceneSubtitle(p, 1, "  متن تازه  ", 40)
        assertEquals("متن تازه", edited.script!!.scenes[1].subtitle)
        assertFalse(edited.scenarioApproved)
        assertFalse(edited.animationApproved)
        assertEquals(ConversationStep.SCRIPT.id, edited.conversationStep)
        assertEquals("", edited.html)
        assertEquals(2, edited.timings.size)
        assertEquals("متن تازه", edited.timings[1].subtitle)

        // Invalid index is a no-op.
        assertEquals(edited, ProjectOps.updateSceneSubtitle(edited, 9, "x", 41))

        val visual = ProjectOps.updateSceneVisual(edited, 0, "  نمای تازه  ", 50)
        assertEquals("نمای تازه", visual.script!!.scenes[0].visual)
        assertFalse(visual.scenarioApproved)
        assertFalse(visual.animationApproved)
        assertEquals(edited, ProjectOps.updateSceneVisual(edited, -1, "x", 51))
    }

    @Test
    fun flow_setDurationClampsAndRebuildsTimings() {
        var p = base()
        p = ProjectOps.approveScenario(p, plan(), 20)
        p = ProjectOps.approveAnimation(p, 25)
        val short = ProjectOps.setDuration(p, 5, 30)
        assertEquals(10, short.durationSeconds)
        assertEquals(10_000, short.timings.last().endMs)
        assertFalse(short.animationApproved)
        val long = ProjectOps.setDuration(short, 90, 40)
        assertEquals(60, long.durationSeconds)
        assertEquals(60_000, long.timings.last().endMs)
        assertEquals(40L, long.updatedAt)
    }

    @Test
    fun flow_animationApprovalAndFinalPreview() {
        var p = base("")
        p = ProjectOps.setStyle(p, VideoStyle.PIXEL_ART, 10)
        p = ProjectOps.approveScenario(p, plan(), 20)
        val anim = ProjectOps.setAnimation(p, ContractValidatorTest.VALID_HTML, "قبل از ساخت انیمیشن", 30)
        assertEquals(ConversationStep.PREVIEW.id, anim.conversationStep)
        assertFalse(anim.animationApproved)
        assertEquals("", anim.lastExportName)

        val approved = ProjectOps.approveAnimation(anim, 40)
        assertTrue(approved.animationApproved)
        assertEquals(ConversationStep.SETTINGS.id, approved.conversationStep)

        val final = ProjectOps.openFinalPreview(approved, 50)
        assertEquals(ConversationStep.FINAL_PREVIEW.id, final.conversationStep)
        val back = ProjectOps.backToSettings(final, 60)
        assertEquals(ConversationStep.SETTINGS.id, back.conversationStep)
        assertEquals(60L, back.updatedAt)
    }

    // --- subtitle settings ---

    @Test
    fun subtitleOps_updateFieldsAndStayOnSettingsStep() {
        val p = base()
        val off = ProjectOps.setSubtitlesOn(p, false, 10)
        assertFalse(off.subtitlesEnabled)
        assertEquals(ConversationStep.SETTINGS.id, off.conversationStep)

        val style = ProjectOps.setSubtitleStyle(off, SubtitleStyle.ACCENT, 11)
        assertEquals("accent", style.subtitleStyle)
        val size = ProjectOps.setSubtitleSize(style, SubtitleSize.LARGE, 12)
        assertEquals("lg", size.subtitleSize)
        val pos = ProjectOps.setSubtitlePosition(size, SubtitlePosition.TOP, 13)
        assertEquals("top", pos.subtitlePosition)
        val hl = ProjectOps.setSubtitleHighlight(pos, false, 14)
        assertFalse(hl.subtitleHighlight)

        assertEquals(0f, ProjectOps.setSubtitleBgOpacity(hl, -1f, 15).subtitleBgOpacity, 0.0001f)
        assertEquals(0.95f, ProjectOps.setSubtitleBgOpacity(hl, 2f, 15).subtitleBgOpacity, 0.0001f)
        assertEquals(0.7f, ProjectOps.setSubtitleBgOpacity(hl, 0.7f, 15).subtitleBgOpacity, 0.0001f)

        assertEquals("آتشفشان", hl.title)
        assertEquals(14L, hl.updatedAt)
    }

    // --- music / sfx settings ---

    @Test
    fun musicOps_updateFieldsAndClampVolume() {
        val p = base()
        val musicOff = ProjectOps.setMusicOn(p, false, 10)
        assertFalse(musicOff.musicEnabled)
        assertEquals(ConversationStep.SETTINGS.id, musicOff.conversationStep)

        val sfxOff = ProjectOps.setSfxOn(musicOff, false, 11)
        assertFalse(sfxOff.sfxEnabled)

        assertEquals(0f, ProjectOps.setMusicVolume(sfxOff, -0.5f, 12).musicVolume, 0.0001f)
        assertEquals(1f, ProjectOps.setMusicVolume(sfxOff, 3f, 12).musicVolume, 0.0001f)
        assertEquals(0.45f, ProjectOps.setMusicVolume(sfxOff, 0.45f, 12).musicVolume, 0.0001f)
        assertEquals(12L, ProjectOps.setMusicVolume(sfxOff, 0.45f, 12).updatedAt)
    }

    // --- export record ---

    @Test
    fun recordExport_setsNameTimeAndHasExport() {
        val p = base()
        assertFalse(p.hasExport)
        val done = ProjectOps.recordExport(p, "PixelStudio_20261222_183000_9x16.mp4", 5000)
        assertTrue(done.hasExport)
        assertEquals("PixelStudio_20261222_183000_9x16.mp4", done.lastExportName)
        assertEquals(5000L, done.lastExportAt)
        assertEquals(p.html, done.html)
    }

    @Test
    fun recordExport_storesUriPathAndStep() {
        val p = base()
        val done = ProjectOps.recordExport(
            p, "a.mp4", 5000, uri = "content://x/a.mp4", displayPath = "/Movies/a.mp4",
            conversationStep = ConversationStep.DONE.id,
        )
        assertEquals("content://x/a.mp4", done.lastExportUri)
        assertEquals("/Movies/a.mp4", done.lastExportDisplayPath)
        assertEquals(ConversationStep.DONE.id, done.conversationStep)
        // Later records without uri keep the old values.
        val again = ProjectOps.recordExport(done, "b.mp4", 6000)
        assertEquals("content://x/a.mp4", again.lastExportUri)
        assertEquals(ConversationStep.DONE.id, again.conversationStep)
    }

    // --- search ---

    @Test
    fun filtered_matchesTitleOrTopicAndBlankReturnsAll() {
        val a = base().copy(id = "a", title = "آتشفشان", topic = "چرا آتشفشان فوران می‌کند")
        val b = base().copy(id = "b", title = "گیاه", topic = "فتوسنتز در گیاهان")
        val c = base().copy(id = "c", title = "فضا", topic = "سیاه‌چاله چیست")
        val all = listOf(a, b, c)
        assertEquals(all, ProjectOps.filtered(all, "   "))
        assertEquals(listOf(a), ProjectOps.filtered(all, "فوران"))
        assertEquals(listOf(b), ProjectOps.filtered(all, "گیاه"))
        assertEquals(listOf(b), ProjectOps.filtered(all, "فتوسنتز"))
        assertEquals(listOf(c), ProjectOps.filtered(all, "سیاه"))
        assertTrue(ProjectOps.filtered(all, "ناموجود").isEmpty())
        // Title search is case-insensitive for Latin too.
        val latin = base().copy(id = "d", title = "Volcano", topic = "x")
        assertEquals(listOf(latin), ProjectOps.filtered(listOf(latin, b), "volcano"))
    }

    @Test
    fun topicSuggestions_areShortDistinctAndPersian() {
        val all = TopicSuggestions.ALL
        assertTrue(all.size >= 6)
        assertEquals(all.size, all.distinct().size)
        for (s in all) {
            assertTrue(s.isNotBlank())
            assertTrue("too long: $s", s.length in 6..40)
            assertTrue("not Persian: $s", s.any { it in '\u0600'..'\u06FF' })
        }
    }
}
