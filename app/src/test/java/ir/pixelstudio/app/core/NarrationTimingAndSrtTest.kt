package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrationTimingAndSrtTest {

    private fun scene(subtitle: String, visual: String = "تصویر", duration: Double? = null, start: Double? = null, end: Double? = null) =
        ScriptScene(subtitle = subtitle, visual = visual, durationSeconds = duration, startSeconds = start, endSeconds = end)

    @Test
    fun timeline_equalSplitCoversWholeDurationContiguously() {
        val timings = SceneTimeline.build(listOf(scene("اول"), scene("دوم"), scene("سوم")), 30.0)
        assertEquals(3, timings.size)
        assertEquals(0, timings[0].startMs)
        assertEquals(timings[0].endMs, timings[1].startMs)
        assertEquals(timings[1].endMs, timings[2].startMs)
        assertEquals(30_000, timings[2].endMs)
        assertEquals(listOf(0, 1, 2), timings.map { it.index })
        assertEquals(listOf(10_000, 10_000, 10_000), timings.map { it.durationMs })
    }

    @Test
    fun timeline_fractionalDurationGoesToLastScene() {
        val timings = SceneTimeline.build(listOf(scene("الف"), scene("ب"), scene("ج")), 10.0)
        assertEquals(10_000, timings.last().endMs)
        assertEquals(3_333, timings[0].durationMs)
        assertEquals(3_333, timings[1].durationMs)
        assertEquals(3_334, timings[2].durationMs)
        for (i in 1 until timings.size) assertEquals(timings[i - 1].endMs, timings[i].startMs)
    }

    @Test
    fun timeline_explicitDurationsActAsWeights() {
        val timings = SceneTimeline.build(listOf(scene("کوتاه", duration = 1.0), scene("بلند", duration = 3.0)), 20.0)
        assertEquals(5_000, timings[0].durationMs)
        assertEquals(15_000, timings[1].durationMs)
        assertEquals(20_000, timings.last().endMs)
    }

    @Test
    fun timeline_explicitStartEndUsed() {
        val timings = SceneTimeline.build(
            listOf(scene("یک", start = 0.0, end = 2.0), scene("دو", start = 2.0, end = 6.0)),
            8.0,
        )
        assertEquals(2_666, timings[0].durationMs)
        assertEquals(5_334, timings[1].durationMs)
        assertEquals(8_000, timings.last().endMs)
    }

    @Test
    fun timeline_mixedExplicitAndImplicitFallsBackToEqualSplit() {
        val timings = SceneTimeline.build(listOf(scene("یک", duration = 2.0), scene("دو")), 6.0)
        assertEquals(3_000, timings[0].durationMs)
        assertEquals(3_000, timings[1].durationMs)
    }

    @Test
    fun timeline_minimumDurationPerScene() {
        val timings = SceneTimeline.build(listOf(scene("یک"), scene("دو"), scene("سه")), 0.5)
        assertEquals(SceneTimeline.MIN_SCENE_MS * 3, timings.last().endMs)
        assertTrue(timings.all { it.durationMs >= SceneTimeline.MIN_SCENE_MS })
    }

    @Test
    fun timeline_emptyScenesGiveEmptyTimings() {
        assertTrue(SceneTimeline.build(emptyList(), 30.0).isEmpty())
    }

    @Test
    fun timeline_wordTimingsAreInsideScene() {
        val timings = SceneTimeline.build(listOf(scene("سلام دنیای زیبا"), scene("پایان")), 10.0)
        val words = timings[0].words
        assertEquals(listOf("سلام", "دنیای", "زیبا"), words.map { it.text })
        for (w in words) {
            assertTrue(w.startMs >= timings[0].startMs)
            assertTrue(w.endMs > w.startMs)
            assertTrue(w.endMs <= timings[0].endMs)
        }
        assertEquals(words.last().endMs, timings[0].endMs)
    }

    @Test
    fun toCues_dropsBlankAndZeroLength() {
        val timings = listOf(
            SceneTiming(0, "اول", startMs = 0, endMs = 1000),
            SceneTiming(1, "   ", startMs = 1000, endMs = 2000),
            SceneTiming(2, "دوم", startMs = 2000, endMs = 2000),
            SceneTiming(3, "سوم", startMs = 2000, endMs = 3000, highlight = "سوم"),
        )
        val cues = SceneTimeline.toCues(timings)
        assertEquals(2, cues.size)
        assertEquals("اول", cues[0].text)
        assertEquals("سوم", cues[1].text)
        assertEquals("سوم", cues[1].highlight)
        assertEquals(2000, cues[1].startMs)
        assertEquals(3000, cues[1].endMs)
    }

    @Test
    fun parse_acceptsFencedJsonAndLegacyNarrationKey() {
        val fenced = """
            ```json
            {"title":"عنوان","scenes":[{"narration":"خط اول","visual":"شکل"},{"subtitle":"خط دوم","visual":"شکل ۲"}],"hashtags":["#الف"," "]}
            ```
        """.trimIndent()
        val plan = ScriptValidator.parse(fenced)
        assertNotNull(plan)
        plan!!
        assertEquals("عنوان", plan.title)
        assertEquals(2, plan.scenes.size)
        assertEquals("خط اول", plan.scenes[0].subtitle)
        assertEquals("خط دوم", plan.scenes[1].subtitle)
        assertEquals(listOf("#الف"), plan.hashtags)
        assertEquals(listOf("خط اول", "خط دوم"), plan.allSubtitles)
    }

    @Test
    fun parse_returnsEmptyPlanOnJunkAndValidateReportsErrors() {
        for (junk in listOf("", "not json at all")) {
            assertNull(ScriptValidator.parse(junk))
            assertNull(ScriptValidator.decode(junk))
        }
        for (junk in listOf("{}", "{\"unexpected\":true}")) {
            val empty = ScriptValidator.parse(junk)
            assertNotNull(empty)
            assertTrue(empty!!.scenes.isEmpty())
            assertTrue(ScriptValidator.validate(empty).isNotEmpty())
            assertNull(ScriptValidator.decode(junk))
        }
    }

    @Test
    fun validate_reportsMissingFields() {
        val blankTitle = ScriptValidator.validate(ScriptPlan(title = " ", scenes = listOf(scene("یک"), scene("دو"))))
        assertTrue(blankTitle.any { it.contains("عنوان") })
        val tooFew = ScriptValidator.validate(ScriptPlan(title = "ت", scenes = listOf(scene("یک"))))
        assertTrue(tooFew.any { it.contains("حداقل") })
        val tooMany = ScriptValidator.validate(ScriptPlan(title = "ت", scenes = List(13) { scene("صحنه $it") }))
        assertTrue(tooMany.any { it.contains("بیشتر از") })
        val blankSub = ScriptValidator.validate(ScriptPlan(title = "ت", scenes = listOf(scene(" "), scene("دو"))))
        assertTrue(blankSub.any { it.contains("زیرنویس صحنه 1") })
        val longSub = ScriptValidator.validate(ScriptPlan(title = "ت", scenes = listOf(scene("ا".repeat(161)), scene("دو"))))
        assertTrue(longSub.any { it.contains("طولانی") })
        val blankVisual = ScriptValidator.validate(ScriptPlan(title = "ت", scenes = listOf(scene("یک", visual = ""), scene("دو"))))
        assertTrue(blankVisual.any { it.contains("تصویر صحنه 1") })
    }

    @Test
    fun validate_acceptsWellFormedPlan() {
        val plan = ScriptPlan(title = "عنوان", scenes = listOf(scene("یک"), scene("دو")))
        assertTrue(ScriptValidator.validate(plan).isEmpty())
    }

    @Test
    fun validateScene_checksSingleScene() {
        assertTrue(ScriptValidator.validateScene(scene("یک")).isEmpty())
        assertTrue(ScriptValidator.validateScene(scene("")).any { it.contains("زیرنویس") })
        assertTrue(ScriptValidator.validateScene(scene("ا".repeat(161))).any { it.contains("طولانی") })
        assertTrue(ScriptValidator.validateScene(scene("یک", visual = " ")).any { it.contains("تصویر") })
    }

    @Test
    fun parseScene_acceptsLegacyNarrationAndRejectsJunk() {
        val s = ScriptValidator.parseScene("{\"narration\":\"خط\",\"visual\":\"شکل\"}")
        assertNotNull(s)
        assertEquals("خط", s!!.subtitle)
        assertEquals("شکل", s.visual)
        assertNull(ScriptValidator.parseScene("junk"))
        assertNull(ScriptValidator.parseScene(""))
    }

    @Test
    fun extractJson_findsObjectInText() {
        assertEquals("{\"a\":1}", ScriptValidator.extractJson("prefix {\"a\":1} suffix"))
        assertNull(ScriptValidator.extractJson("no object"))
    }

    @Test
    fun encodeDecode_roundTrip() {
        val plan = ScriptPlan(title = "ت", scenes = listOf(scene("یک"), scene("دو")), hashtags = listOf("#ت"))
        val encoded = ScriptValidator.encode(plan)
        val decoded = ScriptValidator.decode(encoded)
        assertEquals(plan, decoded)
        assertNull(ScriptValidator.decode(""))
        assertNull(ScriptValidator.decode("junk"))
        assertNull(ScriptValidator.decode("{\"title\":\"ت\"}"))
    }

    @Test
    fun encodeDecodeTimings_roundTripAndInvalid() {
        val timings = SceneTimeline.build(listOf(scene("یک"), scene("دو")), 25.0)
        val encoded = ScriptValidator.encodeTimings(timings)
        assertEquals(timings, ScriptValidator.decodeTimings(encoded))
        assertTrue(ScriptValidator.decodeTimings("").isEmpty())
        assertTrue(ScriptValidator.decodeTimings("junk").isEmpty())
    }

    @Test
    fun metadata_pixelArtDefaultsAndHashtags() {
        val plan = ScriptPlan(
            title = "فتوسنتز",
            scenes = listOf(scene("اول"), scene("دوم")),
            hashtags = listOf("گیاه ", "#علم"),
        )
        val meta = MetadataBuilder.build(plan, VideoStyle.PIXEL_ART)
        assertEquals("فتوسنتز", meta.title)
        assertEquals(1.0, meta.coverTimeSeconds, 0.0001)
        assertTrue(meta.hashtags.contains("#پیکسل_آرت"))
        assertFalse(meta.hashtags.contains("#موشن_گرافیک"))
        assertTrue(meta.hashtags.contains("#گیاه_"))
        assertTrue(meta.hashtags.contains("#علم"))
        assertTrue(meta.hashtags.contains("#آموزش_علمی"))
        assertTrue(meta.hashtags.contains("#ویدیو_کوتاه"))
        assertEquals(meta.hashtags.size, meta.hashtags.distinct().size)
        assertTrue(meta.description.contains("اول دوم"))
        assertTrue(meta.description.contains("#پیکسل_آرت"))
        assertTrue(meta.hashtags.all { it.startsWith("#") })
    }

    @Test
    fun metadata_motionGraphicsAndFallbackTitle() {
        val plan = ScriptPlan(title = " ", scenes = listOf(scene("اول"), scene("دوم")))
        val meta = MetadataBuilder.build(plan, VideoStyle.MOTION_GRAPHICS)
        assertEquals("ویدیوی آموزشی", meta.title)
        assertTrue(meta.hashtags.contains("#موشن_گرافیک"))
        assertFalse(meta.hashtags.contains("#پیکسل_آرت"))
        assertTrue(meta.description.contains("#موشن_گرافیک"))
    }

    @Test
    fun metadata_titleIsLimitedTo80Chars() {
        val plan = ScriptPlan(title = "ت".repeat(120), scenes = listOf(scene("الف"), scene("ب")))
        assertEquals(80, MetadataBuilder.build(plan).title.length)
    }

    @Test
    fun srt_formatTime() {
        assertEquals("00:00:00,000", SrtBuilder.formatTime(0))
        assertEquals("00:00:01,500", SrtBuilder.formatTime(1500))
        assertEquals("01:02:03,004", SrtBuilder.formatTime(3_723_004))
        assertEquals("00:00:00,000", SrtBuilder.formatTime(-10))
    }

    @Test
    fun srt_buildSkipsInvalidAndRenumbers() {
        val cues = listOf(
            CueTiming(0, 1500, "سلام"),
            CueTiming(1500, 2000, "   "),
            CueTiming(2000, 2000, "صفر"),
            CueTiming(2000, 3500, "دنیا"),
        )
        val srt = SrtBuilder.build(cues)
        val expected = "1\n00:00:00,000 --> 00:00:01,500\n\u200Fسلام\n\n" +
            "2\n00:00:02,000 --> 00:00:03,500\n\u200Fدنیا\n\n"
        assertEquals(expected, srt)
        assertFalse(srt.contains("3\n"))
        assertFalse(srt.contains("صفر"))
    }

    @Test
    fun srt_buildSplitsMultiLineAndAddsRtlMark() {
        val srt = SrtBuilder.build(listOf(CueTiming(0, 1000, "خط اول\nخط دوم")))
        assertEquals("1\n00:00:00,000 --> 00:00:01,000\n\u200Fخط اول\n\u200Fخط دوم\n\n", srt)
    }

    @Test
    fun srt_fileNameReplacesMp4Extension() {
        assertEquals("video.srt", SrtBuilder.srtFileName("video.mp4"))
        assertEquals("video.srt", SrtBuilder.srtFileName("video.MP4"))
        assertEquals("video.srt", SrtBuilder.srtFileName("video"))
        assertEquals("a.b.srt", SrtBuilder.srtFileName("a.b.mp4"))
    }

    @Test
    fun srt_buildFromScenesUsesSceneTimeline() {
        val timings = SceneTimeline.build(listOf(scene("اول"), scene("دوم")), 10.0)
        val srt = SrtBuilder.buildFromScenes(timings)
        assertTrue(srt.contains("1\n00:00:00,000 --> 00:00:05,000\n\u200Fاول"))
        assertTrue(srt.contains("2\n00:00:05,000 --> 00:00:10,000\n\u200Fدوم"))
    }
}
