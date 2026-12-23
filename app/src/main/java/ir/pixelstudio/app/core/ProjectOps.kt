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
        return project.copy(html = version.html, htmlHistory = history, animationApproved = false, updatedAt = now)
    }

    fun rename(project: Project, newTitle: String, now: Long): Project {
        val clean = newTitle.trim().replace(Regex("\\s+"), " ").take(60)
        if (clean.isEmpty()) return project
        return project.copy(title = clean, updatedAt = now)
    }

    /** Copies a project without its export record, approvals or old history (the copy starts clean). */
    fun duplicate(project: Project, newId: String, now: Long): Project = project.copy(
        id = newId,
        title = ((project.title.trim().ifBlank { "پروژه" }) + " (کپی)").take(60),
        htmlHistory = emptyList(),
        lastExportName = "",
        lastExportAt = 0L,
        lastExportUri = "",
        lastExportDisplayPath = "",
        styleChosen = false,
        conversationStep = ConversationStep.STYLE.id,
        scenarioApproved = false,
        animationApproved = false,
        createdAt = now,
        updatedAt = now,
    )

    /** Picks the visual style and moves the project to the script step. */
    fun setStyle(project: Project, style: VideoStyle, now: Long): Project =
        project.copy(style = style.id, styleChosen = true, conversationStep = ConversationStep.SCRIPT.id, updatedAt = now)

    /** Stores a freshly generated script draft (not approved yet). */
    fun setScript(project: Project, plan: ScriptPlan, now: Long): Project = project.copy(
        scriptJson = ScriptValidator.encode(plan),
        scenarioApproved = false,
        updatedAt = now,
    )

    /** Saves the reviewed script (trimmed subtitles) and builds scene timings for the project duration. */
    fun approveScenario(project: Project, plan: ScriptPlan, now: Long): Project {
        val cleanPlan = plan.copy(
            title = plan.title.trim(),
            scenes = plan.scenes.map { it.copy(subtitle = it.subtitle.trim(), visual = it.visual.trim()) },
        )
        val timings = SceneTimeline.build(cleanPlan.scenes, project.durationSeconds.toDouble())
        // Old animation code belongs to the old script; keep it in history and build fresh code later.
        val archived = setHtml(project, "", "قبل از تغییر سناریو", now)
        return archived.copy(
            scriptJson = ScriptValidator.encode(cleanPlan),
            timingsJson = ScriptValidator.encodeTimings(timings),
            scenarioApproved = true,
            animationApproved = false,
            conversationStep = ConversationStep.ANIMATION.id,
            lastExportName = "",
            lastExportAt = 0L,
            lastExportUri = "",
            lastExportDisplayPath = "",
            updatedAt = now,
        )
    }

    /**
     * Inline subtitle edit: saves immediately, rebuilds timings and invalidates the animation built
     * from the old text.
     */
    fun updateSceneSubtitle(project: Project, index: Int, subtitle: String, now: Long): Project {
        val plan = project.script ?: return project
        if (index !in plan.scenes.indices) return project
        val scenes = plan.scenes.toMutableList()
        scenes[index] = scenes[index].copy(subtitle = subtitle.trim())
        val newPlan = plan.copy(scenes = scenes)
        val timings = SceneTimeline.build(newPlan.scenes, project.durationSeconds.toDouble())
        val archived = setHtml(project, "", "قبل از ویرایش زیرنویس سناریو", now)
        return archived.copy(
            scriptJson = ScriptValidator.encode(newPlan),
            timingsJson = ScriptValidator.encodeTimings(timings),
            scenarioApproved = false,
            animationApproved = false,
            conversationStep = ConversationStep.SCRIPT.id,
            lastExportName = "",
            lastExportAt = 0L,
            lastExportUri = "",
            lastExportDisplayPath = "",
            updatedAt = now,
        )
    }

    /** Inline visual description edit for one scene; keeps the script approved state. */
    fun updateSceneVisual(project: Project, index: Int, visual: String, now: Long): Project {
        val plan = project.script ?: return project
        if (index !in plan.scenes.indices) return project
        val scenes = plan.scenes.toMutableList()
        scenes[index] = scenes[index].copy(visual = visual.trim())
        return project.copy(
            scriptJson = ScriptValidator.encode(plan.copy(scenes = scenes)),
            animationApproved = false,
            updatedAt = now,
        )
    }

    /** Rebuilds timings after a duration change. */
    fun setDuration(project: Project, seconds: Int, now: Long): Project {
        val d = seconds.coerceIn(10, 60)
        val plan = project.script
        val timings = if (plan == null) "" else ScriptValidator.encodeTimings(SceneTimeline.build(plan.scenes, d.toDouble()))
        return project.copy(
            durationSeconds = d,
            timingsJson = timings,
            animationApproved = false,
            updatedAt = now,
        )
    }

    /** Stores a freshly generated animation HTML (not approved yet). */
    fun setAnimation(project: Project, newHtml: String, note: String, now: Long): Project {
        val withHtml = setHtml(project, newHtml, note, now)
        return withHtml.copy(
            animationApproved = false,
            conversationStep = ConversationStep.PREVIEW.id,
            lastExportName = "",
            lastExportAt = 0L,
            lastExportUri = "",
            lastExportDisplayPath = "",
            updatedAt = now,
        )
    }

    /** Approves the animation and opens the subtitle/music settings. */
    fun approveAnimation(project: Project, now: Long): Project = project.copy(
        animationApproved = true,
        conversationStep = ConversationStep.SETTINGS.id,
        updatedAt = now,
    )

    /** Opens the final preview (animation + subtitles + music/SFX). */
    fun openFinalPreview(project: Project, now: Long): Project = project.copy(
        conversationStep = ConversationStep.FINAL_PREVIEW.id,
        updatedAt = now,
    )

    /** Returns from the final preview to the subtitle/music settings. */
    fun backToSettings(project: Project, now: Long): Project = project.copy(
        conversationStep = ConversationStep.SETTINGS.id,
        updatedAt = now,
    )

    fun setSubtitlesOn(project: Project, on: Boolean, now: Long): Project =
        project.copy(subtitlesEnabled = on, conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setSubtitleStyle(project: Project, style: SubtitleStyle, now: Long): Project =
        project.copy(subtitleStyle = style.id, conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setSubtitleSize(project: Project, size: SubtitleSize, now: Long): Project =
        project.copy(subtitleSize = size.id, conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setSubtitlePosition(project: Project, position: SubtitlePosition, now: Long): Project =
        project.copy(subtitlePosition = position.id, conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setSubtitleBgOpacity(project: Project, opacity: Float, now: Long): Project =
        project.copy(subtitleBgOpacity = opacity.coerceIn(0f, 0.95f), conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setSubtitleHighlight(project: Project, on: Boolean, now: Long): Project =
        project.copy(subtitleHighlight = on, conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setMusicOn(project: Project, on: Boolean, now: Long): Project =
        project.copy(musicEnabled = on, conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setSfxOn(project: Project, on: Boolean, now: Long): Project =
        project.copy(sfxEnabled = on, conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

    fun setMusicVolume(project: Project, volume: Float, now: Long): Project =
        project.copy(musicVolume = volume.coerceIn(0f, 1f), conversationStep = ConversationStep.SETTINGS.id, updatedAt = now)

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
