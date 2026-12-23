package ir.pixelstudio.app.core

/** Character range reported by the TTS engine (UtteranceProgressListener.onRangeStart) and its frame offset. */
data class RangeSpan(val startChar: Int, val endChar: Int, val frame: Int)

/** Word timing inside one sentence, in milliseconds from the sentence audio start. */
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
    /** Length of audio that fits in the video (always the full clip because scheduling forbids cut-off). */
    fun audioPlayableMs(totalDurationMs: Int): Int {
        val remaining = totalDurationMs - audioStartMs
        if (remaining <= 0) return 0
        return minOf(audioDurationMs, remaining).coerceAtLeast(0)
    }
}

sealed interface ScheduleResult {
    data class Ok(val timings: List<CueTiming>, val adjusted: Boolean) : ScheduleResult
    data class DoesNotFit(
        val neededMs: Int,
        val totalMs: Int,
        val failedCueIndex: Int,
        val message: String,
    ) : ScheduleResult
}

/**
 * Places narration clips on the video timeline without overlap and without cutting any clip.
 *
 * Rules:
 * 1. A sentence never starts before its own cue start, but may be pushed later to avoid overlap.
 * 2. The real WAV duration sets the end: end = start + audio duration.
 * 3. Between two sentences there is a small gap ([MIN_GAP_MS]) when the clip is pushed.
 * 4. Nothing is trimmed or dropped silently. If the last clip does not fit before the video end,
 *    scheduling fails with [ScheduleResult.DoesNotFit] so the caller can ask for shorter text,
 *    a faster voice, or a longer video.
 * 5. Empty cues are skipped. Missing real durations fall back to a character-based estimate.
 */
object NarrationTiming {
    /** Rough Persian speaking speed used only for preview / fallback estimates. */
    const val CHARS_PER_SECOND = 15.0
    const val MIN_ESTIMATE_MS = 600
    const val MIN_GAP_MS = 120

    fun estimateDurationMs(text: String, speechRate: Float): Int {
        val chars = PersianText.normalizeForSpeech(text).length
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

    /**
     * Approximate timings for preview and silent fallback only. Never used for real audio.
     * Clips are laid out back to back without overlap; the last one is clamped to the video end
     * (display only). Export uses [schedule] with real WAV durations and fails if they do not fit.
     */
    fun estimateTimings(cues: List<NarrationCue>, totalDurationSeconds: Int, speechRate: Float): List<CueTiming> {
        val totalMs = totalDurationSeconds * 1000
        val out = ArrayList<CueTiming>()
        var previousEnd = -MIN_GAP_MS
        for ((i, cue) in cues.withIndex()) {
            val text = cue.text.trim()
            if (text.isEmpty()) continue
            val dur = estimateDurationMs(text, speechRate)
            val cueStart = Math.round(cue.start * 1000.0).toInt().coerceAtLeast(0)
            val start = maxOf(cueStart, if (out.isEmpty()) 0 else previousEnd + MIN_GAP_MS)
            if (start >= totalMs) break
            val end = minOf(start + dur, totalMs)
            val words = splitWordsProportional(text, dur).map {
                WordTiming(it.text, it.startMs, it.endMs.coerceAtMost(end - start))
            }
            out += CueTiming(start, end, start, dur, text, words)
            previousEnd = end
        }
        return out
    }

    fun schedule(
        cues: List<NarrationCue>,
        audioDurationsMs: List<Int>,
        totalDurationSeconds: Int,
        wordTimings: List<List<WordTiming>?> = emptyList(),
        gapMs: Int = MIN_GAP_MS,
    ): ScheduleResult {
        val totalMs = (totalDurationSeconds.coerceAtLeast(0)) * 1000
        if (totalMs <= 0) return ScheduleResult.Ok(emptyList(), false)
        val out = ArrayList<CueTiming>()
        var previousEnd = -gapMs
        var adjusted = false
        var index = 0
        for ((i, cue) in cues.withIndex()) {
            val text = cue.text.trim()
            if (text.isEmpty()) continue
            val cueStart = Math.round(cue.start * 1000.0).toInt().coerceAtLeast(0)
            val rawDuration = audioDurationsMs.getOrNull(i) ?: 0
            val audioDuration = if (rawDuration > 0) rawDuration else estimateDurationMs(text, 1.0f)
            val earliest = if (out.isEmpty()) 0 else previousEnd + gapMs
            val startMs = maxOf(cueStart, earliest)
            if (startMs != cueStart) adjusted = true
            val endMs = startMs + audioDuration
            if (endMs > totalMs) {
                val message = "روایت جمله ${index + 1} تا ثانیه ${"%.1f".format(java.util.Locale.US, endMs / 1000.0)} ادامه دارد " +
                    "ولی ویدیو ${totalDurationSeconds} ثانیه است. متن را کوتاه‌تر کنید، سرعت صدا را بیشتر کنید یا مدت ویدیو را افزایش دهید."
                return ScheduleResult.DoesNotFit(endMs, totalMs, i, message)
            }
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
            previousEnd = endMs
            index++
        }
        return ScheduleResult.Ok(out, adjusted)
    }
}
