package ir.pixelstudio.app.audio

import android.content.Context
import ir.pixelstudio.app.tts.NeuralVoiceModel
import java.io.File

/** Common contract of the narration engines (offline neural voice and Android system TTS). */
interface NarrationSynth {
    /** Stable id of the engine that produced the audio. */
    val engineId: String

    /** Sets the speaking rate for the following [synthesize] calls. */
    fun setSpeechRate(rate: Float)

    /** Synthesizes one sentence into [outputFile] and returns the decoded WAV and word ranges. */
    suspend fun synthesize(text: String, outputFile: File): TtsClip

    fun shutdown()
}

/** Result of opening the best engine for a project's voice selection. */
data class OpenedNarrationEngine(
    val synth: NarrationSynth,
    /** Non-fatal notice for the export warnings list (fallback or non-Persian voice). */
    val warning: String?,
)

/** Voice selection rules shared by measurement, export and the audio sheet. */
object NarrationVoices {
    /** Explicit id of the bundled offline neural voice. */
    const val NEURAL = NeuralVoiceModel.NEURAL_VOICE_ID

    /** Explicit id of the phone's default fa-IR voice. */
    const val SYSTEM_DEFAULT = "system:default"

    const val NEURAL_LABEL = "صدای فارسی آفلاین (همراه برنامه)"
    const val SYSTEM_DEFAULT_LABEL = "صدای پیش‌فرض گوشی (fa-IR)"

    const val NEURAL_ENGINE_ID = "sherpa-onnx-vits-fa_IR-amir-medium"
    const val SYSTEM_ENGINE_ID = "android-tts"

    const val NEURAL_FALLBACK_WARNING =
        "مدل صدای آفلاین در دسترس نبود؛ روایت با موتور صدای گوشی ساخته می‌شود."

    /**
     * Empty voice (the default of new and old projects) means: the bundled neural voice when it
     * is available, otherwise the phone's default fa-IR voice. [NEURAL] forces the neural voice.
     */
    fun prefersNeural(voiceName: String, neuralAvailable: Boolean): Boolean = when (voiceName.trim()) {
        "", NEURAL -> neuralAvailable
        else -> false
    }

    /** True when the selection asks for the neural voice (an explicit Android voice returns false). */
    fun isNeuralSelection(voiceName: String): Boolean {
        val v = voiceName.trim()
        return v.isEmpty() || v == NEURAL
    }

    /** Voice name for [AndroidTtsEngine.applyVoice]; empty means the engine default fa-IR voice. */
    fun androidVoiceName(voiceName: String): String {
        val v = voiceName.trim()
        return if (v == SYSTEM_DEFAULT) "" else v
    }

    fun displayLabel(voiceName: String): String = when (voiceName.trim()) {
        "", NEURAL -> NEURAL_LABEL
        SYSTEM_DEFAULT -> SYSTEM_DEFAULT_LABEL
        else -> voiceName.trim()
    }
}

object NarrationEngines {
    const val NEURAL_ENGINE_ID = NarrationVoices.NEURAL_ENGINE_ID
    const val SYSTEM_ENGINE_ID = NarrationVoices.SYSTEM_ENGINE_ID

    const val NEURAL_FALLBACK_WARNING = NarrationVoices.NEURAL_FALLBACK_WARNING

    /**
     * Opens the neural engine first when the project uses the default or neural voice and the
     * bundled model is available. Falls back to Android system TTS if the neural engine cannot
     * start. Throws [TtsException] with the existing Persian help texts when no engine works.
     */
    suspend fun open(
        context: Context,
        requestedVoiceName: String,
        neuralAvailable: Boolean = NeuralVoiceModel.isAvailable(context),
    ): OpenedNarrationEngine {
        val requested = requestedVoiceName.trim()
        var warning: String? = null

        if (NarrationVoices.isNeuralSelection(requested)) {
            if (neuralAvailable) {
                val neural = NeuralTtsEngine(context)
                if (neural.connect()) return OpenedNarrationEngine(neural, null)
            }
            if (requested == NarrationVoices.NEURAL) throw TtsException(NEURAL_ENGINE_UNAVAILABLE_HELP)
            warning = NEURAL_FALLBACK_WARNING
        }

        val androidVoice = NarrationVoices.androidVoiceName(requested)
        val engine = AndroidTtsEngine(context)
        try {
            if (!engine.connect()) throw TtsException(TTS_ENGINE_MISSING_HELP)
            if (androidVoice.isEmpty() && !engine.isFaAvailable()) {
                throw TtsException(TTS_FA_VOICE_MISSING_HELP)
            }
            if (!engine.applyVoice(androidVoice)) {
                throw TtsException(
                    if (androidVoice.isEmpty()) "صدای پیش‌فرض فارسی روی گوشی فعال نشد. $TTS_FA_VOICE_MISSING_HELP"
                    else "صدای انتخاب‌شده «$androidVoice» روی گوشی پیدا نشد. صدای دیگری انتخاب کنید.",
                )
            }
            if (androidVoice.isNotEmpty()) {
                val v = engine.voices().firstOrNull { it.name == androidVoice }
                if (v != null && !v.locale.language.equals("fa", true)) {
                    val msg = "صدای انتخاب‌شده فارسی نیست (${v.locale.toLanguageTag()})؛ تلفظ فارسی ممکن است درست نباشد."
                    warning = if (warning == null) msg else "$warning $msg"
                }
            }
            return OpenedNarrationEngine(engine, warning)
        } catch (e: Throwable) {
            try {
                engine.shutdown()
            } catch (_: Throwable) {
            }
            throw e
        }
    }
}
