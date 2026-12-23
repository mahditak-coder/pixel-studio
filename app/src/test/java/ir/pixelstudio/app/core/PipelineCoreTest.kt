package ir.pixelstudio.app.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PipelineCoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    // --- Script validation ---

    private fun scene(n: String, visual: String = "Pixel art scene") = ScriptScene(
        narration = n,
        visual = visual,
        factCheck = "شناخته‌شده است.",
        claims = listOf(ScriptClaim("ادعا", uncertain = false)),
    )

    private fun json(plan: ScriptPlan): String = ScriptValidator.encode(plan)

    @Test
    fun scriptValidator_parsesValidPlanWithFencedJson() {
        val plan = ScriptPlan(
            title = "آتشفشان",
            scenes = listOf(scene("زیر زمین سنگ مذاب جمع می‌شود."), scene("گدازه از دهانه بیرون می‌ریزد.")),
            description = "توضیح",
            hashtags = listOf("#آتشفشان", "#علوم"),
        )
        val r = ScriptValidator.parse("```json\n${json(plan)}\n```")
        assertTrue(r.toString(), r.isSuccess)
        assertEquals(plan.scenes, r.getOrThrow().scenes)
        assertEquals("آتشفشان", r.getOrThrow().title)
    }

    @Test
    fun scriptValidator_rejectsTooFewScenesBlankFieldsAndLatinNarration() {
        val one = ScriptPlan(scenes = listOf(scene("فقط یک صحنه")))
        assertTrue(ScriptValidator.parse(json(one)).isFailure)
        val blank = ScriptPlan(scenes = listOf(scene(" "), scene("دوم")))
        val blankErr = ScriptValidator.parse(json(blank)).exceptionOrNull()!!.message!!
        assertTrue(blankErr.contains("خالی"))
        val latin = ScriptPlan(scenes = listOf(scene("This is English text"), scene("دوم")))
        assertTrue(ScriptValidator.parse(json(latin)).exceptionOrNull()!!.message!!.contains("فارسی"))
        val badTag = ScriptPlan(scenes = listOf(scene("اول"), scene("دوم")), hashtags = listOf("بدون_هش"))
        assertTrue(ScriptValidator.parse(json(badTag)).exceptionOrNull()!!.message!!.contains("هش"))
        val notJson = ScriptValidator.parse("no json here")
        assertTrue(notJson.isFailure)
    }

    @Test
    fun scriptValidator_flagsUncertainClaims() {
        val plan = ScriptPlan(
            scenes = listOf(
                scene("اول"),
                ScriptScene("دوم", "visual", factCheck = "", claims = listOf(ScriptClaim("x", uncertain = true, note = "بررسی شود"))),
            ),
        )
        assertTrue(plan.hasUncertainClaims)
        assertFalse(ScriptPlan(scenes = listOf(scene("اول"), scene("دوم"))).hasUncertainClaims)
    }

    @Test
    fun parseScene_handlesSingleSceneAndRejectsBadOnes() {
        val ok = ScriptValidator.parseScene("""{"narration":"یک جمله فارسی کوتاه.","visual":"A pixel volcano","factCheck":"ok","claims":[]}""")
        assertTrue(ok.isSuccess)
        assertEquals("A pixel volcano", ok.getOrThrow().visual)
        assertTrue(ScriptValidator.parseScene("""{"narration":"","visual":"x"}""").isFailure)
        assertTrue(ScriptValidator.parseScene("not json").isFailure)
    }

    @Test
    fun metadataBuilder_usesPlanAndAddsGenericTags() {
        val plan = ScriptPlan(
            title = "سیاه‌چاله",
            description = "توضیح ویدیو",
            hashtags = listOf("#فضا", "سیاه چاله"),
            scenes = listOf(scene("اول"), scene("دوم")),
        )
        val meta = MetadataBuilder.build("عنوان پروژه", plan, "سیاه‌چاله چیست")
        assertEquals("سیاه‌چاله", meta.title)
        assertEquals("توضیح ویدیو", meta.description)
        assertTrue(meta.hashtags.contains("#فضا"))
        assertTrue(meta.hashtags.contains("#سیاه_چاله"))
        assertTrue(meta.hashtags.contains("#پیکسل_آرت"))
        assertTrue(meta.descriptionWithHashtags().contains("#پیکسل_آرت"))
        val fallback = MetadataBuilder.build("پروژه من", null, "چرخه آب")
        assertEquals("پروژه من", fallback.title)
        assertTrue(fallback.description.contains("چرخه آب"))
        assertTrue(fallback.coverTimeSeconds > 0.0)
    }

    // --- PagePreparer ---

    @Test
    fun pagePreparer_injectsEngineAndClockGuardBeforeFirstScript() {
        val html = ContractValidatorTest.VALID_HTML
        val prepared = PagePreparer.prepare(html)
        val guardIndex = prepared.indexOf(PagePreparer.HARNESS_ID)
        val userScriptIndex = prepared.indexOf("window.__duration")
        assertTrue(guardIndex in 1 until userScriptIndex)
        assertTrue(prepared.contains("window.PX = PX"))
        assertTrue(prepared.contains("window.requestAnimationFrame = noop"))
        assertTrue(prepared.contains("canvas#stage"))
        // Idempotent.
        assertEquals(prepared, PagePreparer.prepare(prepared))
        // Engine is not injected when the page already defines window.PX.
        val own = html.replace("<script>", "<script>window.PX = {};</script><script>")
        val preparedOwn = PagePreparer.prepare(own)
        assertFalse(preparedOwn.contains("var PALETTES = {"))
        assertTrue(preparedOwn.contains("window.requestAnimationFrame = noop"))
    }

    @Test
    fun pagePreparer_probeAndSeekJsSurfaceErrors() {
        assertTrue(PagePreparer.probeJs().contains("MISSING_SEEK"))
        assertTrue(PagePreparer.probeJs().contains("BAD_DURATION"))
        val seek = PagePreparer.seekJs(12.34567)
        assertTrue(seek.contains("window.__seek(12.34567)"))
        assertTrue(seek.contains("'ERR:'"))
    }

    // --- FrameHealth ---

    @Test
    fun frameHealth_detectsBlankFramesAndStaticVideo() {
        val w = 16
        val h = 8
        val blank = IntArray(w * h) { 0xFF000000.toInt() }
        val health = FrameHealth(staleWarnFrames = 3)
        val c = health.check(blank, w, h)
        assertTrue(c.blank)
        assertEquals(1, c.distinctColors)
        assertEquals(0.0, c.nonBlackRatio, 0.0)
        assertEquals(1, health.blankFrames)
        val colored = IntArray(w * h) { if (it % 2 == 0) 0xFFFF0000.toInt() else 0xFF00FF00.toInt() }
        val c2 = health.check(colored, w, h)
        assertFalse(c2.blank)
        assertEquals(2, c2.distinctColors)
        assertEquals(1.0, c2.nonBlackRatio, 0.0)
    }

    @Test
    fun frameHealth_warnsOnStaticAndLongStaleStretches() {
        val w = 8
        val h = 8
        val a = IntArray(w * h) { 0xFF112233.toInt() }
        val b = IntArray(w * h) { 0xFF445566.toInt() }
        val staticHealth = FrameHealth(staleWarnFrames = 2)
        repeat(5) { staticHealth.check(a, w, h) }
        assertTrue(staticHealth.warnings(30).any { it.contains("هیچ تغییری") })
        val staleHealth = FrameHealth(staleWarnFrames = 3)
        repeat(4) { staleHealth.check(a, w, h) }
        repeat(5) { staleHealth.check(b, w, h) }
        assertTrue(staleHealth.warnings(30).any { it.contains("ثابت") })
        val moving = FrameHealth(staleWarnFrames = 3)
        repeat(5) { i -> moving.check(IntArray(w * h) { 0xFF000000.toInt() or (i * 100000 + it) }, w, h) }
        assertTrue(moving.warnings(30).isEmpty())
    }

    // --- ProjectRepository + ProjectTransfer ---

    @Test
    fun repository_updatesImmediatelyAndWritesOffMainThread() = runBlocking {
        val dir = temp.newFolder("repo")
        val repo = ProjectRepository(ProjectStore(dir))
        assertTrue(repo.projects.value.isEmpty())
        val p = Project(id = "a", title = "آتشفشان", topic = "موضوع", html = "", updatedAt = 10)
        repo.save(p)
        assertEquals(1, repo.projects.value.size)
        repo.flush()
        // A fresh store instance reads what the background worker wrote.
        assertEquals("آتشفشان", ProjectStore(dir).get("a")?.title)
        repo.save(p.copy(title = "جدید", updatedAt = 20))
        repo.flush()
        assertEquals("جدید", ProjectStore(dir).get("a")?.title)
        repo.delete("a")
        repo.flush()
        assertNull(ProjectStore(dir).get("a"))
        assertTrue(repo.projects.value.isEmpty())
    }

    @Test
    fun transfer_roundTripsProjectsAndRegeneratesCollidingIds() {
        val p1 = Project(id = "a", title = "اول", topic = "موضوع اول", html = ContractValidatorTest.VALID_HTML, updatedAt = 5)
        val p2 = Project(id = "b", title = "دوم", topic = "موضوع دوم", html = "", updatedAt = 6)
        val exported = ProjectTransfer.exportJson(listOf(p1, p2), 1000)
        val result = ProjectTransfer.importJson(exported, existingIds = setOf("a"), now = 5000, newId = { "new-id" })
        assertEquals(2, result.projects.size)
        val first = result.projects[0]
        val second = result.projects[1]
        assertEquals("new-id", first.id) // collided with existing id
        assertEquals("b", second.id)
        assertEquals("اول", first.title)
        assertEquals(ContractValidatorTest.VALID_HTML, first.html)
        assertEquals(5000L, first.updatedAt)
        assertEquals("", first.lastExportName)
        assertTrue(result.message, result.message.contains("2"))
    }

    @Test
    fun transfer_rejectsWrongFormatAndSkipsEmptyProjects() {
        val broken = ProjectTransfer.importJson("not json", emptySet(), 1)
        assertTrue(broken.projects.isEmpty())
        assertTrue(broken.message, broken.message.contains("خوانده نشد"))
        val bad = ProjectTransfer.importJson("{}", emptySet(), 1)
        assertTrue(bad.projects.isEmpty())
        assertTrue(bad.message, bad.message.contains("پروژه معتبری"))
        val other = ProjectTransfer.importJson("""{"format":"other"}""", emptySet(), 1)
        assertTrue(other.message, other.message.contains("پشتیبان"))
        val emptyTopic = ProjectBundle(projects = listOf(Project(id = "x", title = "", topic = "", html = "")))
        val raw = kotlinx.serialization.json.Json.encodeToString(ProjectBundle.serializer(), emptyTopic)
        val skipped = ProjectTransfer.importJson(raw, emptySet(), 1)
        assertTrue(skipped.projects.isEmpty())
        val future = ProjectTransfer.importJson(
            """{"format":"pixel-studio-projects","version":99,"projects":[]}""",
            emptySet(), 1,
        )
        assertTrue(future.message.contains("جدیدتر"))
    }

    @Test
    fun transfer_preservesScriptAndTimings() {
        val plan = ScriptPlan(title = "ت", scenes = listOf(scene("اول"), scene("دوم")))
        val p = Project(
            id = "s",
            title = "ت",
            topic = "موضوع",
            html = "",
            scriptJson = ScriptValidator.encode(plan),
            timingsJson = "[{\"index\":0,\"text\":\"اول\",\"startMs\":0,\"endMs\":1000,\"audioDurationMs\":1000}]",
            subtitleStyle = "pixel",
            musicEnabled = false,
            createdAt = 1,
            updatedAt = 1,
        )
        val raw = ProjectTransfer.exportJson(listOf(p), 2)
        val imported = ProjectTransfer.importJson(raw, emptySet(), 3).projects.single()
        assertNotNull(imported.script)
        assertEquals("اول", imported.script!!.scenes[0].narration)
        assertTrue(imported.hasScript)
        assertEquals("pixel", imported.subtitleStyle)
        assertFalse(imported.musicEnabled)
    }
}
