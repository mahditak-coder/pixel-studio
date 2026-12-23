package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class AudioPipelineTest {

    private fun peak(samples: ShortArray): Int = samples.fold(0) { acc, v -> max(acc, abs(v.toInt())) }

    @Test
    fun loudness_silenceIsAtFloor() {
        val lufs = Loudness.integratedLufs(ShortArray(4800), 48000)
        assertTrue("silence should be at or below floor, was $lufs", lufs <= Loudness.SILENCE_LUFS + 0.01)
    }

    @Test
    fun loudness_toneIsMeasuredAndNormalizeReachesTarget() {
        val rate = 48000
        val tone = ShortArray(rate * 2) { i ->
            (kotlin.math.sin(2.0 * Math.PI * 440.0 * i / rate) * 3000.0).toInt().toShort()
        }
        val before = Loudness.integratedLufs(tone, rate)
        assertTrue("expected measurable loudness, was $before", before > Loudness.SILENCE_LUFS)
        assertTrue("quiet tone should be far below target, was $before", before < Loudness.TARGET_LUFS - 5.0)
        val normalized = Loudness.normalize(tone, rate)
        val after = Loudness.integratedLufs(normalized, rate)
        assertTrue("normalized loudness $after should be near ${Loudness.TARGET_LUFS}", abs(after - Loudness.TARGET_LUFS) < 1.5)
    }

    @Test
    fun renderMusic_isDeterministicAndNonSilent() {
        val a = MusicSfx.renderMusic(2000, seed = 7, level = 0.5, style = VideoStyle.PIXEL_ART)
        val b = MusicSfx.renderMusic(2000, seed = 7, level = 0.5, style = VideoStyle.PIXEL_ART)
        assertEquals(2 * MusicSfx.SAMPLE_RATE, a.size)
        assertTrue(a.contentEquals(b))
        assertTrue(peak(a) > 100)
    }

    @Test
    fun renderMusic_levelScalesAmplitude() {
        val quiet = MusicSfx.renderMusic(1000, level = 0.2)
        val loud = MusicSfx.renderMusic(1000, level = 0.8)
        assertTrue(peak(loud) > peak(quiet))
        val silent = MusicSfx.renderMusic(1000, level = 0.0)
        assertEquals(0, peak(silent))
    }

    @Test
    fun renderMusic_zeroDurationIsEmpty() {
        assertEquals(0, MusicSfx.renderMusic(0).size)
        assertEquals(0, MusicSfx.renderMusic(-5).size)
    }

    @Test
    fun renderMusic_stylesDiffer() {
        val pixel = MusicSfx.renderMusic(2000, seed = 7, level = 0.5, style = VideoStyle.PIXEL_ART)
        val motion = MusicSfx.renderMusic(2000, seed = 7, level = 0.5, style = VideoStyle.MOTION_GRAPHICS)
        assertEquals(pixel.size, motion.size)
        assertFalse("pixel and motion music should not be identical", pixel.contentEquals(motion))
        assertTrue(peak(motion) > 100)
    }

    @Test
    fun renderSfx_hasExpectedKindsAndDurations() {
        val rate = MusicSfx.SAMPLE_RATE
        val start = MusicSfx.renderSfx("start", rate)
        val end = MusicSfx.renderSfx("end", rate)
        val scene = MusicSfx.renderSfx("scene", rate)
        assertEquals((0.18 * rate).toInt(), start.size)
        assertEquals((0.42 * rate).toInt(), end.size)
        assertTrue(start.size < end.size)
        assertTrue(peak(start) > 0)
        assertTrue(peak(end) > 0)
        assertTrue(peak(scene) > 0)
        for (style in VideoStyle.entries) {
            assertTrue(peak(MusicSfx.renderSfx("start", rate, style)) > 0)
            assertTrue(peak(MusicSfx.renderSfx("end", rate, style)) > 0)
        }
    }

    @Test
    fun renderSfx_isDeterministic() {
        val a = MusicSfx.renderSfx("start")
        val b = MusicSfx.renderSfx("start")
        assertTrue(a.contentEquals(b))
    }

    @Test
    fun mixdown_bothDisabledIsSilentEmpty() {
        val out = AudioMixdown.build(3000, musicEnabled = false, sfxEnabled = false, musicVolume = 0.5f)
        assertTrue(out.all { it == 0.toShort() })
    }

    @Test
    fun mixdown_lengthMatchesDuration() {
        val out = AudioMixdown.build(3000, musicEnabled = true, sfxEnabled = true, musicVolume = 0.2f)
        assertEquals(3 * MusicSfx.SAMPLE_RATE, out.size)
    }

    @Test
    fun mixdown_musicOnlyIsNonSilentAndReachesTarget() {
        val out = AudioMixdown.build(4000, musicEnabled = true, sfxEnabled = false, musicVolume = 0.3f)
        assertEquals(4 * MusicSfx.SAMPLE_RATE, out.size)
        assertTrue(peak(out) > 0)
        val lufs = Loudness.integratedLufs(out, MusicSfx.SAMPLE_RATE)
        assertTrue("music only should be normalized near -14 LUFS, was $lufs", abs(lufs - Loudness.TARGET_LUFS) < 1.5)
    }

    @Test
    fun mixdown_sfxOnlyIsNonSilent() {
        val out = AudioMixdown.build(3000, musicEnabled = false, sfxEnabled = true, musicVolume = 0.0f)
        assertEquals(3 * MusicSfx.SAMPLE_RATE, out.size)
        assertTrue(peak(out) > 0)
    }

    @Test
    fun mixdown_sceneStartsAddSfxWithoutChangingLength() {
        val base = AudioMixdown.build(5000, musicEnabled = false, sfxEnabled = true, musicVolume = 0.0f, normalize = false)
        val withScenes = AudioMixdown.build(
            5000, musicEnabled = false, sfxEnabled = true, musicVolume = 0.0f, normalize = false,
            sceneStartsMs = listOf(1000, 2500, 4000),
        )
        assertEquals(base.size, withScenes.size)
        assertFalse(base.contentEquals(withScenes))
        assertTrue(peak(withScenes) > 0)
    }

    @Test
    fun mixdown_motionStyleDiffersFromPixelStyle() {
        val pixel = AudioMixdown.build(3000, true, true, 0.25f, style = VideoStyle.PIXEL_ART)
        val motion = AudioMixdown.build(3000, true, true, 0.25f, style = VideoStyle.MOTION_GRAPHICS)
        assertEquals(pixel.size, motion.size)
        assertFalse(pixel.contentEquals(motion))
    }

    @Test
    fun musicOptions_defaults() {
        val o = MusicOptions()
        assertTrue(o.enabled)
        assertTrue(o.sfxEnabled)
        assertEquals(0.20f, o.volume, 0.0001f)
        assertEquals(VideoStyle.PIXEL_ART, o.style)
    }
}
