package ir.pixelstudio.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Voice/subtitle mode chosen per project. */
enum class NarrationMode(val id: String, val label: String) {
    NARRATION_AND_SUBTITLES("both", "روایت روشن، زیرنویس روشن"),
    NARRATION_ONLY("narration", "فقط روایت"),
    SILENT("silent", "بی‌صدا");

    val narrationOn: Boolean get() = this != SILENT
    val subtitlesOn: Boolean get() = this == NARRATION_AND_SUBTITLES

    companion object {
        fun fromId(id: String?): NarrationMode = entries.firstOrNull { it.id == id } ?: NARRATION_AND_SUBTITLES
    }
}

/** One previous HTML version of a project, kept so "generate again" or edits never lose old work. */
@Serializable
data class CodeVersion(
    val savedAt: Long = 0L,
    val html: String,
    val note: String = "",
)

@Serializable
data class Project(
    val id: String,
    val title: String,
    val topic: String,
    val html: String,
    val aspectId: String = AspectRatio.TALL.id,
    val durationSeconds: Int = 30,
    val providerId: String = Provider.GEMINI.id,
    val model: String = "",
    val narrationMode: String = NarrationMode.NARRATION_AND_SUBTITLES.id,
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
    val htmlHistory: List<CodeVersion> = emptyList(),
    val lastExportName: String = "",
    val lastExportAt: Long = 0L,
    /** Content URI and display path of the last export, so the final card can be restored. */
    val lastExportUri: String = "",
    val lastExportDisplayPath: String = "",
    /** Current conversation step id (see [ConversationStep]). */
    val conversationStep: String = ConversationStep.SCENARIO.id,
    /** Approved gates of the conversation flow. */
    val scenarioApproved: Boolean = false,
    val sampleApproved: Boolean = false,
    val framesApproved: Boolean = false,
    /** App-owned WAV of the short voice sample (first sentence). */
    val sampleAudioPath: String = "",
    /** App-owned WAV of the full narration timeline, aligned with [timingsJson]. */
    val fullAudioPath: String = "",
    /** App-owned PNG preview frames: start, middle, end. */
    val framePaths: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** Script plan JSON from the review stage (empty for v1 projects). */
    val scriptJson: String = "",
    /** Measured scene timings JSON produced after TTS (empty until measured). */
    val timingsJson: String = "",
    val subtitleStyle: String = "bar",
    val musicEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val musicVolume: Float = 0.20f,
) {
    val aspect: AspectRatio get() = AspectRatio.fromId(aspectId)
    val spec: VideoSpec get() = VideoSpec(aspect, durationSeconds.coerceIn(10, 60))
    val hasHtml: Boolean get() = html.isNotBlank()
    val narration: NarrationMode get() = NarrationMode.fromId(narrationMode)
    val hasExport: Boolean get() = lastExportAt > 0L && lastExportName.isNotBlank()
    val script: ScriptPlan? get() = if (scriptJson.isBlank()) null else runCatching { ScriptValidator.parse(scriptJson).getOrNull() }.getOrNull()
    val timings: List<SceneTiming> get() = if (timingsJson.isBlank()) emptyList() else runCatching {
        Json { ignoreUnknownKeys = true }.decodeFromString<List<SceneTiming>>(timingsJson)
    }.getOrDefault(emptyList())
    val hasScript: Boolean get() = scriptJson.isNotBlank()
}

@Serializable
private data class ProjectFile(val version: Int = 1, val projects: List<Project> = emptyList())

/**
 * Simple JSON-file project store. No limit on project count.
 * Safe writes: write to a temp file, then replace.
 */
class ProjectStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    private val file: File get() = File(dir, "projects.json")
    private val lock = Any()

    fun list(): List<Project> = synchronized(lock) {
        readAll().sortedByDescending { it.updatedAt }
    }

    fun get(id: String): Project? = synchronized(lock) {
        readAll().firstOrNull { it.id == id }
    }

    /** Inserts or updates by id. Returns the saved project. */
    fun save(project: Project): Project = synchronized(lock) {
        val all = readAll().toMutableList()
        val idx = all.indexOfFirst { it.id == project.id }
        if (idx >= 0) all[idx] = project else all.add(project)
        writeAll(all)
        project
    }

    fun delete(id: String): Boolean = synchronized(lock) {
        val all = readAll().toMutableList()
        val removed = all.removeAll { it.id == id }
        if (removed) writeAll(all)
        removed
    }

    fun count(): Int = synchronized(lock) { readAll().size }

    private fun readAll(): List<Project> {
        val f = file
        if (!f.exists()) return emptyList()
        return try {
            json.decodeFromString<ProjectFile>(f.readText()).projects
        } catch (e: Exception) {
            // Keep a copy of a corrupted file so the user's data is not silently lost.
            try {
                f.copyTo(File(dir, "projects.corrupt.${System.currentTimeMillis()}.json"), overwrite = true)
            } catch (_: Exception) {
            }
            emptyList()
        }
    }

    private fun writeAll(projects: List<Project>) {
        dir.mkdirs()
        val tmp = File(dir, "projects.json.tmp")
        tmp.writeText(json.encodeToString(ProjectFile(projects = projects)))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }
}
