package ir.pixelstudio.app.core

import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class GenState(
    val running: Boolean = false,
    val stage: String = "",
    val error: String? = null,
    val notice: String? = null,
)

/**
 * App-scoped LLM work: script writing, animation generation and per-scene regeneration.
 * Jobs run in the application scope and save results into [ProjectRepository], so they keep
 * running when the user leaves the editor or puts the app in the background.
 */
class GenerationManager(
    private val llmClient: LlmClient,
    private val secretStore: SecretStore,
    private val settingsStore: SettingsStore,
    private val repository: ProjectRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _states = MutableStateFlow<Map<String, GenState>>(emptyMap())
    val states: StateFlow<Map<String, GenState>> = _states.asStateFlow()
    private val jobs = ConcurrentHashMap<String, Job>()

    fun stateFor(projectId: String): GenState = _states.value[projectId] ?: GenState()

    fun clearError(projectId: String) {
        val current = stateFor(projectId)
        if (!current.running) _states.value = _states.value - projectId
    }

    fun cancel(projectId: String) {
        jobs.remove(projectId)?.cancel()
    }

    private fun update(projectId: String, state: GenState) {
        _states.value = _states.value + (projectId to state)
    }

    private suspend fun configFor(project: Project): LlmConfig {
        val provider = Provider.fromId(settingsStore.providerId)
        val model = settingsStore.model(provider).trim().ifBlank { project.model }
        val key = secretStore.getKey(provider)
        val base = settingsStore.baseUrl(provider)
        return LlmConfig(
            provider = provider,
            apiKey = key,
            model = model,
            baseUrl = base,
            maxOutputTokens = settingsStore.maxOutputTokens,
        )
    }

    /** Stage 1: write the script plan with fact-check flags. */
    fun startScript(project: Project, aspect: AspectRatio, durationSeconds: Int) {
        if (jobs[project.id]?.isActive == true) return
        update(project.id, GenState(running = true, stage = "در حال نوشتن سناریو…"))
        jobs[project.id] = scope.launch {
            try {
                val cfg = configFor(project)
                when (val res = llmClient.generateScript(cfg, project.topic, aspect, durationSeconds, project.videoStyle)) {
                    is LlmResult.Failure -> update(project.id, GenState(error = res.message))
                    is LlmResult.Success -> {
                        val plan = res.value
                        val now = System.currentTimeMillis()
                        val latest = repository.get(project.id) ?: project
                        repository.save(
                            latest.copy(
                                scriptJson = ScriptValidator.encode(plan),
                                timingsJson = "",
                                title = plan.title.trim().takeIf { it.isNotEmpty() && latest.title.isBlank() } ?: latest.title,
                                providerId = cfg.provider.id,
                                model = cfg.model,
                                // A new script restarts the conversation at the script step and
                                // drops the export result of the previous script.
                                conversationStep = ConversationStep.SCRIPT.id,
                                scenarioApproved = false,
                                animationApproved = false,
                                lastExportName = "",
                                lastExportAt = 0L,
                                lastExportUri = "",
                                lastExportDisplayPath = "",
                                updatedAt = now,
                            ),
                        )
                        update(
                            project.id,
                            GenState(notice = "سناریو آماده است. زیرنویس‌ها و نکته‌های علمی را بررسی کنید، سپس انیمیشن را بسازید."),
                        )
                    }
                }
            } catch (e: CancellationException) {
                update(project.id, GenState(notice = "ساخت سناریو لغو شد."))
                throw e
            } catch (e: Throwable) {
                update(project.id, GenState(error = "خطای غیرمنتظره در ساخت سناریو: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                jobs.remove(project.id, coroutineContext[Job])
            }
        }
    }

    /** Regenerates one scene of the script, keeping the rest. */
    fun regenerateScene(project: Project, plan: ScriptPlan, index: Int, durationSeconds: Int, instruction: String, aspect: AspectRatio) {
        if (jobs[project.id]?.isActive == true) return
        update(project.id, GenState(running = true, stage = "در حال نوشتن دوباره صحنه ${index + 1}…"))
        jobs[project.id] = scope.launch {
            try {
                val cfg = configFor(project)
                when (val res = llmClient.regenerateScene(cfg, plan, index, durationSeconds, instruction, project.videoStyle)) {
                    is LlmResult.Failure -> update(project.id, GenState(error = res.message))
                    is LlmResult.Success -> {
                        val scenes = plan.scenes.toMutableList()
                        if (index !in scenes.indices) {
                            update(project.id, GenState(error = "شماره صحنه نامعتبر است."))
                            return@launch
                        }
                        scenes[index] = res.value
                        val newPlan = plan.copy(scenes = scenes)
                        val latest = repository.get(project.id) ?: project
                        val timings = SceneTimeline.build(newPlan.scenes, latest.durationSeconds.toDouble())
                        val saved = latest.copy(
                            scriptJson = ScriptValidator.encode(newPlan),
                            timingsJson = ScriptValidator.encodeTimings(timings),
                            scenarioApproved = false,
                            animationApproved = false,
                            conversationStep = ConversationStep.SCRIPT.id,
                            lastExportName = "",
                            lastExportAt = 0L,
                            lastExportUri = "",
                            lastExportDisplayPath = "",
                            updatedAt = System.currentTimeMillis(),
                        )
                        repository.save(saved)
                        update(project.id, GenState(notice = "صحنه ${index + 1} عوض شد. برای ادامه سناریو را دوباره تأیید کنید."))
                    }
                }
            } catch (e: CancellationException) {
                update(project.id, GenState(notice = "ساخت دوباره صحنه لغو شد."))
                throw e
            } catch (e: Throwable) {
                update(project.id, GenState(error = "خطای غیرمنتظره: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                jobs.remove(project.id, coroutineContext[Job])
            }
        }
    }

    /**
     * Stage 3: generate the animation HTML from the reviewed script and the measured timings.
     * Generated code is ALWAYS saved into the project, even when contract validation fails,
     * so model output is never lost; the errors are shown next to the code editor.
     */
    fun startAnimation(
        project: Project,
        aspect: AspectRatio,
        durationSeconds: Int,
        plan: ScriptPlan?,
        timings: List<SceneTiming>?,
    ) {
        if (jobs[project.id]?.isActive == true) return
        update(project.id, GenState(running = true, stage = "در حال نوشتن کد انیمیشن…"))
        jobs[project.id] = scope.launch {
            try {
                val cfg = configFor(project)
                val style = project.videoStyle
                val res = llmClient.generateHtml(
                    config = cfg,
                    topic = project.topic,
                    aspect = aspect,
                    durationSeconds = durationSeconds,
                    plan = plan,
                    timings = timings,
                    expectedDurationSeconds = durationSeconds.toDouble(),
                    style = style,
                )
                when (res) {
                    is LlmResult.Failure -> update(project.id, GenState(error = res.message))
                    is LlmResult.Success -> {
                        val outcome = res.value
                        val latest = repository.get(project.id) ?: project
                        val now = System.currentTimeMillis()
                        var updated = ProjectOps.setHtml(latest, outcome.html, "قبل از ساخت انیمیشن", now)
                        updated = updated.copy(
                            providerId = cfg.provider.id,
                            model = cfg.model,
                            scriptJson = plan?.let { ScriptValidator.encode(it) } ?: latest.scriptJson,
                            timingsJson = if (timings.isNullOrEmpty()) latest.timingsJson else ScriptValidator.encodeTimings(timings),
                            animationApproved = false,
                            conversationStep = ConversationStep.PREVIEW.id,
                            updatedAt = now,
                        )
                        repository.save(updated)
                        val notes = ArrayList<String>()
                        if (outcome.repairRounds > 0 && outcome.valid) notes += "کد در ${outcome.repairRounds} دور اصلاح خودکار درست شد."
                        if (outcome.truncated) notes += "پاسخ مدل به سقف طول رسید؛ اگر کد ناقص است سقف خروجی را در تنظیمات بیشتر کنید یا دوباره بسازید."
                        val errors = if (outcome.valid) null else "کد تولیدشده با قرارداد اپ سازگار نیست (ذخیره شد تا از دست نرود):\n${outcome.errors.joinToString("\n")}"
                        update(project.id, GenState(error = errors, notice = notes.joinToString(" ").ifBlank { if (outcome.valid) "انیمیشن ساخته شد." else null }))
                    }
                }
            } catch (e: CancellationException) {
                update(project.id, GenState(notice = "ساخت انیمیشن لغو شد."))
                throw e
            } catch (e: Throwable) {
                update(project.id, GenState(error = "خطای غیرمنتظره در ساخت انیمیشن: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                jobs.remove(project.id, coroutineContext[Job])
            }
        }
    }
}
