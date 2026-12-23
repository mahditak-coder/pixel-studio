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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ir.pixelstudio.app.core.AspectRatio
import ir.pixelstudio.app.core.ConversationStep
import ir.pixelstudio.app.core.GenerationManager
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.Project
import ir.pixelstudio.app.core.ProjectOps
import ir.pixelstudio.app.core.ProjectRepository
import ir.pixelstudio.app.core.ProjectTransfer
import ir.pixelstudio.app.core.Provider
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.render.ExportState
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import java.util.UUID

sealed interface Screen {
    data object Home : Screen
    data class Editor(val projectId: String, val autoStartScript: Boolean) : Screen
    data object Settings : Screen
}

@Composable
fun AppRoot(
    repository: ProjectRepository,
    secretStore: SecretStore,
    settingsStore: SettingsStore,
    llmClient: LlmClient,
    exportManager: ExportManager,
    generationManager: GenerationManager,
) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    val projects by repository.projects.collectAsState()
    val exportState by exportManager.state.collectAsState()

    // Record the exported file on the project even when the user left the editor meanwhile.
    LaunchedEffect(Unit) {
        exportManager.state.collect { st ->
            if (st is ExportState.Done && st.projectId.isNotBlank()) {
                val p = repository.get(st.projectId)
                if (p != null && (
                        p.lastExportName != st.fileName ||
                            p.lastExportUri != st.uri.toString() ||
                            p.conversationStep != ConversationStep.DONE.id
                            )
                ) {
                    repository.save(
                        ProjectOps.recordExport(
                            project = p,
                            fileName = st.fileName,
                            now = System.currentTimeMillis(),
                            uri = st.uri.toString(),
                            displayPath = st.displayPath,
                            conversationStep = ConversationStep.DONE.id,
                        ),
                    )
                }
            }
        }
    }

    when (val s = screen) {
        is Screen.Home -> RootScaffold(
            selectedIndex = 0,
            onSelect = { if (it == 1) screen = Screen.Settings },
        ) { padding ->
            HomeScreen(
                projects = projects,
                exportState = exportState,
                activeExportProjectId = exportManager.activeProject(),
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
                    repository.save(created)
                    screen = Screen.Editor(created.id, true)
                },
                onOpenProject = { screen = Screen.Editor(it.id, false) },
                onRenameProject = { p, title ->
                    repository.save(ProjectOps.rename(p, title, System.currentTimeMillis()))
                },
                onDuplicateProject = { p ->
                    repository.save(ProjectOps.duplicate(p, UUID.randomUUID().toString(), System.currentTimeMillis()))
                },
                onDeleteProject = { p -> repository.delete(p.id) },
                onExportProjects = { ProjectTransfer.exportJson(repository.projects.value, System.currentTimeMillis()) },
                onImportProjects = { raw ->
                    val result = ProjectTransfer.importJson(
                        raw = raw,
                        existingIds = repository.projects.value.map { it.id }.toSet(),
                        now = System.currentTimeMillis(),
                    )
                    result.projects.forEach { repository.save(it) }
                    result.message
                },
            )
        }

        is Screen.Editor -> {
            val project = projects.firstOrNull { it.id == s.projectId }
            if (project == null) {
                LaunchedEffect(Unit) { screen = Screen.Home }
            } else {
                BackHandler {
                    screen = Screen.Home
                }
                EditorScreen(
                    project = project,
                    autoStartScript = s.autoStartScript,
                    secretStore = secretStore,
                    settingsStore = settingsStore,
                    llmClient = llmClient,
                    exportManager = exportManager,
                    generationManager = generationManager,
                    onSave = { repository.save(it) },
                    onOpenSettings = { screen = Screen.Settings },
                    onBack = { screen = Screen.Home },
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
