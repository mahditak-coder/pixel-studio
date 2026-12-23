package ir.pixelstudio.app.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * ITU-R BS.1770 integrated loudness (LUFS) for mono 16-bit samples.
 * K-weighting (high-shelf pre-filter + RLB high-pass), 400 ms blocks with 75% overlap,
 * absolute gate -70 LUFS and relative gate -10 LU. Pure Kotlin, JVM tested.
 */
object Loudness {
    const val TARGET_LUFS = -14.0
    const val SILENCE_LUFS = -70.0

    private data class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        fun processShort(samples: ShortArray): DoubleArray =
            process(samples.map { it.toDouble() / 32768.0 }.toDoubleArray())

        fun process(input: DoubleArray): DoubleArray {
            val out = DoubleArray(input.size)
            var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
            for (i in input.indices) {
                val x0 = input[i]
                val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                out[i] = y0
                x2 = x1; x1 = x0; y2 = y1; y1 = y0
            }
            return out
        }
    }

    private fun preFilter(sampleRate: Int): Biquad {
        val f0 = 1681.974450955533
        val g = 3.999843853973347
        val q = 0.7071752369554196
        val k = kotlin.math.tan(PI * f0 / sampleRate)
        val vh = 10.0.pow(g / 20.0)
        val vb = vh.pow(0.4996667741545416)
        val a0 = 1.0 + k / q + k * k
        return Biquad(
            (vh + vb * k / q + k * k) / a0,
            2.0 * (k * k - vh) / a0,
            (vh - vb * k / q + k * k) / a0,
            2.0 * (k * k - 1.0) / a0,
            (1.0 - k / q + k * k) / a0,
        )
    }

    private fun rlbFilter(sampleRate: Int): Biquad {
        val f0 = 38.13547087602444
        val q = 0.5003270373238773
        val k = kotlin.math.tan(PI * f0 / sampleRate)
        val a0 = 1.0 + k / q + k * k
        return Biquad(
            1.0 / a0,
            -2.0 / a0,
            1.0 / a0,
            2.0 * (k * k - 1.0) / a0,
            (1.0 - k / q + k * k) / a0,
        )
    }

    /** Integrated loudness in LUFS of a mono clip. Returns [SILENCE_LUFS] for silence. */
    fun integratedLufs(samples: ShortArray, sampleRate: Int): Double {
        if (samples.isEmpty() || sampleRate <= 0) return SILENCE_LUFS
        val filtered = rlbFilter(sampleRate).process(preFilter(sampleRate).processShort(samples))
        val block = (sampleRate * 0.4).roundToInt().coerceAtLeast(1)
        val hop = (sampleRate * 0.1).roundToInt().coerceAtLeast(1)
        if (filtered.size < block) {
            val mean = filtered.sumOf { it * it } / filtered.size
            return if (mean <= 0.0) SILENCE_LUFS else -0.691 + 10.0 * log10(mean)
        }
        val blockPowers = ArrayList<Double>()
        var start = 0
        while (start + block <= filtered.size) {
            var sum = 0.0
            for (i in start until start + block) sum += filtered[i] * filtered[i]
            blockPowers += sum / block
            start += hop
        }
        val absGate = 10.0.pow((-70.0 + 0.691) / 10.0)
        val aboveAbs = blockPowers.filter { it > absGate }
        if (aboveAbs.isEmpty()) return SILENCE_LUFS
        val ungatedLufs = -0.691 + 10.0 * log10(aboveAbs.average())
        val relGate = 10.0.pow((ungatedLufs - 10.0 + 0.691) / 10.0)
        val gated = aboveAbs.filter { it > relGate }
        if (gated.isEmpty()) return ungatedLufs
        return -0.691 + 10.0 * log10(gated.average())
    }

    /**
     * Scales mono samples to [targetLufs] and limits the peak below full scale.
     * Silent or very short clips are returned unchanged.
     */
    fun normalize(samples: ShortArray, sampleRate: Int, targetLufs: Double = TARGET_LUFS): ShortArray {
        if (samples.isEmpty()) return samples
        val lufs = integratedLufs(samples, sampleRate)
        if (lufs <= SILENCE_LUFS + 0.1) return samples
        var gain = 10.0.pow((targetLufs - lufs) / 20.0)
        var peak = 0
        for (s in samples) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        if (peak > 0) {
            val maxGain = (0.97 * 32767.0) / peak
            if (gain > maxGain) gain = maxGain
        }
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            out[i] = (samples[i] * gain).roundToInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }
}

/** Options controlling the music and SFX mixed under the picture. */
data class MusicOptions(
    val enabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val volume: Float = 0.20f,
    val seed: Int = 7,
    val style: VideoStyle = VideoStyle.PIXEL_ART,
)

/**
 * Original music and sound effects generated on the phone. No samples, no assets,
 * no third-party audio, no speech. Deterministic for a given duration and seed.
 * - PIXEL_ART: fast 8-bit chiptune.
 * - MOTION_GRAPHICS: smooth pad chords with a slow arpeggio.
 */
object MusicSfx {
    const val SAMPLE_RATE = 44100
    private val chordRoots = intArrayOf(57, 53, 60, 55) // A3, F3, C4, G3 (MIDI)
    private val chordMinor = booleanArrayOf(true, false, true, false)
    private val motionRoots = intArrayOf(48, 55, 57, 53) // C3, G3, A3, F3 (MIDI)
    private val motionMinor = booleanArrayOf(false, false, true, false)

    private fun midiToFreq(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun square(phase: Double, duty: Double = 0.5): Double = if ((phase - floor(phase)) < duty) 1.0 else -1.0
    private fun triangle(phase: Double): Double {
        val p = phase - floor(phase)
        return 4.0 * abs(p - 0.5) - 1.0
    }
    private fun softSine(phase: Double): Double = sin(2.0 * PI * phase)
    private fun softTri(phase: Double): Double {
        val p = phase - floor(phase)
        return 4.0 * abs(p - 0.5) - 1.0
    }

    /** Generates a mono music bed (0.0..1.0 scale) for the whole video in the given style. */
    fun renderMusic(
        totalDurationMs: Int,
        sampleRate: Int = SAMPLE_RATE,
        seed: Int = 7,
        level: Double = 0.5,
        style: VideoStyle = VideoStyle.PIXEL_ART,
    ): ShortArray {
        if (totalDurationMs <= 0) return ShortArray(0)
        val raw = when (style) {
            VideoStyle.PIXEL_ART -> renderPixelMusic(totalDurationMs, sampleRate, seed)
            VideoStyle.MOTION_GRAPHICS -> renderMotionMusic(totalDurationMs, sampleRate)
        }
        val scale = level.coerceIn(0.0, 1.0)
        return ShortArray(raw.size) { i -> (raw[i] * scale * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort() }
    }

    private fun renderPixelMusic(totalDurationMs: Int, sampleRate: Int, seed: Int): DoubleArray {
        val total = ((totalDurationMs.toLong() * sampleRate) / 1000L).toInt()
        val out = DoubleArray(total)
        val bpm = 112.0
        val beat = 60.0 / bpm
        val step = beat / 2.0 // eighth notes
        val bar = beat * 4.0
        var noteIndex = 0
        var t = 0.0
        while (t < totalDurationMs / 1000.0) {
            val barIndex = (t / bar).toInt()
            val root = chordRoots[barIndex % chordRoots.size]
            val minor = chordMinor[barIndex % chordMinor.size]
            val third = if (minor) 3 else 4
            val stepInBar = ((t - barIndex * bar) / step).roundToInt()
            val startSample = (t * sampleRate).toInt().coerceIn(0, total)
            val lenSeconds = step * 0.92
            val lenSamples = (lenSeconds * sampleRate).toInt().coerceAtMost(total - startSample)
            val pattern = intArrayOf(0, third, 7, third, 12, 7, third, 7)
            val offset = if (minor) 0 else 12
            val semitone = root + offset - 12 + pattern[stepInBar % pattern.size]
            val freq = midiToFreq(semitone)
            val vol = if (stepInBar % 2 == 0) 0.16 else 0.11
            for (i in 0 until lenSamples) {
                val ts = i.toDouble() / sampleRate
                val env = when {
                    ts < 0.008 -> ts / 0.008
                    ts > lenSeconds - 0.04 -> (lenSeconds - ts) / 0.04
                    else -> 1.0
                }.coerceIn(0.0, 1.0)
                out[startSample + i] += square(freq * ts, if (stepInBar % 4 == 2) 0.25 else 0.5) * vol * env
            }
            // Bass note on each beat.
            if (stepInBar % 2 == 0) {
                val bassFreq = midiToFreq(root - 24)
                val bassLen = (beat * 0.9 * sampleRate).toInt().coerceAtMost(total - startSample)
                for (i in 0 until bassLen) {
                    val ts = i.toDouble() / sampleRate
                    val env = if (ts < 0.01) ts / 0.01 else ((beat * 0.9 - ts) / 0.05).coerceIn(0.0, 1.0)
                    out[startSample + i] += triangle(bassFreq * ts) * 0.22 * env
                }
            }
            // Noise hat on off-beats.
            if (stepInBar % 2 == 1) {
                val hatLen = (0.035 * sampleRate).toInt().coerceAtMost(total - startSample)
                for (i in 0 until hatLen) {
                    val noise = PseudoNoise.next(seed * 31 + noteIndex * 17 + i)
                    val env = 1.0 - i.toDouble() / hatLen
                    out[startSample + i] += noise * 0.06 * env
                }
            }
            t += step
            noteIndex++
        }
        return out
    }

    private fun renderMotionMusic(totalDurationMs: Int, sampleRate: Int): DoubleArray {
        val total = ((totalDurationMs.toLong() * sampleRate) / 1000L).toInt()
        val out = DoubleArray(total)
        val bpm = 84.0
        val beat = 60.0 / bpm
        val bar = beat * 4.0
        val step = beat / 2.0
        val arpPattern = intArrayOf(0, 7, 12, 16, 12, 7)
        var t = 0.0
        while (t < totalDurationMs / 1000.0) {
            val barIndex = (t / bar).toInt()
            val root = motionRoots[barIndex % motionRoots.size]
            val minor = motionMinor[barIndex % motionMinor.size]
            val third = if (minor) 3 else 4
            val startSample = (t * sampleRate).toInt().coerceIn(0, total)
            val lenSeconds = step * 1.05
            val lenSamples = (lenSeconds * sampleRate).toInt().coerceAtMost(total - startSample)
            val stepInBar = ((t - barIndex * bar) / step).roundToInt()
            // Slow arpeggio with a soft triangle wave.
            val arpNote = root + 12 + arpPattern[stepInBar % arpPattern.size]
            val arpFreq = midiToFreq(arpNote)
            val arpVol = if (stepInBar % 2 == 0) 0.12 else 0.08
            for (i in 0 until lenSamples) {
                val ts = i.toDouble() / sampleRate
                val env = when {
                    ts < 0.03 -> ts / 0.03
                    ts > lenSeconds - 0.12 -> (lenSeconds - ts) / 0.12
                    else -> 1.0
                }.coerceIn(0.0, 1.0)
                out[startSample + i] += softTri(arpFreq * ts) * arpVol * env
            }
            // Pad chord (root, third, fifth) on each bar with slow attack.
            if (stepInBar == 0) {
                val padLen = (bar * 1.02 * sampleRate).toInt().coerceAtMost(total - startSample)
                val notes = intArrayOf(root, root + third, root + 7)
                for (i in 0 until padLen) {
                    val ts = i.toDouble() / sampleRate
                    val env = when {
                        ts < 0.25 -> ts / 0.25
                        ts > bar - 0.3 -> ((bar - ts) / 0.3).coerceAtLeast(0.0)
                        else -> 1.0
                    }.coerceIn(0.0, 1.0)
                    var v = 0.0
                    for ((n, midi) in notes.withIndex()) {
                        val f = midiToFreq(midi)
                        v += softSine(f * ts) * 0.09 + softSine(f * 2.0 * ts + n * 0.3) * 0.02
                    }
                    out[startSample + i] += v * env
                }
            }
            // Soft bass pulse on each beat.
            if (stepInBar % 2 == 0) {
                val bassFreq = midiToFreq(root - 12)
                val bassLen = (beat * 0.85 * sampleRate).toInt().coerceAtMost(total - startSample)
                for (i in 0 until bassLen) {
                    val ts = i.toDouble() / sampleRate
                    val env = when {
                        ts < 0.04 -> ts / 0.04
                        ts > beat * 0.85 - 0.15 -> ((beat * 0.85 - ts) / 0.15).coerceAtLeast(0.0)
                        else -> 1.0
                    }.coerceIn(0.0, 1.0)
                    out[startSample + i] += softSine(bassFreq * ts) * 0.20 * env
                }
            }
            t += step
        }
        return out
    }

    /** Short cue (e.g. at a scene change, the start or the end) in the given style. */
    fun renderSfx(kind: String, sampleRate: Int = SAMPLE_RATE, style: VideoStyle = VideoStyle.PIXEL_ART): ShortArray {
        val freqA = when (kind) {
            "end" -> 880.0
            "start" -> 523.25
            else -> 659.25
        }
        val freqB = when (kind) {
            "end" -> 1318.5
            "start" -> 783.99
            else -> 987.77
        }
        val length = ((if (kind == "end") 0.42 else 0.18) * sampleRate).toInt()
        val out = ShortArray(length)
        for (i in out.indices) {
            val ts = i.toDouble() / sampleRate
            val freq = if (ts < 0.07) freqA else freqB
            val env = (1.0 - ts / (out.size.toDouble() / sampleRate)).coerceIn(0.0, 1.0)
            val wave = when (style) {
                VideoStyle.PIXEL_ART -> square(freq * ts)
                VideoStyle.MOTION_GRAPHICS -> softSine(freq * ts) * 0.85 + softSine(freq * 2.0 * ts) * 0.15
            }
            out[i] = (wave * 0.22 * env * 32767.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private object PseudoNoise {
        fun next(seed: Int): Double {
            val x = sin((seed * 12.9898 + 78.233)) * 43758.5453
            val f = x - floor(x)
            return f * 2.0 - 1.0
        }
    }
}

/** Mixes the music bed and the SFX cues, limits the peak and normalizes to -14 LUFS. */
object AudioProduction {
    fun mix(
        music: ShortArray,
        sfxClips: List<Pair<Int, ShortArray>>,
        totalSamples: Int,
        sampleRate: Int = MusicSfx.SAMPLE_RATE,
        targetLufs: Double = Loudness.TARGET_LUFS,
        normalize: Boolean = true,
    ): ShortArray {
        if (totalSamples <= 0) return ShortArray(0)
        val acc = DoubleArray(totalSamples)
        for (i in 0 until minOf(totalSamples, music.size)) acc[i] += music[i].toDouble()
        for ((startSample, clip) in sfxClips) {
            if (startSample < 0 || startSample >= totalSamples) continue
            val limit = minOf(clip.size, totalSamples - startSample)
            for (i in 0 until limit) acc[startSample + i] += clip[i].toDouble()
        }
        // Soft limiter above 0.85 of full scale, then hard clamp.
        val threshold = 0.85 * 32767.0
        val ceiling = 0.97 * 32767.0
        val pre = ShortArray(totalSamples) { i ->
            val v = acc[i]
            val a = abs(v)
            val limited = if (a > threshold) {
                val over = a - threshold
                val room = ceiling - threshold
                val t = (room * (over / (over + room))).let { it }
                val sign = if (v < 0) -1.0 else 1.0
                sign * (threshold + t)
            } else v
            limited.roundToInt().coerceIn(-32768, 32767).toShort()
        }
        return if (normalize) Loudness.normalize(pre, sampleRate, targetLufs) else pre
    }
}

/**
 * Builds the complete final audio mix: music bed + SFX cues in the video style,
 * normalized to about -14 LUFS. There is no speech or narration.
 * Returns an empty array when both music and SFX are off.
 */
object AudioMixdown {
    fun build(
        totalMs: Int,
        musicEnabled: Boolean,
        sfxEnabled: Boolean,
        musicVolume: Float,
        sampleRate: Int = MusicSfx.SAMPLE_RATE,
        normalize: Boolean = true,
        style: VideoStyle = VideoStyle.PIXEL_ART,
        sceneStartsMs: List<Int> = emptyList(),
        seed: Int = 7,
    ): ShortArray {
        if (totalMs <= 0 || sampleRate <= 0) return ShortArray(0)
        if (!musicEnabled && !sfxEnabled) return ShortArray(0)
        val totalSamples = ((totalMs.toLong() * sampleRate) / 1000L).toInt()
        var music = ShortArray(0)
        if (musicEnabled && musicVolume > 0.001f) {
            val raw = MusicSfx.renderMusic(totalMs, sampleRate, seed = seed, level = 1.0, style = style)
            val vol = musicVolume.coerceIn(0f, 1f)
            music = ShortArray(raw.size) { (raw[it] * vol).roundToInt().coerceIn(-32768, 32767).toShort() }
        }
        val sfxClips = ArrayList<Pair<Int, ShortArray>>()
        if (sfxEnabled) {
            fun scaledSfx(kind: String, gain: Double = 0.55): ShortArray {
                val s = MusicSfx.renderSfx(kind, sampleRate, style)
                return ShortArray(s.size) { (s[it] * gain).roundToInt().coerceIn(-32768, 32767).toShort() }
            }
            sfxClips += 0 to scaledSfx("start")
            sceneStartsMs.filter { it > 0 && it < totalMs }.forEach { ms ->
                val sample = ((ms.toLong() * sampleRate) / 1000L).toInt()
                sfxClips += sample to scaledSfx("scene")
            }
            val endStart = ((totalMs - 500L).coerceAtLeast(0L) * sampleRate / 1000L).toInt()
            sfxClips += endStart to scaledSfx("end")
        }
        return AudioProduction.mix(
            music = music,
            sfxClips = sfxClips,
            totalSamples = totalSamples,
            sampleRate = sampleRate,
            targetLufs = Loudness.TARGET_LUFS,
            normalize = normalize,
        )
    }
}
