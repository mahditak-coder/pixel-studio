package ir.pixelstudio.app

import android.app.Application
import ir.pixelstudio.app.core.GenerationManager
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.ProjectRepository
import ir.pixelstudio.app.core.ProjectStore
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import java.io.File

/** Application-wide singletons: projects, settings and work that outlives screens. */
class PixelStudioApp : Application() {
    lateinit var repository: ProjectRepository
        private set
    lateinit var secretStore: SecretStore
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var llmClient: LlmClient
        private set
    lateinit var exportManager: ExportManager
        private set
    lateinit var generationManager: GenerationManager
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ProjectRepository(ProjectStore(File(filesDir, "projects")))
        secretStore = SecretStore(this)
        settingsStore = SettingsStore(this)
        llmClient = LlmClient()
        exportManager = ExportManager(this)
        generationManager = GenerationManager(llmClient, secretStore, settingsStore, repository)
    }
}
