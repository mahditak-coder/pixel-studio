package ir.pixelstudio.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Unit tests for the WAV encoder and float-to-PCM16 conversion used by the neural voice. */
class WavPcmEncodeTest {
    @Test
    fun pcm16_truncatesAndClampsLikeSherpaWavWriter() {
        val input = floatArrayOf(0f, 1f, -1f, 0.5f, 2f, -2f, 0.25f, -0.25f)
        val expected = shortArrayOf(0, 32767, -32767, 16383, 32767, -32768, 8191, -8191)
        assertArrayEquals(expected, WavPcm.pcm16(input))
        assertArrayEquals(ShortArray(0), WavPcm.pcm16(FloatArray(0)))
    }

    @Test
    fun encode_writes44ByteHeaderAndRoundTripsThroughParse() {
        val samples = shortArrayOf(0, 1, -1, 12345, -12345, 32767, -32768)
        val wav = WavAudio(sampleRate = 22_050, channels = 1, samples = samples)
        val bytes = WavPcm.encode(wav)
        assertEquals(44 + samples.size * 2, bytes.size)
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(bytes, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(bytes, 36, 4, Charsets.US_ASCII))
        // RIFF chunk size = 36 + data size.
        val riffSize = (bytes[4].toInt() and 0xFF) or
            ((bytes[5].toInt() and 0xFF) shl 8) or
            ((bytes[6].toInt() and 0xFF) shl 16) or
            ((bytes[7].toInt() and 0xFF) shl 24)
        assertEquals(36 + samples.size * 2, riffSize)
        // Sample rate at offset 24, little endian.
        val rate = (bytes[24].toInt() and 0xFF) or
            ((bytes[25].toInt() and 0xFF) shl 8) or
            ((bytes[26].toInt() and 0xFF) shl 16) or
            ((bytes[27].toInt() and 0xFF) shl 24)
        assertEquals(22_050, rate)
        // Byte rate = sampleRate * channels * bytes per sample.
        val byteRate = (bytes[28].toInt() and 0xFF) or
            ((bytes[29].toInt() and 0xFF) shl 8) or
            ((bytes[30].toInt() and 0xFF) shl 16) or
            ((bytes[31].toInt() and 0xFF) shl 24)
        assertEquals(22_050 * 2, byteRate)

        val parsed = WavPcm.parse(bytes)
        assertNotNull(parsed)
        parsed!!
        assertEquals(22_050, parsed.sampleRate)
        assertEquals(1, parsed.channels)
        assertArrayEquals(samples, parsed.samples)
        assertEquals(wav, parsed)
    }

    @Test
    fun encode_rejectsStereoAndInvalidRate() {
        val stereo = WavAudio(22_050, 2, shortArrayOf(1, 2))
        val badRate = WavAudio(0, 1, shortArrayOf(1, 2))
        var threw = 0
        try {
            WavPcm.encode(stereo)
        } catch (_: IllegalArgumentException) {
            threw++
        }
        try {
            WavPcm.encode(badRate)
        } catch (_: IllegalArgumentException) {
            threw++
        }
        assertEquals(2, threw)
    }

    @Test
    fun encode_emptySamplesStillProducesValidHeader() {
        val bytes = WavPcm.encode(WavAudio(22_050, 1, ShortArray(0)))
        assertEquals(44, bytes.size)
        assertEquals(null, WavPcm.parse(bytes))
    }
}
