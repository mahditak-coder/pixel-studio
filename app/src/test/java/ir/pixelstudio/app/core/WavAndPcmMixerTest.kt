package ir.pixelstudio.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class WavAndPcmMixerTest {

    private fun wavBytes(samples: ShortArray, sampleRate: Int, channels: Int = 1): ByteArray {
        val dataSize = samples.size * 2
        val out = ByteArrayOutputStream()
        fun ascii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun intLe(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun shortLe(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }
        ascii("RIFF")
        intLe(36 + dataSize)
        ascii("WAVE")
        ascii("fmt ")
        intLe(16)
        shortLe(1) // PCM
        shortLe(channels)
        intLe(sampleRate)
        intLe(sampleRate * channels * 2)
        shortLe(channels * 2)
        shortLe(16)
        ascii("data")
        intLe(dataSize)
        for (s in samples) shortLe(s.toInt())
        return out.toByteArray()
    }

    @Test
    fun wavParse_readsMono16BitAndRealDuration() {
        val samples = shortArrayOf(0, 1000, -1000, 32767)
        val wav = WavPcm.parse(wavBytes(samples, 2000))
        assertNotNull(wav)
        wav!!
        assertEquals(2000, wav.sampleRate)
        assertEquals(1, wav.channels)
        assertArrayEquals(samples, wav.samples)
        assertEquals(2, wav.durationMs) // 4 samples at 2000 Hz = 2 ms
    }

    @Test
    fun wavParse_stereoIsAveragedToMono() {
        val interleaved = shortArrayOf(100, 300, -100, 100)
        val wav = WavPcm.parse(wavBytes(interleaved, 44100, channels = 2))
        assertNotNull(wav)
        assertEquals(2, wav!!.channels)
        assertEquals(2, wav.samples.size)
        assertEquals(200.toShort(), wav.samples[0])
        assertEquals(0.toShort(), wav.samples[1])
    }

    @Test
    fun wavParse_rejectsInvalidData() {
        assertNull(WavPcm.parse(ByteArray(0)))
        assertNull(WavPcm.parse("not a wav file at all, just some random bytes here!".toByteArray()))
        val eightBit = wavBytes(shortArrayOf(1, 2, 3), 8000)
        // Change bits per sample (offset 34) from 16 to 8.
        eightBit[34] = 8
        assertNull(WavPcm.parse(eightBit))
        val truncated = wavBytes(shortArrayOf(), 8000)
        assertNull(WavPcm.parse(truncated))
    }

    // --- PcmMixer ---

    @Test
    fun resample_doublesSampleCountWhenRateDoubles() {
        val audio = WavAudio(1000, 1, shortArrayOf(0, 1000, 2000, 3000))
        val out = PcmMixer.resample(audio, 2000)
        assertEquals(8, out.size)
        assertEquals(0.toShort(), out[0])
        assertEquals(3000.toShort(), out[7])
    }

    @Test
    fun resample_sameRateReturnsSameSamples() {
        val audio = WavAudio(44100, 1, shortArrayOf(1, 2, 3))
        assertArrayEquals(audio.samples, PcmMixer.resample(audio, 44100))
    }

    @Test
    fun mix_placesClipsAtTheirOwnStartTimes() {
        val a = WavAudio(1000, 1, shortArrayOf(1000, 1000, 1000, 1000))
        val b = WavAudio(1000, 1, shortArrayOf(2000, 2000, 2000, 2000))
        val mixed = PcmMixer.mix(listOf(PcmClip(0, a), PcmClip(10, b)), totalDurationMs = 50, sampleRate = 1000)
        assertEquals(50, mixed.size)
        assertEquals(1000.toShort(), mixed[0])
        assertEquals(1000.toShort(), mixed[3])
        assertEquals(0.toShort(), mixed[4])
        assertEquals(0.toShort(), mixed[9])
        assertEquals(2000.toShort(), mixed[10])
        assertEquals(2000.toShort(), mixed[13])
        assertEquals(0.toShort(), mixed[14])
    }

    @Test
    fun mix_trimsClipAtVideoEnd() {
        val a = WavAudio(1000, 1, shortArrayOf(500, 600, 700, 800))
        val mixed = PcmMixer.mix(listOf(PcmClip(40, a)), totalDurationMs = 42, sampleRate = 1000)
        assertEquals(42, mixed.size)
        assertEquals(500.toShort(), mixed[40])
        assertEquals(600.toShort(), mixed[41])
    }

    @Test
    fun mix_sumsOverlappingClipsAndClamps() {
        val loud = WavAudio(1000, 1, shortArrayOf(30000, 30000, 30000))
        val mixed = PcmMixer.mix(listOf(PcmClip(0, loud), PcmClip(0, loud)), totalDurationMs = 3, sampleRate = 1000)
        assertEquals(Short.MAX_VALUE, mixed[0])
        assertEquals(Short.MAX_VALUE, mixed[2])
    }

    @Test
    fun mix_ignoresClipsOutsideVideo() {
        val a = WavAudio(1000, 1, shortArrayOf(1, 2, 3))
        val mixed = PcmMixer.mix(listOf(PcmClip(-10, a), PcmClip(100, a)), totalDurationMs = 10, sampleRate = 1000)
        assertTrue(mixed.all { it == 0.toShort() })
    }

    @Test
    fun mix_resamplesClipToTargetRate() {
        val a = WavAudio(1000, 1, shortArrayOf(100, 100))
        val mixed = PcmMixer.mix(listOf(PcmClip(0, a)), totalDurationMs = 4, sampleRate = 2000)
        assertEquals(8, mixed.size)
        // 2 samples at 1000Hz become 4 samples at 2000Hz starting at 0.
        assertEquals(100.toShort(), mixed[0])
        assertEquals(100.toShort(), mixed[3])
        assertEquals(0.toShort(), mixed[4])
    }

    @Test
    fun toPcm16Le_writesLittleEndian() {
        val bytes = PcmMixer.toPcm16Le(shortArrayOf(258, -1))
        assertArrayEquals(byteArrayOf(0x02, 0x01, 0xFF.toByte(), 0xFF.toByte()), bytes)
    }
}
