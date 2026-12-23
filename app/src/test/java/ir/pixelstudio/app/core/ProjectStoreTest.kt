package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

class ProjectStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun sample(id: String, title: String, updatedAt: Long) = Project(
        id = id,
        title = title,
        topic = "موضوع $title",
        html = ContractValidatorTest.VALID_HTML,
        aspectId = AspectRatio.TALL.id,
        durationSeconds = 30,
        providerId = Provider.GROQ.id,
        model = "llama-3.3-70b-versatile",
        createdAt = updatedAt,
        updatedAt = updatedAt,
    )

    @Test
    fun saveAndReload_acrossInstances() {
        val dir = temp.newFolder("projects")
        val store1 = ProjectStore(dir)
        assertTrue(store1.list().isEmpty())

        store1.save(sample("a", "آتشفشان", 1000))
        store1.save(sample("b", "فتوسنتز", 2000))

        // New instance simulates app restart.
        val store2 = ProjectStore(dir)
        val all = store2.list()
        assertEquals(2, all.size)
        // Newest first.
        assertEquals("b", all[0].id)
        val a = store2.get("a")
        assertNotNull(a)
        assertEquals("آتشفشان", a!!.title)
        assertEquals(ContractValidatorTest.VALID_HTML, a.html)
        assertEquals("9:16", a.aspectId)
        assertEquals(Provider.GROQ.id, a.providerId)
        assertEquals("llama-3.3-70b-versatile", a.model)
        assertEquals(30, a.durationSeconds)
    }

    @Test
    fun updateExisting_replacesNotDuplicates() {
        val store = ProjectStore(temp.newFolder("p"))
        store.save(sample("a", "قدیمی", 1000))
        store.save(sample("a", "جدید", 2000))
        assertEquals(1, store.list().size)
        assertEquals("جدید", store.get("a")!!.title)
    }

    @Test
    fun deleteRemovesProject() {
        val store = ProjectStore(temp.newFolder("p"))
        store.save(sample("a", "x", 1))
        store.save(sample("b", "y", 2))
        assertTrue(store.delete("a"))
        assertFalse(store.delete("a"))
        assertNull(store.get("a"))
        assertEquals(1, store.list().size)
        assertEquals("b", store.list().first().id)
    }

    @Test
    fun noProjectLimit() {
        val dir = temp.newFolder("p")
        val store = ProjectStore(dir)
        for (i in 0 until 250) {
            store.save(sample("id-$i", "پروژه $i", i.toLong()))
        }
        assertEquals(250, store.list().size)
        assertEquals(250, ProjectStore(dir).list().size)
    }

    @Test
    fun subtitleAndMusicSettings_areSavedPerProject() {
        val dir = temp.newFolder("p")
        val store = ProjectStore(dir)
        val a = sample("a", "اول", 1).copy(
            subtitlesEnabled = false,
            subtitleStyle = "bold",
            subtitleSize = "lg",
            subtitlePosition = "top",
            subtitleBgOpacity = 0.8f,
            subtitleHighlight = false,
            musicEnabled = false,
            sfxEnabled = false,
            musicVolume = 0.5f,
        )
        val b = sample("b", "دوم", 2)
        store.save(a)
        store.save(b)

        val reloaded = ProjectStore(dir)
        val ra = reloaded.get("a")!!
        assertFalse(ra.subtitlesEnabled)
        assertEquals("bold", ra.subtitleStyle)
        assertEquals("lg", ra.subtitleSize)
        assertEquals("top", ra.subtitlePosition)
        assertEquals(0.8f, ra.subtitleBgOpacity, 0.0001f)
        assertFalse(ra.subtitleHighlight)
        assertFalse(ra.musicEnabled)
        assertFalse(ra.sfxEnabled)
        assertEquals(0.5f, ra.musicVolume, 0.0001f)
        val rb = reloaded.get("b")!!
        assertTrue(rb.subtitlesEnabled)
        assertEquals("bar", rb.subtitleStyle)
        assertEquals("md", rb.subtitleSize)
        assertEquals("bottom", rb.subtitlePosition)
        assertEquals(0.55f, rb.subtitleBgOpacity, 0.0001f)
        assertTrue(rb.subtitleHighlight)
        assertTrue(rb.musicEnabled)
        assertTrue(rb.sfxEnabled)
        assertEquals(0.20f, rb.musicVolume, 0.0001f)
    }

    @Test
    fun oldNarrationSettings_areMigratedToSubtitleAndMusicDefaults() {
        val dir = temp.newFolder("p")
        val raw = """
            {"version":2,"projects":[
              {"id":"old-silent","title":"بی‌صدا","topic":"موضوع","html":"<html></html>","aspectId":"9:16","durationSeconds":30,
               "providerId":"gemini","model":"m","narrationMode":"silent","voiceName":"fa-ir-x-fa-local","speechRate":1.25,
               "subtitleStyle":"pixel","sampleApproved":true,"framesApproved":true,"sampleAudioPath":"/x/a.wav","fullAudioPath":"/x/b.wav",
               "framePaths":["/x/1.png"],"conversationStep":"done","createdAt":1,"updatedAt":2},
              {"id":"old-both","title":"همه","topic":"موضوع","html":"<html></html>","aspectId":"9:16","durationSeconds":30,
               "providerId":"gemini","model":"m","narrationMode":"both","voiceName":"x","speechRate":1.0,
               "createdAt":3,"updatedAt":4}
            ]}
        """.trimIndent()
        val file = java.io.File(dir, "projects.json")
        file.writeText(raw)

        val store = ProjectStore(dir)
        val all = store.list()
        assertEquals(2, all.size)

        val silent = store.get("old-silent")!!
        assertFalse(silent.subtitlesEnabled)
        assertFalse(silent.musicEnabled)
        assertFalse(silent.sfxEnabled)
        assertEquals("bar", silent.subtitleStyle)
        assertEquals("md", silent.subtitleSize)
        assertEquals("bottom", silent.subtitlePosition)
        assertEquals(0.55f, silent.subtitleBgOpacity, 0.0001f)
        assertTrue(silent.subtitleHighlight)
        assertEquals(0.20f, silent.musicVolume, 0.0001f)
        assertEquals("pixel_art", silent.style)
        assertEquals(VideoStyle.PIXEL_ART, silent.videoStyle)

        val both = store.get("old-both")!!
        assertTrue(both.subtitlesEnabled)
        assertTrue(both.musicEnabled)
        assertTrue(both.sfxEnabled)
        assertEquals("bar", both.subtitleStyle)

        // The migrated file was rewritten on disk in the new schema.
        val rewritten = file.readText()
        assertTrue(rewritten, rewritten.contains("\"version\":3"))
        assertFalse(rewritten.contains("narrationMode"))
        assertFalse(rewritten.contains("voiceName"))
        assertFalse(rewritten.contains("speechRate"))
        assertFalse(rewritten.contains("sampleAudioPath"))
        assertFalse(rewritten.contains("fullAudioPath"))
        assertFalse(rewritten.contains("framePaths"))
        assertFalse(rewritten.contains("sampleApproved"))
        assertFalse(rewritten.contains("framesApproved"))
        assertEquals(3, ProjectMigration.versionOf(rewritten))
    }

    @Test
    fun migration_mapsOldNarrationModeAndScriptNarration() {
        val raw = """
            {"version":2,"projects":[{
              "id":"p","title":"عنوان","topic":"موضوع","html":"",
              "scriptJson":"{\"title\":\"ت\",\"scenes\":[{\"narration\":\"جمله اول\",\"visual\":\"v\"}]}",
              "narrationMode":"narration","voiceName":"v","speechRate":1.1,"conversationStep":"frames",
              "createdAt":1,"updatedAt":2
            }]}
        """.trimIndent()
        val migrated = ProjectMigration.migrate(raw)
        assertEquals(3, ProjectMigration.versionOf(migrated))
        assertFalse(migrated.contains("narrationMode"))
        val project = kotlinx.serialization.json.Json.parseToJsonElement(migrated)
            .let { it as kotlinx.serialization.json.JsonObject }
            .getValue("projects") as kotlinx.serialization.json.JsonArray
        val first = project.single() as kotlinx.serialization.json.JsonObject
        val scriptJson = first.getValue("scriptJson").jsonPrimitive.content
        assertTrue(scriptJson, scriptJson.contains("\"subtitle\":\"جمله اول\""))
        assertFalse(scriptJson, scriptJson.contains("\"narration\""))
        // narration-only mode: no subtitles, music and sfx stay on.
        assertEquals(false, first.getValue("subtitlesEnabled").jsonPrimitive.booleanOrNull)
        assertEquals(true, first.getValue("musicEnabled").jsonPrimitive.booleanOrNull)
        assertEquals(true, first.getValue("sfxEnabled").jsonPrimitive.booleanOrNull)
    }

    @Test
    fun corruptFileDoesNotCrashAndIsBackedUp() {
        val dir = temp.newFolder("p")
        java.io.File(dir, "projects.json").writeText("{not valid json")
        val store = ProjectStore(dir)
        assertTrue(store.list().isEmpty())
        val backups = dir.listFiles()?.filter { it.name.startsWith("projects.corrupt.") } ?: emptyList()
        assertEquals(1, backups.size)
        // Store still works after corruption.
        store.save(sample("a", "x", 1))
        assertEquals(1, store.list().size)
    }
}
