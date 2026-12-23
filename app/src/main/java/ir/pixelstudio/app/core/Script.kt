package ir.pixelstudio.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One scientific claim inside a scene. Uncertain claims are flagged for the user to check. */
@Serializable
data class ScriptClaim(val text: String, val uncertain: Boolean = false, val note: String = "")

/** One narration scene: what is said, what is shown, and its fact-check notes. */
@Serializable
data class ScriptScene(
    val narration: String,
    val visual: String,
    val factCheck: String = "",
    val claims: List<ScriptClaim> = emptyList(),
) {
    val hasUncertainClaim: Boolean get() = claims.any { it.uncertain } || factCheck.isNotBlank() && factCheck.contains("نامطمئن")
}

/** Full script before animation generation. */
@Serializable
data class ScriptPlan(
    val title: String = "",
    val scenes: List<ScriptScene> = emptyList(),
    val description: String = "",
    val hashtags: List<String> = emptyList(),
) {
    val hasUncertainClaims: Boolean get() = scenes.any { it.hasUncertainClaim }
    val allNarration: List<String> get() = scenes.map { it.narration.trim() }
}

/** Real measured audio timing for one script scene, produced before animation generation. */
@Serializable
data class SceneTiming(
    val index: Int,
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val audioDurationMs: Int,
    val words: List<WordTimingDto> = emptyList(),
) {
    val startSeconds: Double get() = startMs / 1000.0
    val endSeconds: Double get() = endMs / 1000.0

    fun toCueTiming(): CueTiming = CueTiming(
        startMs = startMs,
        endMs = endMs,
        audioStartMs = startMs,
        audioDurationMs = audioDurationMs,
        text = text,
        words = words.map { it.toDomain() },
    )
}

@Serializable
data class WordTimingDto(val text: String, val startMs: Int, val endMs: Int)

fun WordTiming.toDto(): WordTimingDto = WordTimingDto(text, startMs, endMs)
fun WordTimingDto.toDomain(): WordTiming = WordTiming(text, startMs, endMs)

/** Validates and parses model JSON for the script stage. */
object ScriptValidator {
    const val MIN_SCENES = 2
    const val MAX_SCENES = 12

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(raw: String): Result<ScriptPlan> {
        val text = extractJson(raw)
        if (text.isBlank()) return Result.failure(IllegalArgumentException("پاسخ مدل خالی است."))
        val plan = try {
            json.decodeFromString(ScriptPlan.serializer(), text)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("ساختار JSON سناریو نامعتبر است: ${e.message?.take(160)}"))
        }
        val errors = validate(plan)
        return if (errors.isEmpty()) Result.success(plan) else Result.failure(IllegalArgumentException(errors.joinToString("\n")))
    }

    fun validate(plan: ScriptPlan): List<String> {
        val errors = mutableListOf<String>()
        if (plan.scenes.size < MIN_SCENES) errors += "سناریو باید حداقل $MIN_SCENES صحنه داشته باشد."
        if (plan.scenes.size > MAX_SCENES) errors += "سناریو حداکثر $MAX_SCENES صحنه می‌تواند داشته باشد."
        plan.scenes.forEachIndexed { i, scene ->
            val label = "صحنه ${i + 1}"
            if (scene.narration.isBlank()) errors += "$label: متن روایت خالی است."
            if (scene.visual.isBlank()) errors += "$label: توضیح تصویر (visual) خالی است."
            if (scene.narration.length > 260) errors += "$label: متن روایت خیلی بلند است (بیش از ۲۶۰ کاراکتر)."
            if (scene.narration.isNotBlank() && PersianText.persianLetterRatio(scene.narration) < 0.5) {
                errors += "$label: متن روایت باید فارسی باشد."
            }
        }
        if (plan.hashtags.any { !it.startsWith("#") }) errors += "هشتگ‌ها باید با # شروع شوند."
        return errors
    }

    /** Extracts the first JSON object from model text (handles fences and surrounding prose). */
    fun extractJson(raw: String): String {
        var s = raw.trim()
        val fence = Regex("""```(?:json|JSON)?\s*\n([\s\S]*?)```""").find(s)
        if (fence != null) s = fence.groupValues[1].trim()
        val start = s.indexOf('{')
        if (start < 0) return s
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until s.length) {
            val c = s[i]
            if (inString) {
                if (escape) escape = false
                else if (c == '\\') escape = true
                else if (c == '"') inString = false
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return s.substring(start, i + 1)
                    }
                }
            }
        }
        return s.substring(start)
    }

    /** Parses a single regenerated scene JSON object. */
    fun parseScene(raw: String): Result<ScriptScene> {
        val text = extractJson(raw)
        if (text.isBlank()) return Result.failure(IllegalArgumentException("پاسخ مدل خالی است."))
        return try {
            val obj = json.parseToJsonElement(text).jsonObject
            val scene = json.decodeFromString(ScriptScene.serializer(), text)
            val errors = mutableListOf<String>()
            if (scene.narration.isBlank()) errors += "متن روایت خالی است."
            if (scene.visual.isBlank()) errors += "توضیح تصویر خالی است."
            if (scene.narration.length > 260) errors += "متن روایت خیلی بلند است."
            if (errors.isEmpty()) Result.success(scene)
            else Result.failure(IllegalArgumentException(errors.joinToString("\n")))
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("ساختار صحنه نامعتبر است: ${e.message?.take(160)}"))
        }
    }

    fun encode(plan: ScriptPlan): String = json.encodeToString(ScriptPlan.serializer(), plan)
}

/** Builds title, description, hashtags and a cover frame time for the final video. */
data class VideoMetadata(
    val title: String,
    val description: String,
    val hashtags: List<String>,
    val coverTimeSeconds: Double,
) {
    fun descriptionWithHashtags(): String = buildString {
        append(description.trim())
        if (hashtags.isNotEmpty()) {
            if (isNotEmpty()) append("\n\n")
            append(hashtags.joinToString(" "))
        }
    }
}

object MetadataBuilder {
    private val genericTags = listOf("#پیکسل_آرت", "#آموزش_علمی", "#ویدیو_کوتاه")

    fun build(projectTitle: String, plan: ScriptPlan?, topic: String): VideoMetadata {
        val title = plan?.title?.trim()?.takeIf { it.isNotBlank() }
            ?: projectTitle.ifBlank { topic }.trim()
        val baseDesc = plan?.description?.trim()?.takeIf { it.isNotBlank() }
            ?: buildString {
                append("در این ویدیو کوتاه درباره «${topic.trim()}» به زبان ساده و تصویری یاد می‌گیریم.")
                plan?.scenes?.takeIf { it.isNotEmpty() }?.let { scenes ->
                    append("\n")
                    scenes.take(4).forEach { append("\n• ${it.narration.trim()}") }
                }
            }
        val tags = LinkedHashSet<String>()
        (plan?.hashtags ?: emptyList()).forEach { raw ->
            val clean = raw.trim().replace(" ", "_").replace("‌", "_")
            if (clean.isNotEmpty()) tags += if (clean.startsWith("#")) clean else "#$clean"
        }
        tags += genericTags
        return VideoMetadata(
            title = title.take(100),
            description = baseDesc,
            hashtags = tags.toList(),
            coverTimeSeconds = 1.0,
        )
    }
}
