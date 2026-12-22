package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrationTimingAndSrtTest {

    // --- Word timing ---

    @Test
    fun splitWordsProportional_equalLengthsShareTimeEqually() {
        val words = NarrationTiming.splitWordsProportional("سلام دنیا", 1000)
        assertEquals(2, words.size)
        assertEquals("سلام", words[0].text)
        assertEquals(0, words[0].startMs)
        assertEquals(500, words[0].endMs)
        assertEquals("دنیا", words[1].text)
        assertEquals(500, words[1].startMs)
        assertEquals(1000, words[1].endMs)
    }

    @Test
    fun splitWordsProportional_usesCharacterLengths() {
        // lengths 1, 2, 3 -> total 6
        val words = NarrationTiming.splitWordsProportional("ا اب ابج", 1000)
        assertEquals(3, words.size)
        assertEquals(0, words[0].startMs)
        assertEquals(166, words[0].endMs)
        assertEquals(166, words[1].startMs)
        assertEquals(500, words[1].endMs)
        assertEquals(500, words[2].startMs)
        assertEquals(1000, words[2].endMs)
    }

    @Test
    fun splitWordsProportional_emptyTextOrZeroDurationGivesEmpty() {
        assertTrue(NarrationTiming.splitWordsProportional("   ", 1000).isEmpty())
        assertTrue(NarrationTiming.splitWordsProportional("سلام", 0).isEmpty())
    }

    @Test
    fun wordsFromRanges_usesEngineCharRangesAndFrames() {
        val text = "سلام دنیا"
        // "سلام" = 0..4, "دنیا" = 5..9 at 1000 Hz -> frame 500 is 500ms.
        val spans = listOf(RangeSpan(0, 4, 0), RangeSpan(5, 9, 500))
        val words = NarrationTiming.wordsFromRanges(text, spans, durationMs = 1200, sampleRate = 1000)
        assertEquals(2, words.size)
        assertEquals("سلام", words[0].text)
        assertEquals(0, words[0].startMs)
        assertEquals(500, words[0].endMs)
        assertEquals("دنیا", words[1].text)
        assertEquals(500, words[1].startMs)
        assertEquals(1200, words[1].endMs)
    }

    @Test
    fun wordsFromRanges_badSpansFallBackToEmpty() {
        assertTrue(NarrationTiming.wordsFromRanges("سلام", emptyList(), 1000, 22050).isEmpty())
        assertTrue(NarrationTiming.wordsFromRanges("سلام", listOf(RangeSpan(0, 99, 0)), 1000, 22050).isEmpty())
    }

    // --- Schedule rules ---

    @Test
    fun build_usesRealDurationsFromWav() {
        val cues = listOf(NarrationCue(0.0, "جمله اول"), NarrationCue(2.0, "جمله دوم"))
        val t = NarrationTiming.build(cues, listOf(1800, 1500), totalDurationSeconds = 10)
        assertEquals(2, t.size)
        assertEquals(0, t[0].startMs)
        assertEquals(1800, t[0].endMs)
        assertEquals(1800, t[0].audioDurationMs)
        assertEquals(2000, t[1].startMs)
        assertEquals(3500, t[1].endMs)
        assertEquals(3500, t[1].audioStartMs + t[1].audioDurationMs)
    }

    @Test
    fun build_longerThanGap_keepsOwnStartAndAllowsLightOverlap() {
        // Sentence 1 real audio (2.5s) is longer than the gap to sentence 2 (2.0s).
        val cues = listOf(NarrationCue(0.0, "الف"), NarrationCue(2.0, "ب"))
        val t = NarrationTiming.build(cues, listOf(2500, 1000), totalDurationSeconds = 10)
        assertEquals(0, t[0].startMs)
        assertEquals(2500, t[0].endMs) // ends at start + real audio, not pushed to next start
        assertEquals(2000, t[1].startMs) // next sentence keeps its own start
        assertTrue(t[0].endMs > t[1].startMs) // light overlap is allowed
        assertEquals(3000, t[1].endMs)
    }

    @Test
    fun build_neverGoesPastVideoEndAndMarksAudioTrim() {
        val cues = listOf(NarrationCue(9.0, "جمله آخر"))
        val t = NarrationTiming.build(cues, listOf(3000), totalDurationSeconds = 10)
        assertEquals(1, t.size)
        assertEquals(9000, t[0].startMs)
        assertEquals(10000, t[0].endMs) // clipped to video end
        assertEquals(3000, t[0].audioDurationMs)
        assertEquals(1000, t[0].audioPlayableMs(10000)) // audio trimmed at video end
    }

    @Test
    fun build_dropsCuesAfterVideoEndAndEmptyText() {
        val cues = listOf(
            NarrationCue(0.0, "اول"),
            NarrationCue(3.0, "   "),
            NarrationCue(10.0, "بعد از پایان"),
            NarrationCue(12.0, "خیلی بعد"),
        )
        val t = NarrationTiming.build(cues, listOf(1000, 1000, 1000, 1000), totalDurationSeconds = 10)
        assertEquals(1, t.size)
        assertEquals("اول", t[0].text)
    }

    @Test
    fun build_missingDurationUsesEstimate() {
        val cues = listOf(NarrationCue(0.0, "یک جمله کوتاه فارسی"))
        val t = NarrationTiming.build(cues, emptyList(), totalDurationSeconds = 10)
        assertEquals(1, t.size)
        val expected = NarrationTiming.estimateDurationMs("یک جمله کوتاه فارسی", 1.0f)
        assertEquals(expected, t[0].audioDurationMs)
        assertEquals(expected, t[0].endMs)
    }

    @Test
    fun build_usesProvidedWordTimingsWhenAvailable() {
        val cues = listOf(NarrationCue(1.0, "سلام دنیا"))
        val words = listOf(WordTiming("سلام", 0, 300), WordTiming("دنیا", 300, 800))
        val t = NarrationTiming.build(cues, listOf(800), 10, listOf(words))
        assertEquals(words, t[0].words)
    }

    @Test
    fun estimateDuration_getSlowerWithHigherSpeechRateAndHasMinimum() {
        val text = "این یک جمله آزمایشی برای سنجش سرعت گفتار است."
        val normal = NarrationTiming.estimateDurationMs(text, 1.0f)
        val fast = NarrationTiming.estimateDurationMs(text, 1.4f)
        val slow = NarrationTiming.estimateDurationMs(text, 0.8f)
        assertTrue(fast < normal)
        assertTrue(slow > normal)
        assertEquals(NarrationTiming.MIN_ESTIMATE_MS, NarrationTiming.estimateDurationMs("ا", 1.0f))
        assertEquals(0, NarrationTiming.estimateDurationMs("  ", 1.0f))
    }

    // --- SRT ---

    @Test
    fun srtFormatTime_isHHMMSSCommaMillis() {
        assertEquals("00:00:00,000", SrtBuilder.formatTime(0))
        assertEquals("00:00:01,250", SrtBuilder.formatTime(1250))
        assertEquals("00:01:02,003", SrtBuilder.formatTime(62_003))
        assertEquals("01:02:03,456", SrtBuilder.formatTime(3_723_456))
        assertEquals("00:00:00,000", SrtBuilder.formatTime(-5))
    }

    @Test
    fun srtBuild_hasNumberTimingAndRtlMark() {
        val cues = listOf(NarrationCue(0.0, "جمله اول"), NarrationCue(2.5, "جمله دوم"))
        val timings = NarrationTiming.build(cues, listOf(2000, 1500), totalDurationSeconds = 10)
        val srt = SrtBuilder.build(timings)
        val expected = "1\n" +
            "00:00:00,000 --> 00:00:02,000\n" +
            "\u200Fجمله اول\n" +
            "\n" +
            "2\n" +
            "00:00:02,500 --> 00:00:04,000\n" +
            "\u200Fجمله دوم\n" +
            "\n"
        assertEquals(expected, srt)
        assertTrue(srt.contains("\u200F"))
    }

    @Test
    fun srtBuild_skipsInvalidAndRenumbers() {
        val timings = listOf(
            CueTiming(0, 0, 0, 0, "صفر", emptyList()),
            CueTiming(500, 1500, 500, 1000, "معتبر", emptyList()),
            CueTiming(2000, 3000, 2000, 1000, "   ", emptyList()),
            CueTiming(4000, 5500, 4000, 1500, "دومی", emptyList()),
        )
        val srt = SrtBuilder.build(timings)
        assertTrue(srt.startsWith("1\n00:00:00,500 --> 00:00:01,500\n\u200Fمعتبر\n\n2\n"))
        assertFalse(srt.contains("00:00:00,000 --> 00:00:00,000"))
        assertFalse(srt.contains("00:00:02,000 -->"))
        assertTrue(srt.contains("2\n00:00:04,000 --> 00:00:05,500\n\u200Fدومی"))
        assertEquals(2, Regex("""^\d+$""", RegexOption.MULTILINE).findAll(srt).count())
    }

    @Test
    fun srtFileName_replacesMp4Extension() {
        assertEquals("PixelStudio_20261222_183000_9x16.srt", SrtBuilder.srtFileName("PixelStudio_20261222_183000_9x16.mp4"))
        assertEquals("clip.srt", SrtBuilder.srtFileName("clip"))
        assertEquals("CLIP.srt", SrtBuilder.srtFileName("CLIP.MP4"))
    }
}
