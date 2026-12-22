package ir.pixelstudio.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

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
        assertEquals(1, store.count())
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
        assertEquals(1, store.count())
        assertEquals("b", store.list().first().id)
    }

    @Test
    fun noProjectLimit() {
        val dir = temp.newFolder("p")
        val store = ProjectStore(dir)
        for (i in 0 until 250) {
            store.save(sample("id-$i", "پروژه $i", i.toLong()))
        }
        assertEquals(250, store.count())
        assertEquals(250, ProjectStore(dir).list().size)
    }

    @Test
    fun narrationSettings_areSavedPerProject() {
        val dir = temp.newFolder("p")
        val store = ProjectStore(dir)
        val a = sample("a", "اول", 1).copy(
            narrationMode = NarrationMode.SILENT.id,
            voiceName = "fa-ir-x-fa-local",
            speechRate = 1.25f,
        )
        val b = sample("b", "دوم", 2)
        store.save(a)
        store.save(b)

        val reloaded = ProjectStore(dir)
        val ra = reloaded.get("a")!!
        assertEquals(NarrationMode.SILENT, ra.narration)
        assertEquals("fa-ir-x-fa-local", ra.voiceName)
        assertEquals(1.25f, ra.speechRate, 0.0001f)
        val rb = reloaded.get("b")!!
        assertEquals(NarrationMode.NARRATION_AND_SUBTITLES, rb.narration)
        assertEquals("", rb.voiceName)
        assertEquals(1.0f, rb.speechRate, 0.0001f)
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
        assertEquals(1, store.count())
    }
}
