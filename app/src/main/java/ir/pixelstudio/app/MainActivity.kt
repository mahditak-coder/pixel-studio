package ir.pixelstudio.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.ProjectStore
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import ir.pixelstudio.app.ui.AppRoot
import ir.pixelstudio.app.ui.PixelStudioTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var projectStore: ProjectStore
    private lateinit var secretStore: SecretStore
    private lateinit var settingsStore: SettingsStore
    private lateinit var llmClient: LlmClient
    private lateinit var exportManager: ExportManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        projectStore = ProjectStore(File(filesDir, "projects"))
        secretStore = SecretStore(this)
        settingsStore = SettingsStore(this)
        llmClient = LlmClient()
        exportManager = ExportManager(this)

        setContent {
            PixelStudioTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AppRoot(
                        projectStore = projectStore,
                        secretStore = secretStore,
                        settingsStore = settingsStore,
                        llmClient = llmClient,
                        exportManager = exportManager,
                    )
                }
            }
        }
    }
}
