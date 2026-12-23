package ir.pixelstudio.app.audio

import android.content.Context
import ir.pixelstudio.app.core.NarrationCue
import ir.pixelstudio.app.core.NarrationTiming
import ir.pixelstudio.app.core.PcmClip
import ir.pixelstudio.app.core.PersianText
import ir.pixelstudio.app.core.SceneTiming
import ir.pixelstudio.app.core.ScheduleResult
import ir.pixelstudio.app.core.ScriptPlan
import ir.pixelstudio.app.core.WavAudio
import ir.pixelstudio.app.core.WordTiming
import ir.pixelstudio.app.core.toDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

sealed interface MeasureResult {
    data class Ok(val timings: List<SceneTiming>, val clips: List<PcmClip>) : MeasureResult
    data class Failure(val message: String) : MeasureResult
}

/**
 * Stage 2 of the pipeline: synthesize every scene of the reviewed script with the phone's TTS
 * and measure the REAL WAV durations before the animation is generated.
 * Timings are scheduled without overlap or cut-off; if the narration does not fit, measurement fails.
 * Device behaviour (TTS engine, voice, WAV files) is UNVERIFIED on a real phone.
 */
class NarrationMeasurer(private val context: Context) {

    suspend fun measure(
        plan: ScriptPlan,
        durationSeconds: Int,
        voiceName: String,
        speechRate: Float,
        workDir: File,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): MeasureResult = withContext(Dispatchers.Main) {
        val engine = AndroidTtsEngine(context)
        try {
            if (plan.scenes.isEmpty()) return@withContext MeasureResult.Failure("سناریو هیچ صحنه‌ای ندارد.")
            if (!engine.connect()) return@withContext MeasureResult.Failure(TTS_ENGINE_MISSING_HELP)
            if (voiceName.isBlank() && !engine.isFaAvailable()) {
                return@withContext MeasureResult.Failure(TTS_FA_VOICE_MISSING_HELP)
            }
            if (!engine.applyVoice(voiceName)) {
                return@withContext MeasureResult.Failure(
                    if (voiceName.isBlank()) "صدای پیش‌فرض فارسی روی گوشی فعال نشد. $TTS_FA_VOICE_MISSING_HELP"
                    else "صدای انتخاب‌شده «$voiceName» روی گوشی پیدا نشد. صدای دیگری انتخاب کنید.",
                )
            }
            engine.setSpeechRate(speechRate)
            workDir.mkdirs()
            val cues = plan.scenes.map { NarrationCue(0.0, it.narration.trim()) }
            val wavs = ArrayList<WavAudio>()
            val durations = ArrayList<Int>()
            val wordLists = ArrayList<List<WordTiming>?>()
            for ((i, scene) in plan.scenes.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress(i + 1, plan.scenes.size)
                val spoken = PersianText.normalizeForSpeech(scene.narration).ifBlank { scene.narration.trim() }
                val wavFile = File(workDir, "measure_$i.wav")
                val clip = engine.synthesizeToFile(spoken, wavFile)
                val dur = clip.wav.durationMs
                if (dur <= 0) return@withContext MeasureResult.Failure("صدای صحنه ${i + 1} خالی بود.")
                wavs += clip.wav
                durations += dur
                val words = if (spoken == scene.narration.trim()) {
                    NarrationTiming.wordsFromRanges(scene.narration, clip.ranges, dur, clip.wav.sampleRate)
                } else emptyList()
                wordLists += words.ifEmpty {
                    NarrationTiming.splitWordsProportional(scene.narration.trim(), dur)
                }
                try { wavFile.delete() } catch (_: Exception) {}
            }
            when (val scheduled = NarrationTiming.schedule(cues, durations, durationSeconds, wordLists)) {
                is ScheduleResult.DoesNotFit -> MeasureResult.Failure(scheduled.message)
                is ScheduleResult.Ok -> {
                    if (scheduled.timings.size != plan.scenes.size) {
                        MeasureResult.Failure("زمان‌بندی روایت ناقص شد؛ متن صحنه‌ها را بررسی کنید.")
                    } else {
                        val timings = scheduled.timings.mapIndexed { idx, t ->
                            SceneTiming(
                                index = idx,
                                text = plan.scenes[idx].narration.trim(),
                                startMs = t.startMs,
                                endMs = t.endMs,
                                audioDurationMs = t.audioDurationMs,
                                words = t.words.map { it.toDto() },
                            )
                        }
                        // Real clips for preview playback. Export re-synthesizes with the same text and voice.
                        val clips = scheduled.timings.mapIndexed { idx, t -> PcmClip(t.audioStartMs, wavs[idx]) }
                        MeasureResult.Ok(timings, clips)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            MeasureResult.Failure(e.message ?: e.javaClass.simpleName)
        } finally {
            try { engine.shutdown() } catch (_: Exception) {}
        }
    }
}
