package ir.pixelstudio.app.core

import kotlin.math.roundToInt

/** One sentence audio clip placed at [startMs] on the video timeline. */
data class PcmClip(val startMs: Int, val audio: WavAudio)

/**
 * Places the sentence WAVs on one synchronized mono 16-bit PCM buffer.
 * Clips are resampled to one rate, summed (clamped), and trimmed at the video end.
 */
object PcmMixer {
    const val DEFAULT_SAMPLE_RATE = 44100

    fun resample(audio: WavAudio, targetSampleRate: Int): ShortArray {
        if (targetSampleRate <= 0) return ShortArray(0)
        if (audio.sampleRate == targetSampleRate) return audio.samples
        if (audio.samples.isEmpty() || audio.sampleRate <= 0) return ShortArray(0)
        val outLen = ((audio.samples.size.toLong() * targetSampleRate) / audio.sampleRate)
            .toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        val ratio = audio.sampleRate.toDouble() / targetSampleRate.toDouble()
        val last = audio.samples.size - 1
        for (i in 0 until outLen) {
            val src = i * ratio
            val i0 = src.toInt().coerceIn(0, last)
            val i1 = minOf(i0 + 1, last)
            val frac = src - i0
            val v = audio.samples[i0] * (1.0 - frac) + audio.samples[i1] * frac
            out[i] = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun mix(
        clips: List<PcmClip>,
        totalDurationMs: Int,
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
    ): ShortArray {
        if (totalDurationMs <= 0 || sampleRate <= 0) return ShortArray(0)
        val totalSamples = ((totalDurationMs.toLong() * sampleRate) / 1000L).toInt()
        val acc = IntArray(totalSamples)
        for (clip in clips) {
            if (clip.startMs < 0 || clip.startMs >= totalDurationMs) continue
            val pcm = resample(clip.audio, sampleRate)
            val offset = ((clip.startMs.toLong() * sampleRate) / 1000L).toInt()
            if (offset >= totalSamples) continue
            val limit = minOf(totalSamples - offset, pcm.size)
            for (i in 0 until limit) {
                acc[offset + i] += pcm[i].toInt()
            }
        }
        val out = ShortArray(totalSamples)
        for (i in out.indices) {
            out[i] = acc[i].coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun toPcm16Le(samples: ShortArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }
}
