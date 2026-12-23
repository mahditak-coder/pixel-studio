package ir.pixelstudio.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** JSON bundle saved by "export projects" and read by "import projects". */
@Serializable
data class ProjectBundle(
    val format: String = "pixel-studio-projects",
    val version: Int = 2,
    val exportedAt: Long = 0L,
    val projects: List<Project> = emptyList(),
)

data class ImportResult(
    val projects: List<Project>,
    val message: String,
)

/** Export/import of all projects as one portable JSON file. Pure Kotlin, JVM tested. */
object ProjectTransfer {
    const val MIME = "application/json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun exportJson(projects: List<Project>, now: Long): String =
        json.encodeToString(ProjectBundle(exportedAt = now, projects = projects))

    fun importJson(raw: String, existingIds: Set<String>, now: Long, newId: () -> String = { UUID.randomUUID().toString() }): ImportResult {
        val bundle = try {
            json.decodeFromString(ProjectBundle.serializer(), raw)
        } catch (e: Exception) {
            return ImportResult(emptyList(), "فایل پروژه‌ها خوانده نشد: ساختار JSON معتبر نیست.")
        }
        if (bundle.format != "pixel-studio-projects") {
            return ImportResult(emptyList(), "این فایل، فایل پشتیبان پروژه‌های Pixel Studio نیست.")
        }
        if (bundle.version > 2) {
            return ImportResult(emptyList(), "این فایل با نسخه جدیدتری از برنامه ساخته شده و در این نسخه باز نمی‌شود.")
        }
        val used = existingIds.toMutableSet()
        val imported = ArrayList<Project>()
        var skipped = 0
        for (p in bundle.projects) {
            if (p.topic.isBlank() && p.title.isBlank()) {
                skipped++
                continue
            }
            var id = p.id.ifBlank { newId() }
            if (id in used) id = newId()
            used += id
            val aspect = AspectRatio.ALL.firstOrNull { it.id == p.aspectId }?.id ?: AspectRatio.TALL.id
            imported += p.copy(
                id = id,
                title = p.title.trim().ifBlank { "پروژه واردشده" }.take(60),
                topic = p.topic.trim(),
                aspectId = aspect,
                durationSeconds = p.durationSeconds.coerceIn(10, 60),
                speechRate = p.speechRate.coerceIn(0.8f, 1.4f),
                musicVolume = p.musicVolume.coerceIn(0f, 1f),
                subtitleStyle = SubtitleStyle.fromId(p.subtitleStyle).id,
                lastExportName = "",
                lastExportAt = 0L,
                createdAt = now,
                updatedAt = now,
            )
        }
        val msg = when {
            imported.isEmpty() -> "پروژه معتبری در فایل پیدا نشد."
            skipped > 0 -> "${imported.size} پروژه وارد شد و $skipped مورد ناقص نادیده گرفته شد."
            else -> "${imported.size} پروژه وارد شد."
        }
        return ImportResult(imported, msg)
    }

    fun suggestedFileName(now: Long): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date(now))
        return "PixelStudio_projects_$stamp.json"
    }
}
