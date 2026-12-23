package ir.pixelstudio.app.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * In-memory project list backed by [ProjectStore].
 * State is updated immediately for the UI; all disk writes run off the main thread on one
 * serialized worker, so typing in the editor never blocks the UI or races the JSON file.
 */
class ProjectRepository(private val store: ProjectStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _projects = MutableStateFlow(store.list())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()
    private val ops = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (op in ops) {
                try {
                    op()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun get(id: String): Project? = _projects.value.firstOrNull { it.id == id }

    fun save(project: Project): Project {
        val merged = (_projects.value.filterNot { it.id == project.id } + project)
            .sortedByDescending { it.updatedAt }
        _projects.value = merged
        ops.trySend { store.save(project) }
        return project
    }

    fun saveAll(projects: List<Project>): List<Project> {
        projects.forEach { save(it) }
        return projects
    }

    fun delete(id: String) {
        _projects.value = _projects.value.filterNot { it.id == id }
        ops.trySend { store.delete(id) }
    }

    /** Waits until every queued write reached the disk. Used by tests and before app shutdown. */
    suspend fun flush() {
        val done = CompletableDeferred<Unit>()
        ops.send { done.complete(Unit) }
        done.await()
    }

    /** Re-reads the file. Useful after an import or if data changed outside the UI. */
    suspend fun reload() {
        val done = CompletableDeferred<Unit>()
        ops.send {
            _projects.value = store.list()
            done.complete(Unit)
        }
        done.await()
    }
}
