package ir.pixelstudio.app.core

/** Steps of the single conversation page, in order. Persisted by [id] so a project resumes in place. */
enum class ConversationStep(val id: String) {
    SCENARIO("scenario"),
    SAMPLE("sample"),
    FULL_AUDIO("full_audio"),
    FRAMES("frames"),
    PREVIEW("preview"),
    DONE("done");

    val next: ConversationStep get() = entries.getOrElse(ordinal + 1) { DONE }

    companion object {
        fun fromId(id: String?): ConversationStep = entries.firstOrNull { it.id == id } ?: SCENARIO
    }
}

/**
 * Pure conversation flow rules: first-sentence selection for the voice sample, preview frame
 * times, flow resolution from persisted state, and file checks through an injectable predicate.
 * No Android or file system access here, so every rule is testable on the JVM.
 */
object ConversationFlow {
    val FRAME_LABELS: List<String> = listOf("ابتدا", "وسط", "انتها")
    val FRAME_FILE_NAMES: List<String> = listOf("frame_start.png", "frame_middle.png", "frame_end.png")

    private val sentenceEndChars = charArrayOf('.', '!', '?', '؟', '۔', '…')

    /** Trims the text and returns the first sentence of the first line, punctuation included. */
    fun firstSentence(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val newline = trimmed.indexOf('\n')
        val firstLine = trimmed.substring(0, if (newline >= 0) newline else trimmed.length).trim()
        if (firstLine.isEmpty()) return ""
        for (i in firstLine.indices) {
            if (firstLine[i] in sentenceEndChars) return firstLine.substring(0, i + 1).trim()
        }
        return firstLine
    }

    /** First sentence of the first scene that has narration text. */
    fun firstSentence(plan: ScriptPlan?): String {
        val scene = plan?.scenes?.firstOrNull { it.narration.isNotBlank() } ?: return ""
        return firstSentence(scene.narration)
    }

    /** Text sent to the narration engine for the voice sample (normalized, with a safe fallback). */
    fun sampleSpeechText(plan: ScriptPlan?): String {
        val sentence = firstSentence(plan)
        if (sentence.isEmpty()) return ""
        return PersianText.normalizeForSpeech(sentence).ifBlank { sentence }
    }

    /** Real-canvas preview times: start, middle and just before the end. */
    fun frameTimes(durationSeconds: Int): List<Double> {
        val d = durationSeconds.coerceAtLeast(1).toDouble()
        return listOf(0.0, d / 2.0, (d - 0.2).coerceAtLeast(0.0))
    }

    /** True when every recorded preview frame path exists. */
    fun framesReady(project: Project, fileExists: (String) -> Boolean = { it.isNotBlank() }): Boolean =
        project.framePaths.size == FRAME_LABELS.size &&
            project.framePaths.all { it.isNotBlank() && fileExists(it) }

    /** True when the stored timings match the current script text. */
    fun timingsFresh(project: Project): Boolean {
        val plan = project.script ?: return false
        val timings = project.timings
        return timings.size == plan.scenes.size && timings.isNotEmpty() &&
            timings.map { it.text } == plan.scenes.map { it.narration.trim() }
    }

    /**
     * Resolves the open step. Approved gates are never reopened by a missing file: a missing
     * sample or full narration file only re-runs that audio generation, and missing frames only
     * recapture frames. Files are checked through [fileExists] for JVM tests.
     */
    fun resolvedStep(project: Project, fileExists: (String) -> Boolean = { it.isNotBlank() }): ConversationStep {
        if (project.script == null) return ConversationStep.SCENARIO
        if (!project.scenarioApproved) return ConversationStep.SCENARIO
        if (!project.sampleApproved) return ConversationStep.SAMPLE
        if (!timingsFresh(project) || project.fullAudioPath.isBlank() || !fileExists(project.fullAudioPath)) {
            return ConversationStep.FULL_AUDIO
        }
        if (!project.framesApproved || !framesReady(project, fileExists)) return ConversationStep.FRAMES
        if (ConversationStep.fromId(project.conversationStep) == ConversationStep.DONE && project.hasExport) {
            return ConversationStep.DONE
        }
        return ConversationStep.PREVIEW
    }

    /** Completed steps render as compact summary lines; only the resolved step stays open. */
    fun isCompleted(step: ConversationStep, current: ConversationStep): Boolean = step.ordinal < current.ordinal
}
