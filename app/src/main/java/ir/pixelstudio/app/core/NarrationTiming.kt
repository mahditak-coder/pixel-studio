package ir.pixelstudio.app.core

/** Character range reported by the TTS engine (UtteranceProgressListener.onRangeStart) and its frame offset. */
data class RangeSpan(val startChar: Int, val endChar: Int, val frame: Int)

/** Word timing inside one sentence, in milliseconds from the sentence start. */
data class WordTiming(val text: String, val startMs: Int, val endMs: Int)

/** Subtitle/audio timing for one sentence, in milliseconds from the video start. */
data class CueTiming(
    val startMs: Int,
    val endMs: Int,
    val audioStartMs: Int,
    val audioDurationMs: Int,
    val text: String,
    val words: List<WordTiming>,
) {
    /** Length of audio that can be placed in the video (trimmed at the video end). */
    fun audioPlayableMs(totalDurationMs: Int): Int {
        val remaining = totalDurationMs - audioStartMs
        if (remaining <= 0) return 0
        return minOf(audioDurationMs, remaining).coerceAtLeast(0)
    }
}

/**
 * Timing rules for narration, subtitles and burn-in overlay (explicit):
 *
 * 1. Every sentence starts at its own cue.start. A sentence is never moved earlier or later.
 * 2. The real WAV duration (from synthesizeToFile) sets how long the sentence and its subtitle last.
 * 3. If the real audio is longer than the gap to the next sentence, the subtitle keeps its own start
 *    and ends at start + real audio. A light overlap with the next sentence is allowed.
 * 4. Nothing goes past the end of the video: end = min(start + real audio, video duration).
 *    The audio mixer also trims the sentence audio at the video end (see [CueTiming.audioPlayableMs]
 *    and [PcmMixer.mix]).
 * 5. Sentences that start at or after the video end are dropped. Empty sentences are dropped.
 * 6. If the real duration is missing or zero (e.g. preview before TTS runs, or TTS failed),
 *    a character-based estimate is used instead and marked as such by the caller.
 */
object NarrationTiming {
    /** Rough Persian speaking speed used only for preview / fallback estimates. */
    const val CHARS_PER_SECOND = 15.0
    const val MIN_ESTIMATE_MS = 600

    fun estimateDurationMs(text: String, speechRate: Float): Int {
        val chars = text.trim().length
        if (chars == 0) return 0
        val rate = speechRate.toDouble().coerceIn(0.5, 2.5)
        val ms = (chars / CHARS_PER_SECOND) * 1000.0 / rate
        return ms.toInt().coerceAtLeast(MIN_ESTIMATE_MS)
    }

    /** Proportional split by character length. Used when the TTS engine gives no range callbacks. */
    fun splitWordsProportional(text: String, durationMs: Int): List<WordTiming> {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || durationMs <= 0) return emptyList()
        val total = tokens.sumOf { it.length }
        if (total <= 0) return emptyList()
        val out = ArrayList<WordTiming>(tokens.size)
        var acc = 0
        var cursor = 0
        for ((i, token) in tokens.withIndex()) {
            acc += token.length
            val end = if (i == tokens.lastIndex) {
                durationMs
            } else {
                ((acc.toLong() * durationMs) / total).toInt()
            }
            val start = cursor.coerceAtMost(durationMs)
            cursor = end
            out += WordTiming(token, start, end.coerceIn(start, durationMs))
        }
        return out
    }

    /**
     * Builds word timings from engine onRangeStart ranges (frame offsets converted with the WAV
     * sample rate). Returns an empty list when the engine gave no usable ranges.
     */
    fun wordsFromRanges(
        text: String,
        spans: List<RangeSpan>,
        durationMs: Int,
        sampleRate: Int,
    ): List<WordTiming> {
        if (spans.isEmpty() || durationMs <= 0 || sampleRate <= 0) return emptyList()
        val usable = spans
            .filter { it.startChar >= 0 && it.endChar > it.startChar && it.endChar <= text.length }
            .sortedBy { it.startChar }
        if (usable.isEmpty()) return emptyList()
        fun frameToMs(frame: Int): Int =
            ((frame.toLong() * 1000L) / sampleRate).toInt().coerceIn(0, durationMs)
        val out = ArrayList<WordTiming>(usable.size)
        for ((i, span) in usable.withIndex()) {
            val word = text.substring(span.startChar, span.endChar).trim()
            if (word.isEmpty()) continue
            val startMs = frameToMs(span.frame)
            val nextStart = usable.getOrNull(i + 1)?.let { frameToMs(it.frame) } ?: durationMs
            val endMs = nextStart.coerceIn(startMs, durationMs)
            out += WordTiming(word, startMs, endMs)
        }
        return out
    }

    fun build(
        cues: List<NarrationCue>,
        audioDurationsMs: List<Int>,
        totalDurationSeconds: Int,
        wordTimings: List<List<WordTiming>?> = emptyList(),
    ): List<CueTiming> {
        val totalMs = (totalDurationSeconds.coerceAtLeast(0)) * 1000
        if (totalMs <= 0) return emptyList()
        val out = ArrayList<CueTiming>()
        for ((i, cue) in cues.withIndex()) {
            val text = cue.text.trim()
            if (text.isEmpty()) continue
            val startMs = Math.round(cue.start * 1000.0).toInt()
            if (startMs < 0 || startMs >= totalMs) continue
            val rawDuration = audioDurationsMs.getOrNull(i) ?: 0
            val audioDuration = if (rawDuration > 0) rawDuration else estimateDurationMs(text, 1.0f)
            // Rule 4: never run past the video end.
            val endMs = minOf(startMs + audioDuration, totalMs)
            val words = wordTimings.getOrNull(i)?.takeIf { it.isNotEmpty() }
                ?: splitWordsProportional(text, audioDuration)
            out += CueTiming(
                startMs = startMs,
                endMs = endMs,
                audioStartMs = startMs,
                audioDurationMs = audioDuration,
                text = text,
                words = words,
            )
        }
        return out
    }
}
