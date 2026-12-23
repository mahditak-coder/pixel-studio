package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class AudioPipelineTest {

    private fun sine(freq: Double, amplitude: Double, durationMs: Int, rate: Int = 48000): ShortArray {
        val n = (durationMs.toLong() * rate / 1000L).toInt()
        return ShortArray(n) { i ->
            (sin(2.0 * PI * freq * i / rate) * amplitude * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    @Test
    fun loudness_997HzSineAtMinus20dBFS_isAboutMinus23LUFS() {
        // BS.1770: a 0 dBFS 997 Hz sine in one channel reads about -3.01 LUFS.
        val samples = sine(997.0, 0.1, 3000) // 0.1 amplitude = -20 dBFS
        val lufs = Loudness.integratedLufs(samples, 48000)
        assertEquals(-23.0, lufs, 0.35)
        assertTrue(Loudness.integratedLufs(ShortArray(4800), 48000) <= Loudness.SILENCE_LUFS + 0.01)
    }

    @Test
    fun loudness_normalizeBringsToneToTargetAndAvoidsClipping() {
        val quiet = sine(997.0, 0.05, 3000)
        val out = Loudness.normalize(quiet, 48000, -14.0)
        val lufs = Loudness.integratedLufs(out, 48000)
        assertEquals(-14.0, lufs, 0.4)
        val peak = out.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue(peak <= 32767)
        // Very loud input cannot exceed full scale.
        val loud = sine(997.0, 1.0, 1000)
        val limited = Loudness.normalize(loud, 48000, -14.0)
        assertTrue(limited.maxOf { kotlin.math.abs(it.toInt()) } <= 32767)
    }

    @Test
    fun music_isDeterministicAndAudible() {
        val a = MusicSfx.renderMusic(3000, 44100, seed = 7, level = 1.0)
        val b = MusicSfx.renderMusic(3000, 44100, seed = 7, level = 1.0)
        assertEquals(3000 * 44100 / 1000, a.size)
        assertTrue(a.contentEquals(b))
        val peak = a.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("music should be audible, peak=$peak", peak > 2000)
        assertTrue(peak <= 32767)
        val c = MusicSfx.renderMusic(1000, 44100, seed = 7, level = 0.2)
        assertTrue("lower level gives quieter output", c.maxOf { kotlin.math.abs(it.toInt()) } < peak)
        assertTrue(MusicSfx.renderMusic(0, 44100).isEmpty())
    }

    @Test
    fun sfx_cuesAreShortAndAudible() {
        val start = MusicSfx.renderSfx("start", 44100)
        val end = MusicSfx.renderSfx("end", 44100)
        assertTrue(start.isNotEmpty() && end.size > start.size)
        assertTrue(start.maxOf { kotlin.math.abs(it.toInt()) } > 1000)
        assertTrue(end.maxOf { kotlin.math.abs(it.toInt()) } > 1000)
    }

    @Test
    fun ducking_lowersMusicUnderNarrationAndRecoversAfter() {
        val rate = 1000
        val narration = WavAudio(rate, 1, ShortArray(500) { 5000 })
        // Clip from 500ms to 1000ms, total 2000ms.
        val clips = listOf(PcmClip(500, narration))
        val env = AudioProduction.duckEnvelope(clips, 2000, rate, duckLevel = 0.35, rampMs = 60)
        assertEquals(2000, env.size)
        assertTrue("before speech music is full", env[100] > 0.95)
        assertTrue("during speech music is ducked", env[750] in 0.3..0.45)
        assertTrue("ramp is smooth, not a hard jump", env[480] in 0.36..0.99)
        assertTrue("after speech music recovers", env[1800] > 0.95)
        val music = ShortArray(2000) { 10000 }
        val ducked = AudioProduction.applyDuck(music, env)
        assertTrue(ducked[750] < ducked[100])
    }

    @Test
    fun mixdown_reachesMinus14LufsAndRespectsSilentMode() {
        val rate = MusicSfx.SAMPLE_RATE
        val totalMs = 4000
        val totalSamples = (totalMs.toLong() * rate / 1000L).toInt()
        val narration = WavAudio(rate, 1, sine(440.0, 0.15, 1500, rate))
        val clips = listOf(PcmClip(200, narration))
        val timings = listOf(CueTiming(200, 1700, 200, 1500, "متن", emptyList()))
        val mixed = AudioMixdown.build(
            clips = clips,
            timings = timings,
            totalMs = totalMs,
            musicEnabled = true,
            sfxEnabled = true,
            musicVolume = 0.2f,
        )
        assertEquals(totalSamples, mixed.size)
        val lufs = Loudness.integratedLufs(mixed, rate)
        assertEquals(-14.0, lufs, 0.8)
        // No music and no SFX means silence between clips, so narration-only mix has quiet gaps.
        val voiceOnly = AudioMixdown.build(clips, timings, totalMs, musicEnabled = false, sfxEnabled = false, musicVolume = 0f)
        val speechPeak = voiceOnly.copyOfRange((0.4 * rate).toInt(), (1.0 * rate).toInt()).maxOf { kotlin.math.abs(it.toInt()) }
        val gapPeak = voiceOnly.copyOfRange((2.0 * rate).toInt(), (3.0 * rate).toInt()).maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("voice must be audible", speechPeak > 1000)
        assertEquals("gap must be silent when music and sfx are off", 0, gapPeak)
    }

    @Test
    fun mixdown_silentInputStaysSilent() {
        val out = AudioMixdown.build(emptyList(), emptyList(), 1000, musicEnabled = false, sfxEnabled = false, musicVolume = 0f)
        assertTrue(out.all { it == 0.toShort() })
    }

    @Test
    fun estimatedSpeechTimingsUseRealDurationsForSubtitlesAfterAudioFailure() {
        val cues = listOf(NarrationCue(0.0, "زیر زمین سنگ مذاب جمع می‌شود."))
        val timings = NarrationTiming.estimateTimings(cues, 10, 1.0f)
        assertEquals(1, timings.size)
        assertTrue(timings[0].words.isNotEmpty())
        assertTrue(timings[0].endMs > timings[0].startMs)
    }
}
