package ir.pixelstudio.app.core

/** Steps of the single conversation page, in order. Persisted by [id] so a project resumes in place. */
enum class ConversationStep(val id: String, val label: String) {
    STYLE("style", "سبک"),
    SCRIPT("script", "سناریو"),
    ANIMATION("animation", "انیمیشن"),
    PREVIEW("preview", "بازبینی انیمیشن"),
    SETTINGS("settings", "زیرنویس و صدا"),
    FINAL_PREVIEW("final_preview", "پیش‌نمایش نهایی"),
    DONE("done", "خروجی");

    val next: ConversationStep get() = entries.getOrElse(ordinal + 1) { DONE }

    companion object {
        fun fromId(id: String?): ConversationStep = entries.firstOrNull { it.id == id } ?: STYLE
    }
}

/**
 * Pure conversation flow rules: flow resolution from persisted state is testable on the JVM.
 * The flow has no speech step any more.
 */
object ConversationFlow {
    /** Real-canvas preview times: start, middle and just before the end. */
    fun frameTimes(durationSeconds: Int): List<Double> {
        val d = durationSeconds.coerceAtLeast(1).toDouble()
        return listOf(0.0, d / 2.0, (d - 0.2).coerceAtLeast(0.0))
    }

    /** True when the stored timings match the current script text and project duration. */
    fun timingsFresh(project: Project): Boolean {
        val plan = project.script ?: return false
        val timings = project.timings
        if (timings.isEmpty() || timings.size != plan.scenes.size) return false
        if (timings.map { it.subtitle } != plan.scenes.map { it.subtitle.trim() }) return false
        return timings.last().endMs == project.durationSeconds * 1000
    }

    /**
     * Resolves the open step from the persisted project state.
     * Style is chosen first, then the script is approved, then the animation is generated,
     * reviewed and approved, then subtitles/music settings, the final preview, and the export.
     */
    fun resolvedStep(project: Project): ConversationStep {
        if (!project.styleChosen) return ConversationStep.STYLE
        if (project.script == null || !project.scenarioApproved) return ConversationStep.SCRIPT
        if (!project.hasHtml) return ConversationStep.ANIMATION
        if (!project.animationApproved) return ConversationStep.PREVIEW
        val saved = ConversationStep.fromId(project.conversationStep)
        if (saved == ConversationStep.DONE && project.hasExport) return ConversationStep.DONE
        if (saved == ConversationStep.FINAL_PREVIEW) return ConversationStep.FINAL_PREVIEW
        return ConversationStep.SETTINGS
    }

    /** Completed steps render as compact summary lines; only the resolved step stays open. */
    fun isCompleted(step: ConversationStep, current: ConversationStep): Boolean = step.ordinal < current.ordinal

    /** Progress label for the header, e.g. "گام ۳ از ۷". */
    fun stepLabel(step: ConversationStep): String = "گام ${step.ordinal + 1} از ${ConversationStep.entries.size}"
}
