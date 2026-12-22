package ir.pixelstudio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.Project
import ir.pixelstudio.app.core.ProjectOps
import ir.pixelstudio.app.core.ProjectStore
import ir.pixelstudio.app.core.Provider
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import java.util.UUID

sealed interface Screen {
    data object Home : Screen
    data class Editor(val projectId: String, val autoGenerate: Boolean) : Screen
    data object Settings : Screen
}

@Composable
fun AppRoot(
    projectStore: ProjectStore,
    secretStore: SecretStore,
    settingsStore: SettingsStore,
    llmClient: LlmClient,
    exportManager: ExportManager,
) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var projects by remember { mutableStateOf(projectStore.list()) }

    fun refresh() {
        projects = projectStore.list()
    }

    fun save(project: Project): Project {
        val saved = projectStore.save(project)
        refresh()
        return saved
    }

    when (val s = screen) {
        is Screen.Home -> RootScaffold(
            selectedIndex = 0,
            onSelect = { if (it == 1) screen = Screen.Settings },
        ) { padding ->
            HomeScreen(
                projects = projects,
                modifier = Modifier.padding(padding),
                onCreateProject = { topic, aspect, duration ->
                    val now = System.currentTimeMillis()
                    val provider = Provider.fromId(settingsStore.providerId)
                    val created = Project(
                        id = UUID.randomUUID().toString(),
                        title = OutputNaming.titleFromTopic(topic),
                        topic = topic.trim(),
                        html = "",
                        aspectId = aspect.id,
                        durationSeconds = duration,
                        providerId = provider.id,
                        model = settingsStore.model(provider).trim(),
                        createdAt = now,
                        updatedAt = now,
                    )
                    save(created)
                    screen = Screen.Editor(created.id, true)
                },
                onOpenProject = { screen = Screen.Editor(it.id, false) },
                onRenameProject = { p, title ->
                    save(ProjectOps.rename(p, title, System.currentTimeMillis()))
                },
                onDuplicateProject = { p ->
                    save(ProjectOps.duplicate(p, UUID.randomUUID().toString(), System.currentTimeMillis()))
                },
                onDeleteProject = { p ->
                    projectStore.delete(p.id)
                    refresh()
                },
            )
        }

        is Screen.Editor -> {
            val initial = remember(s.projectId) { projectStore.get(s.projectId) }
            if (initial == null) {
                // Project was deleted; go back safely.
                LaunchedEffect(Unit) { screen = Screen.Home }
            } else {
                BackHandler {
                    if (exportManager.isActive()) exportManager.cancel()
                    refresh()
                    screen = Screen.Home
                }
                EditorScreen(
                    initialProject = initial,
                    autoGenerate = s.autoGenerate,
                    secretStore = secretStore,
                    settingsStore = settingsStore,
                    llmClient = llmClient,
                    exportManager = exportManager,
                    onSave = { save(it) },
                    onOpenSettings = {
                        refresh()
                        screen = Screen.Settings
                    },
                    onBack = {
                        if (exportManager.isActive()) exportManager.cancel()
                        refresh()
                        screen = Screen.Home
                    },
                )
            }
        }

        is Screen.Settings -> {
            BackHandler { screen = Screen.Home }
            RootScaffold(
                selectedIndex = 1,
                onSelect = { if (it == 0) screen = Screen.Home },
            ) { padding ->
                SettingsScreen(
                    secretStore = secretStore,
                    settingsStore = settingsStore,
                    llmClient = llmClient,
                    modifier = Modifier.padding(padding),
                )
            }
        }
    }
}

/** One simple bottom NavBar with two destinations. Editor screens hide it and use a back arrow. */
@Composable
private fun RootScaffold(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                NavigationBarItem(
                    selected = selectedIndex == 0,
                    onClick = { onSelect(0) },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("خانه") },
                )
                NavigationBarItem(
                    selected = selectedIndex == 1,
                    onClick = { onSelect(1) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("تنظیمات") },
                )
            }
        },
    ) { padding -> content(padding) }
}
