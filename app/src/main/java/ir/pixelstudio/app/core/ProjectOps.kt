package ir.pixelstudio.app.core

/**
 * Pure project edit rules used by the UI. Keeping them here makes every project change testable on the JVM.
 * Each function returns a new Project; nothing here touches Android or the file system.
 */
object ProjectOps {
    const val HISTORY_LIMIT = 10

    const val CODE_EDIT_NOTE = "قبل از ویرایش کد"
    const val CODE_EDIT_COALESCE_MS = 60_000L

    /**
     * Sets new HTML and pushes the previous non-empty HTML into history. Same HTML only bumps updatedAt.
     * When [coalesceWindowMs] > 0 and the newest history entry has the same [note] and is younger,
     * the original pre-edit version is kept once instead of flooding history on every keystroke pause.
     */
    fun setHtml(
        project: Project,
        newHtml: String,
        note: String,
        now: Long,
        coalesceWindowMs: Long = 0L,
    ): Project {
        if (newHtml == project.html) return project.copy(updatedAt = now)
        val top = project.htmlHistory.firstOrNull()
        val canCoalesce = coalesceWindowMs > 0L && project.html.isNotBlank() && top != null &&
            top.note == note && now - top.savedAt in 0..coalesceWindowMs
        val history = if (canCoalesce) {
            project.htmlHistory.take(HISTORY_LIMIT)
        } else {
            buildList {
                if (project.html.isNotBlank()) {
                    add(CodeVersion(savedAt = now, html = project.html, note = note))
                }
                addAll(project.htmlHistory)
            }.take(HISTORY_LIMIT)
        }
        return project.copy(html = newHtml, htmlHistory = history, updatedAt = now)
    }

    /** Restores a history entry by index. The current HTML is archived first, so nothing is lost. */
    fun restoreVersion(project: Project, index: Int, now: Long): Project {
        val version = project.htmlHistory.getOrNull(index) ?: return project
        val remaining = project.htmlHistory.toMutableList().also { it.removeAt(index) }
        val history = buildList {
            if (project.html.isNotBlank()) {
                add(
                    CodeVersion(
                        savedAt = project.updatedAt.takeIf { it > 0L } ?: now,
                        html = project.html,
                        note = "قبل از برگشت به نسخه",
                    ),
                )
            }
            addAll(remaining)
        }.take(HISTORY_LIMIT)
        return project.copy(html = version.html, htmlHistory = history, updatedAt = now)
    }

    fun rename(project: Project, newTitle: String, now: Long): Project {
        val clean = newTitle.trim().replace(Regex("\\s+"), " ").take(60)
        if (clean.isEmpty()) return project
        return project.copy(title = clean, updatedAt = now)
    }

    /** Copies a project without its export record, conversation media or old history (the copy starts clean). */
    fun duplicate(project: Project, newId: String, now: Long): Project = project.copy(
        id = newId,
        title = ((project.title.trim().ifBlank { "پروژه" }) + " (کپی)").take(60),
        htmlHistory = emptyList(),
        lastExportName = "",
        lastExportAt = 0L,
        lastExportUri = "",
        lastExportDisplayPath = "",
        conversationStep = ConversationStep.SCENARIO.id,
        scenarioApproved = false,
        sampleApproved = false,
        framesApproved = false,
        sampleAudioPath = "",
        fullAudioPath = "",
        framePaths = emptyList(),
        createdAt = now,
        updatedAt = now,
    )

    /** Chips map onto the three narration modes: narration off = silent, subtitles need narration. */
    fun setNarrationOn(project: Project, on: Boolean, now: Long): Project {
        val mode = when {
            !on -> NarrationMode.SILENT
            project.narration.subtitlesOn -> NarrationMode.NARRATION_AND_SUBTITLES
            else -> NarrationMode.NARRATION_ONLY
        }
        return project.copy(narrationMode = mode.id, updatedAt = now)
    }

    fun setSubtitlesOn(project: Project, on: Boolean, now: Long): Project {
        val mode = if (on) NarrationMode.NARRATION_AND_SUBTITLES else NarrationMode.NARRATION_ONLY
        return project.copy(narrationMode = mode.id, updatedAt = now)
    }

    fun recordExport(
        project: Project,
        fileName: String,
        now: Long,
        uri: String = "",
        displayPath: String = "",
        conversationStep: String = "",
    ): Project = project.copy(
        lastExportName = fileName,
        lastExportAt = now,
        lastExportUri = uri.ifBlank { project.lastExportUri },
        lastExportDisplayPath = displayPath.ifBlank { project.lastExportDisplayPath },
        conversationStep = conversationStep.ifBlank { project.conversationStep },
        updatedAt = now,
    )

    /** Inline scenario edit: saves immediately and invalidates anything built from the old text. */
    fun updateScenarioNarration(project: Project, index: Int, narration: String, now: Long): Project {
        val plan = project.script ?: return project
        if (index !in plan.scenes.indices) return project
        val scenes = plan.scenes.toMutableList()
        scenes[index] = scenes[index].copy(narration = narration)
        return project.copy(
            scriptJson = ScriptValidator.encode(plan.copy(scenes = scenes)),
            timingsJson = "",
            sampleAudioPath = "",
            fullAudioPath = "",
            framePaths = emptyList(),
            scenarioApproved = false,
            sampleApproved = false,
            framesApproved = false,
            conversationStep = ConversationStep.SCENARIO.id,
            lastExportName = "",
            lastExportAt = 0L,
            lastExportUri = "",
            lastExportDisplayPath = "",
            updatedAt = now,
        )
    }

    /** Saves the reviewed scenario (trimmed per scene) and opens the voice sample step. */
    fun approveScenario(project: Project, plan: ScriptPlan, now: Long): Project {
        val cleanPlan = plan.copy(scenes = plan.scenes.map { it.copy(narration = it.narration.trim()) })
        // Old animation code belongs to the old script; keep it in history and build fresh code later.
        val archived = setHtml(project, "", "قبل از تغییر سناریو", now)
        return archived.copy(
            scriptJson = ScriptValidator.encode(cleanPlan),
            timingsJson = "",
            sampleAudioPath = "",
            fullAudioPath = "",
            framePaths = emptyList(),
            scenarioApproved = true,
            sampleApproved = false,
            framesApproved = false,
            conversationStep = ConversationStep.SAMPLE.id,
            lastExportName = "",
            lastExportAt = 0L,
            lastExportUri = "",
            lastExportDisplayPath = "",
            updatedAt = now,
        )
    }

    fun setSampleAudio(project: Project, path: String, now: Long): Project =
        project.copy(sampleAudioPath = path, conversationStep = ConversationStep.SAMPLE.id, updatedAt = now)

    /** Approves the sample; the full narration is built next under the same step. */
    fun approveSample(project: Project, now: Long): Project = project.copy(
        sampleApproved = true,
        conversationStep = ConversationStep.FULL_AUDIO.id,
        updatedAt = now,
    )

    /** Stores the full narration timeline and WAV, then opens the frame step. */
    fun setFullNarration(project: Project, timingsJson: String, fullAudioPath: String, now: Long): Project = project.copy(
        timingsJson = timingsJson,
        fullAudioPath = fullAudioPath,
        framePaths = emptyList(),
        framesApproved = false,
        conversationStep = ConversationStep.FRAMES.id,
        updatedAt = now,
    )

    fun setFrames(project: Project, paths: List<String>, now: Long): Project = project.copy(
        framePaths = paths.take(ConversationFlow.FRAME_LABELS.size),
        framesApproved = false,
        conversationStep = ConversationStep.FRAMES.id,
        updatedAt = now,
    )

    fun approveFrames(project: Project, now: Long): Project = project.copy(
        framesApproved = true,
        conversationStep = ConversationStep.PREVIEW.id,
        updatedAt = now,
    )

    /** A manual code edit invalidates the captured frames; the next frame build recaptures them. */
    fun invalidateFrames(project: Project, now: Long): Project = project.copy(
        framePaths = emptyList(),
        framesApproved = false,
        conversationStep = ConversationStep.FRAMES.id,
        updatedAt = now,
    )

    /** Real search over title and topic. Blank query returns the list unchanged. */
    fun filtered(projects: List<Project>, query: String): List<Project> {
        val q = query.trim()
        if (q.isEmpty()) return projects
        return projects.filter {
            it.title.contains(q, ignoreCase = true) || it.topic.contains(q, ignoreCase = true)
        }
    }
}

/** Short ready-made science topics for the composer chips. */
object TopicSuggestions {
    val ALL: List<String> = listOf(
        "چرا آتشفشان فوران می‌کند",
        "فتوسنتز در گیاهان",
        "چرخه آب در طبیعت",
        "سیاه‌چاله چیست",
        "گردش خون در بدن",
        "زندگی زنبور عسل",
        "منظومه شمسی",
        "چرا آسمان آبی است",
    )
}
