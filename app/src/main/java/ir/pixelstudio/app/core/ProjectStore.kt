package ir.pixelstudio.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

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
    /** Visual style id: "pixel_art" or "motion_graphics". */
    val style: String = VideoStyle.PIXEL_ART.id,
    /** True after the user picks a style (or when migrated from an old project). */
    val styleChosen: Boolean = false,
    val htmlHistory: List<CodeVersion> = emptyList(),
    val lastExportName: String = "",
    val lastExportAt: Long = 0L,
    /** Content URI and display path of the last export, so the final card can be restored. */
    val lastExportUri: String = "",
    val lastExportDisplayPath: String = "",
    /** Current conversation step id (see [ConversationStep]). */
    val conversationStep: String = ConversationStep.STYLE.id,
    /** Approved gates of the conversation flow. */
    val scenarioApproved: Boolean = false,
    val animationApproved: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** Script plan JSON from the script stage (empty before generation). */
    val scriptJson: String = "",
    /** Scene timings JSON derived from the script plan and project duration. */
    val timingsJson: String = "",
    val subtitlesEnabled: Boolean = true,
    val subtitleStyle: String = SubtitleStyle.BAR.id,
    val subtitleSize: String = SubtitleSize.MEDIUM.id,
    val subtitlePosition: String = SubtitlePosition.BOTTOM.id,
    val subtitleBgOpacity: Float = 0.55f,
    val subtitleHighlight: Boolean = true,
    val musicEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val musicVolume: Float = 0.20f,
) {
    val aspect: AspectRatio get() = AspectRatio.fromId(aspectId)
    val spec: VideoSpec get() = VideoSpec(aspect, durationSeconds.coerceIn(10, 60))
    val hasHtml: Boolean get() = html.isNotBlank()
    val videoStyle: VideoStyle get() = VideoStyle.fromId(style)
    val hasExport: Boolean get() = lastExportAt > 0L && lastExportName.isNotBlank()
    val script: ScriptPlan? get() = if (scriptJson.isBlank()) null else runCatching { ScriptValidator.parse(scriptJson) }.getOrNull()
    val timings: List<SceneTiming> get() = if (timingsJson.isBlank()) emptyList() else runCatching {
        Json { ignoreUnknownKeys = true }.decodeFromString<List<SceneTiming>>(timingsJson)
    }.getOrDefault(emptyList())
    val hasScript: Boolean get() = scriptJson.isNotBlank()
    val subtitleSettings: SubtitleSettings get() = SubtitleSettings(
        style = SubtitleStyle.fromId(subtitleStyle),
        size = SubtitleSize.fromId(subtitleSize),
        position = SubtitlePosition.fromId(subtitlePosition),
        bgOpacity = subtitleBgOpacity,
        highlight = subtitleHighlight,
    ).normalized()
    val musicOptions: MusicOptions get() = MusicOptions(
        enabled = musicEnabled,
        sfxEnabled = sfxEnabled,
        volume = musicVolume,
        style = videoStyle,
    )
}

@Serializable
private data class ProjectFile(val version: Int = ProjectMigration.CURRENT_VERSION, val projects: List<Project> = emptyList())

/**
 * Upgrades project JSON from older versions (v1/v2 with speech narration) to the current schema.
 * Runs on raw JSON before decoding so removed fields never break deserialization.
 */
object ProjectMigration {
    const val CURRENT_VERSION = 3

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    private val removedFields = listOf(
        "narrationMode", "voiceName", "speechRate", "sampleApproved", "framesApproved",
        "sampleAudioPath", "fullAudioPath", "framePaths",
    )

    private val validSubtitleStyles = SubtitleStyle.entries.map { it.id }.toSet()

    /** Migrates a store file or a transfer bundle JSON string. Returns the same string when nothing changes. */
    fun migrate(rawJson: String): String {
        if (rawJson.isBlank()) return rawJson
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return rawJson
        val projects = root["projects"]?.let { runCatching { it.jsonArray }.getOrNull() }
        if (projects == null) {
            if (root.containsKey("id") && root.containsKey("topic")) {
                val migrated = migrateProject(root)
                return json.encodeToString(JsonObject.serializer(), migrated)
            }
            return rawJson
        }
        var changed = false
        val newProjects = projects.map { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@map el
            val m = migrateProject(obj)
            if (m != obj) changed = true
            m
        }
        val version = root["version"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1
        if (!changed && version >= CURRENT_VERSION) return rawJson
        val newRoot = JsonObject(
            root.toMutableMap().apply {
                put("projects", JsonArray(newProjects))
                if (containsKey("version")) put("version", JsonPrimitive(maxOf(version, CURRENT_VERSION)))
            }
        )
        return json.encodeToString(JsonObject.serializer(), newRoot)
    }

    /** Migrates one raw project object. Unknown old fields are dropped. */
    fun migrateProject(obj: JsonObject): JsonObject {
        val out = obj.toMutableMap()

        // Script narration -> subtitle, and timings are rebuilt from the script.
        val scriptRaw = out["scriptJson"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val migratedScript = if (scriptRaw.isBlank()) "" else migrateScriptJson(scriptRaw)
        val scriptChanged = migratedScript != scriptRaw
        val hadLegacyFields = removedFields.any { out.containsKey(it) } || out.containsKey("narrationMode")
        val hasScript = migratedScript.isNotBlank()
        val html = out["html"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val hasHtml = html.isNotBlank()

        val oldNarrationMode = out["narrationMode"]?.jsonPrimitive?.contentOrNull
        val oldStep = out["conversationStep"]?.jsonPrimitive?.contentOrNull
        val exportAt = out["lastExportAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val exportName = out["lastExportName"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val hasExport = exportAt > 0L && exportName.isNotBlank()

        val oldStyle = out["style"]?.jsonPrimitive?.contentOrNull
        val hasStyle = !oldStyle.isNullOrBlank()
        val hasStyleChosen = out["styleChosen"]?.jsonPrimitive?.booleanOrNull
            ?: (hasStyle || hasScript || hasHtml)

        val style = if (hasStyle) VideoStyle.fromId(oldStyle).id else VideoStyle.PIXEL_ART.id
        val subtitleStyleRaw = out["subtitleStyle"]?.jsonPrimitive?.contentOrNull
        val subtitleStyle = when {
            subtitleStyleRaw.isNullOrBlank() -> SubtitleStyle.BAR.id
            subtitleStyleRaw == "pixel" -> SubtitleStyle.BAR.id
            subtitleStyleRaw in validSubtitleStyles -> subtitleStyleRaw
            else -> SubtitleStyle.BAR.id
        }

        // Subtitles, music and sfx defaults for old narration modes.
        val migratedSubtitles = out["subtitlesEnabled"]?.jsonPrimitive?.booleanOrNull ?: when (oldNarrationMode) {
            "both" -> true
            "narration" -> false
            "silent" -> false
            else -> true
        }
        val migratedMusic = out["musicEnabled"]?.jsonPrimitive?.booleanOrNull ?: (oldNarrationMode != "silent")
        val migratedSfx = out["sfxEnabled"]?.jsonPrimitive?.booleanOrNull ?: (oldNarrationMode != "silent")

        val scenarioApproved = out["scenarioApproved"]?.jsonPrimitive?.booleanOrNull
            ?: (hasScript && (out["scenarioApproved"]?.jsonPrimitive?.booleanOrNull ?: hasHtml))
        val animationApproved = out["animationApproved"]?.jsonPrimitive?.booleanOrNull
            ?: (hasHtml && (out["framesApproved"]?.jsonPrimitive?.booleanOrNull ?: true))

        val step = when {
            oldStep == ConversationStep.DONE.id && hasExport -> ConversationStep.DONE.id
            oldStep == ConversationStep.DONE.id -> if (hasHtml) ConversationStep.PREVIEW.id else ConversationStep.SCRIPT.id
            hasHtml -> ConversationStep.PREVIEW.id
            hasScript -> ConversationStep.PREVIEW.id
            else -> ConversationStep.SCRIPT.id
        }

        removedFields.forEach { out.remove(it) }
        out["style"] = JsonPrimitive(style)
        out["styleChosen"] = JsonPrimitive(hasStyleChosen)
        out["scriptJson"] = JsonPrimitive(migratedScript)
        // Old TTS timings are discarded; timings are derived from the script and duration.
        // Current projects keep their timings so backup export/import is lossless.
        val existingTimings = out["timingsJson"]?.jsonPrimitive?.contentOrNull.orEmpty()
        out["timingsJson"] = JsonPrimitive(if (hadLegacyFields || scriptChanged) "" else existingTimings)
        out["subtitlesEnabled"] = JsonPrimitive(migratedSubtitles)
        out["subtitleStyle"] = JsonPrimitive(subtitleStyle)
        if (!out.containsKey("subtitleSize")) out["subtitleSize"] = JsonPrimitive(SubtitleSize.MEDIUM.id)
        if (!out.containsKey("subtitlePosition")) out["subtitlePosition"] = JsonPrimitive(SubtitlePosition.BOTTOM.id)
        if (!out.containsKey("subtitleBgOpacity")) out["subtitleBgOpacity"] = JsonPrimitive(0.55f)
        if (!out.containsKey("subtitleHighlight")) out["subtitleHighlight"] = JsonPrimitive(true)
        out["musicEnabled"] = JsonPrimitive(migratedMusic)
        out["sfxEnabled"] = JsonPrimitive(migratedSfx)
        out["conversationStep"] = JsonPrimitive(step)
        out["scenarioApproved"] = JsonPrimitive(scenarioApproved)
        out["animationApproved"] = JsonPrimitive(animationApproved)
        return JsonObject(out)
    }

    /** Converts old `scenes[].narration` to `scenes[].subtitle` inside a stored script JSON string. */
    fun migrateScriptJson(raw: String): String {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return raw
        val scenesEl = root["scenes"] ?: return raw
        val scenes = runCatching { scenesEl.jsonArray }.getOrNull() ?: return raw
        var changed = false
        val newScenes = scenes.map { el ->
            val scene = runCatching { el.jsonObject }.getOrNull() ?: return@map el
            if (!scene.containsKey("narration")) return@map scene
            changed = true
            val narration = scene["narration"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val subtitle = scene["subtitle"]?.jsonPrimitive?.contentOrNull
            val out = scene.toMutableMap()
            out.remove("narration")
            if (subtitle.isNullOrBlank()) out["subtitle"] = JsonPrimitive(narration)
            JsonObject(out)
        }
        if (!changed) return raw
        val newRoot = JsonObject(root.toMutableMap().apply { put("scenes", JsonArray(newScenes)) })
        return json.encodeToString(JsonObject.serializer(), newRoot)
    }

    /** Returns the current version number of a store file or bundle. */
    fun versionOf(rawJson: String): Int {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return 1
        return root["version"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1
    }
}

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

    fun save(project: Project): Project = synchronized(lock) {
        val all = readAll().toMutableList()
        val index = all.indexOfFirst { it.id == project.id }
        if (index >= 0) all[index] = project else all.add(project)
        writeAll(all)
        project
    }

    fun delete(id: String): Boolean = synchronized(lock) {
        val all = readAll()
        val next = all.filterNot { it.id == id }
        if (next.size == all.size) false else {
            writeAll(next)
            true
        }
    }

    fun deleteAll() = synchronized(lock) {
        file.delete()
        File(dir, "projects.json.tmp").delete()
    }

    private fun readAll(): List<Project> {
        if (!file.exists()) return emptyList()
        val raw = try {
            file.readText()
        } catch (e: Exception) {
            return emptyList()
        }
        if (raw.isBlank()) return emptyList()
        // Back up corrupt files once so the user's data is not lost.
        val migration = try {
            ProjectMigration.migrate(raw)
        } catch (e: Exception) {
            backupCorrupt(raw)
            return emptyList()
        }
        val decoded = try {
            json.decodeFromString<ProjectFile>(migration)
        } catch (e: Exception) {
            backupCorrupt(raw)
            return emptyList()
        }
        // Persist the upgraded file when the format changed.
        if (migration != raw || ProjectMigration.versionOf(raw) < ProjectMigration.CURRENT_VERSION) {
            try {
                writeAll(decoded.projects)
            } catch (_: Exception) {
            }
        }
        return decoded.projects
    }

    private fun backupCorrupt(raw: String) {
        try {
            dir.mkdirs()
            File(dir, "projects.corrupt.${System.currentTimeMillis()}.json").writeText(raw)
        } catch (_: Exception) {
        }
    }

    private fun writeAll(projects: List<Project>) {
        dir.mkdirs()
        val content = json.encodeToString(ProjectFile(ProjectMigration.CURRENT_VERSION, projects))
        val tmp = File(dir, "projects.json.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(file)) {
            file.writeText(content)
            tmp.delete()
        }
    }
}
