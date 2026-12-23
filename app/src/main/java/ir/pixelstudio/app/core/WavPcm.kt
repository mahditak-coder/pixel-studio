package ir.pixelstudio.app.core

/** Mono 16-bit PCM audio decoded from a WAV file, with a duration derived from the real data. */
class WavAudio(
    val sampleRate: Int,
    val channels: Int,
    val samples: ShortArray,
) {
    val durationMs: Int
        get() = if (sampleRate <= 0 || samples.isEmpty()) 0
        else ((samples.size.toLong() * 1000L) / sampleRate).toInt()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WavAudio) return false
        return sampleRate == other.sampleRate && channels == other.channels && samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var r = sampleRate
        r = 31 * r + channels
        r = 31 * r + samples.contentHashCode()
        return r
    }
}

/** Minimal RIFF/WAVE reader. Accepts PCM 16-bit mono or stereo (TTS output). Returns null otherwise. */
object WavPcm {
    fun parse(bytes: ByteArray): WavAudio? {
        if (bytes.size < 44) return null
        if (ascii(bytes, 0, 4) != "RIFF" || ascii(bytes, 8, 4) != "WAVE") return null
        var audioFormat = 0
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataSize = 0
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = ascii(bytes, pos, 4)
            val size = readIntLe(bytes, pos + 4)
            val body = pos + 8
            if (size < 0) return null
            if (id == "fmt " && size >= 16 && body + 16 <= bytes.size) {
                audioFormat = readShortLe(bytes, body).toInt() and 0xFFFF
                channels = readShortLe(bytes, body + 2).toInt() and 0xFFFF
                sampleRate = readIntLe(bytes, body + 4)
                bitsPerSample = readShortLe(bytes, body + 14).toInt() and 0xFFFF
            } else if (id == "data") {
                dataOffset = body
                dataSize = minOf(size, bytes.size - body)
                break
            }
            pos = body + size + (size and 1)
        }
        if (audioFormat != 1 || bitsPerSample != 16) return null
        if (channels !in 1..2 || sampleRate <= 0 || dataOffset < 0 || dataSize < 2) return null
        val frameBytes = 2 * channels
        val frames = dataSize / frameBytes
        if (frames <= 0) return null
        val samples = ShortArray(frames)
        for (i in 0 until frames) {
            if (channels == 1) {
                samples[i] = readShortLe(bytes, dataOffset + i * 2)
            } else {
                val left = readShortLe(bytes, dataOffset + i * 4).toInt()
                val right = readShortLe(bytes, dataOffset + i * 4 + 2).toInt()
                samples[i] = ((left + right) / 2).toShort()
            }
        }
        return WavAudio(sampleRate, channels, samples)
    }

    /**
     * Converts normalized float samples in [-1, 1] to mono 16-bit PCM.
     * Scaling matches sherpa-onnx's WAV writer: truncate sample * 32767 and clamp to [-32768, 32767].
     */
    fun pcm16(samples: FloatArray): ShortArray {
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val v = (samples[i] * 32767.0f).toInt().coerceIn(-32768, 32767)
            out[i] = v.toShort()
        }
        return out
    }

    /** Encodes mono 16-bit PCM audio as a RIFF/WAVE file (44-byte header + data). */
    fun encode(audio: WavAudio): ByteArray {
        require(audio.channels == 1) { "Only mono WAV is supported." }
        require(audio.sampleRate > 0) { "Sample rate must be positive." }
        val dataSize = audio.samples.size * 2
        val out = ByteArray(44 + dataSize)
        fun ascii(off: Int, s: String) {
            for (i in s.indices) out[off + i] = s[i].code.toByte()
        }
        fun intLe(off: Int, v: Int) {
            out[off] = (v and 0xFF).toByte()
            out[off + 1] = ((v ushr 8) and 0xFF).toByte()
            out[off + 2] = ((v ushr 16) and 0xFF).toByte()
            out[off + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        fun shortLe(off: Int, v: Int) {
            out[off] = (v and 0xFF).toByte()
            out[off + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        ascii(0, "RIFF")
        intLe(4, 36 + dataSize)
        ascii(8, "WAVE")
        ascii(12, "fmt ")
        intLe(16, 16)
        shortLe(20, 1)
        shortLe(22, 1)
        intLe(24, audio.sampleRate)
        intLe(28, audio.sampleRate * 2)
        shortLe(32, 2)
        shortLe(34, 16)
        ascii(36, "data")
        intLe(40, dataSize)
        for (i in audio.samples.indices) {
            val s = audio.samples[i].toInt()
            out[44 + i * 2] = (s and 0xFF).toByte()
            out[45 + i * 2] = ((s ushr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun ascii(b: ByteArray, off: Int, len: Int): String {
        val sb = StringBuilder(len)
        for (i in 0 until len) sb.append((b[off + i].toInt() and 0xFF).toChar())
        return sb.toString()
    }

    private fun readShortLe(b: ByteArray, off: Int): Short {
        val lo = b[off].toInt() and 0xFF
        val hi = b[off + 1].toInt()
        return ((hi shl 8) or lo).toShort()
    }

    private fun readIntLe(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
