package ir.pixelstudio.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ScriptClaim(
    val text: String,
    val uncertain: Boolean = false,
    val note: String = "",
)

/** One scene of the script: a short subtitle plus the visual idea for it. */
@Serializable
data class ScriptScene(
    val subtitle: String,
    val visual: String = "",
    val durationSeconds: Double? = null,
    val startSeconds: Double? = null,
    val endSeconds: Double? = null,
    val highlight: String = "",
    val factCheck: String = "",
    val claims: List<ScriptClaim> = emptyList(),
)

@Serializable
data class ScriptPlan(
    val title: String,
    val scenes: List<ScriptScene>,
    val description: String = "",
    val hashtags: List<String> = emptyList(),
) {
    /** All subtitle lines in order, without blank ones. */
    val allSubtitles: List<String>
        get() = scenes.map { it.subtitle.trim() }.filter { it.isNotEmpty() }
}

/** One scene placed on the video timeline. */
@Serializable
data class SceneTiming(
    val index: Int,
    val subtitle: String,
    val visual: String = "",
    val startMs: Int,
    val endMs: Int,
    val highlight: String = "",
    val words: List<WordTimingDto> = emptyList(),
) {
    val durationMs: Int get() = (endMs - startMs).coerceAtLeast(0)
}

@Serializable
data class WordTimingDto(
    val text: String,
    val startMs: Int,
    val endMs: Int,
)

/** One subtitle cue shown on screen. */
@Serializable
data class CueTiming(
    val startMs: Int,
    val endMs: Int,
    val text: String,
    val highlight: String = "",
    val words: List<WordTimingDto> = emptyList(),
)

/**
 * Builds contiguous scene timings that cover 0..totalMs exactly.
 * Uses explicit start/end or duration values when present, else an equal split.
 * Word timings are derived from text length only (no audio analysis).
 */
object SceneTimeline {
    const val MIN_SCENE_MS = 400

    fun build(scenes: List<ScriptScene>, totalDurationSeconds: Double): List<SceneTiming> {
        if (scenes.isEmpty()) return emptyList()
        val totalMs = (totalDurationSeconds * 1000.0).toInt().coerceAtLeast(MIN_SCENE_MS * scenes.size)
        val n = scenes.size
        val weights = DoubleArray(n) { i -> explicitDurationMs(scenes[i]) ?: -1.0 }
        val hasWeights = weights.all { it > 0.0 }
        val durations = IntArray(n)
        if (hasWeights) {
            val sum = weights.sum()
            var acc = 0
            for (i in 0 until n) {
                durations[i] = ((weights[i] / sum) * totalMs).toInt().coerceAtLeast(1)
                acc += durations[i]
            }
            durations[n - 1] += totalMs - acc
        } else {
            val base = totalMs / n
            var acc = 0
            for (i in 0 until n) {
                durations[i] = base
                acc += base
            }
            durations[n - 1] += totalMs - acc
        }
        val out = ArrayList<SceneTiming>(n)
        var cursor = 0
        for (i in 0 until n) {
            val s = scenes[i]
            val end = if (i == n - 1) totalMs else cursor + durations[i]
            out += SceneTiming(
                index = i,
                subtitle = s.subtitle.trim(),
                visual = s.visual.trim(),
                startMs = cursor,
                endMs = end,
                highlight = s.highlight.trim(),
                words = wordTimings(s.subtitle, s.highlight, cursor, end),
            )
            cursor = end
        }
        return out
    }

    fun toCues(timings: List<SceneTiming>): List<CueTiming> = timings
        .filter { it.subtitle.isNotBlank() && it.endMs > it.startMs }
        .map { CueTiming(it.startMs, it.endMs, it.subtitle, it.highlight, it.words) }

    private fun explicitDurationMs(s: ScriptScene): Double? {
        if (s.startSeconds != null && s.endSeconds != null && s.endSeconds > s.startSeconds) {
            return (s.endSeconds - s.startSeconds) * 1000.0
        }
        return s.durationSeconds?.takeIf { it > 0.0 }?.times(1000.0)
    }

    private fun wordTimings(text: String, highlight: String, startMs: Int, endMs: Int): List<WordTimingDto> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || endMs <= startMs) return emptyList()
        val totalChars = words.sumOf { it.length }.coerceAtLeast(1)
        val span = (endMs - startMs).toDouble()
        val out = ArrayList<WordTimingDto>(words.size)
        var consumed = 0
        for (w in words) {
            val s = startMs + (consumed.toDouble() / totalChars * span).toInt()
            consumed += w.length
            val e = startMs + (consumed.toDouble() / totalChars * span).toInt()
            out += WordTimingDto(w, s, e.coerceAtLeast(s + 1).coerceAtMost(endMs))
        }
        return out
    }
}

/**
 * Validates and encodes the structured script.
 * Scenes use "subtitle" (the on-screen text) and "visual" (the illustration idea).
 */
object ScriptValidator {
    const val MIN_SCENES = 2
    const val MAX_SCENES = 12

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class SceneDto(
        val subtitle: String? = null,
        val narration: String? = null,
        val visual: String? = null,
        val durationSeconds: Double? = null,
        val startSeconds: Double? = null,
        val endSeconds: Double? = null,
        val highlight: String? = null,
        val factCheck: String? = null,
        val claims: List<ScriptClaim> = emptyList(),
    )

    @Serializable
    private data class PlanDto(
        val title: String = "",
        val scenes: List<SceneDto> = emptyList(),
        val description: String? = null,
        val hashtags: List<String> = emptyList(),
    )

    fun parse(raw: String): ScriptPlan? {
        val body = extractJson(raw) ?: return null
        val dto = try {
            json.decodeFromString(PlanDto.serializer(), body)
        } catch (e: Exception) {
            return null
        }
        val scenes = dto.scenes.map { s ->
            ScriptScene(
                subtitle = (s.subtitle ?: s.narration ?: "").trim(),
                visual = (s.visual ?: "").trim(),
                durationSeconds = s.durationSeconds,
                startSeconds = s.startSeconds,
                endSeconds = s.endSeconds,
                highlight = (s.highlight ?: "").trim(),
                factCheck = (s.factCheck ?: "").trim(),
                claims = s.claims,
            )
        }
        return ScriptPlan(
            title = dto.title.trim(),
            scenes = scenes,
            description = (dto.description ?: "").trim(),
            hashtags = dto.hashtags.map { it.trim() }.filter { it.isNotEmpty() },
        )
    }

    fun validate(plan: ScriptPlan): List<String> {
        val errors = mutableListOf<String>()
        if (plan.title.isBlank()) errors += "عنوان سناریو خالی است."
        if (plan.scenes.size < MIN_SCENES) {
            errors += "سناریو باید حداقل $MIN_SCENES صحنه داشته باشد (الان ${plan.scenes.size} صحنه دارد)."
        }
        if (plan.scenes.size > MAX_SCENES) {
            errors += "سناریو نباید بیشتر از $MAX_SCENES صحنه داشته باشد (الان ${plan.scenes.size} صحنه دارد)."
        }
        plan.scenes.forEachIndexed { i, s ->
            if (s.subtitle.isBlank()) errors += "زیرنویس صحنه ${i + 1} خالی است."
            if (s.subtitle.length > 160) errors += "زیرنویس صحنه ${i + 1} خیلی طولانی است."
            if (s.visual.isBlank()) errors += "توضیح تصویر صحنه ${i + 1} خالی است."
        }
        return errors
    }

    fun validateScene(scene: ScriptScene): List<String> {
        val errors = mutableListOf<String>()
        if (scene.subtitle.isBlank()) errors += "زیرنویس صحنه خالی است."
        if (scene.subtitle.length > 160) errors += "زیرنویس صحنه خیلی طولانی است."
        if (scene.visual.isBlank()) errors += "توضیح تصویر صحنه خالی است."
        return errors
    }

    /** Parses one regenerated scene object. */
    fun parseScene(raw: String): ScriptScene? {
        val body = extractJson(raw) ?: return null
        val dto = try {
            json.decodeFromString(SceneDto.serializer(), body)
        } catch (e: Exception) {
            return null
        }
        return ScriptScene(
            subtitle = (dto.subtitle ?: dto.narration ?: "").trim(),
            visual = (dto.visual ?: "").trim(),
            durationSeconds = dto.durationSeconds,
            startSeconds = dto.startSeconds,
            endSeconds = dto.endSeconds,
            highlight = (dto.highlight ?: "").trim(),
            factCheck = (dto.factCheck ?: "").trim(),
            claims = dto.claims,
        )
    }

    fun extractJson(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }

    fun encode(plan: ScriptPlan): String = json.encodeToString(plan)

    fun decode(raw: String): ScriptPlan? =
        if (raw.isBlank()) null else try {
            json.decodeFromString(ScriptPlan.serializer(), raw)
        } catch (e: Exception) {
            null
        }

    fun encodeTimings(timings: List<SceneTiming>): String =
        Json { encodeDefaults = true }.encodeToString(timings)

    fun decodeTimings(raw: String): List<SceneTiming> =
        if (raw.isBlank()) emptyList() else try {
            Json { ignoreUnknownKeys = true }.decodeFromString<List<SceneTiming>>(raw)
        } catch (e: Exception) {
            emptyList()
        }
}

data class VideoMetadata(
    val title: String,
    val description: String,
    val hashtags: List<String>,
    val coverTimeSeconds: Double,
)

/** Builds the post title, description and hashtags for a finished video. */
object MetadataBuilder {
    fun build(plan: ScriptPlan, style: VideoStyle = VideoStyle.PIXEL_ART, sceneCount: Int = plan.scenes.size): VideoMetadata {
        val title = plan.title.trim().ifBlank { "ویدیوی آموزشی" }.take(80)
        val body = plan.allSubtitles.joinToString(" ") { it.trim() }.take(600)
        val genericTags = when (style) {
            VideoStyle.PIXEL_ART -> listOf("#پیکسل_آرت", "#آموزش_علمی", "#ویدیو_کوتاه")
            VideoStyle.MOTION_GRAPHICS -> listOf("#موشن_گرافیک", "#آموزش_علمی", "#ویدیو_کوتاه")
        }
        val tags = (plan.hashtags + genericTags)
            .map { if (it.startsWith("#")) it else "#$it" }
            .map { it.replace(" ", "_") }
            .distinct()
        val description = buildString {
            append(body)
            if (tags.isNotEmpty()) {
                if (isNotEmpty()) append("\n\n")
                append(tags.joinToString(" "))
            }
        }
        return VideoMetadata(
            title = title,
            description = description,
            hashtags = tags,
            coverTimeSeconds = 1.0,
        )
    }
}
