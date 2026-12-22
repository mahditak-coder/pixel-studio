package ir.pixelstudio.app.render

import android.app.Activity
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import ir.pixelstudio.app.audio.AndroidTtsEngine
import ir.pixelstudio.app.audio.TTS_ENGINE_MISSING_HELP
import ir.pixelstudio.app.audio.TTS_FA_VOICE_MISSING_HELP
import ir.pixelstudio.app.audio.TtsException
import ir.pixelstudio.app.core.CueTiming
import ir.pixelstudio.app.core.NarrationMode
import ir.pixelstudio.app.core.NarrationParse
import ir.pixelstudio.app.core.NarrationParser
import ir.pixelstudio.app.core.NarrationTiming
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.PcmClip
import ir.pixelstudio.app.core.PcmMixer
import ir.pixelstudio.app.core.SrtBuilder
import ir.pixelstudio.app.core.SubtitleOverlay
import ir.pixelstudio.app.core.Timebase
import ir.pixelstudio.app.core.VideoSpec
import ir.pixelstudio.app.core.WordTiming
import ir.pixelstudio.app.export.MediaStoreSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Per-export narration/subtitle options (saved per project by the editor). */
data class ExportOptions(
    val mode: NarrationMode = NarrationMode.NARRATION_AND_SUBTITLES,
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
)

sealed interface ExportState {
    data object Idle : ExportState
    data class Preparing(val message: String = "آماده‌سازی صفحه…") : ExportState
    data class Running(val frame: Int, val total: Int, val percent: Int) : ExportState
    data class Done(
        val uri: Uri,
        val displayPath: String,
        val fileName: String,
        val sizeBytes: Long,
        val hasAudio: Boolean = false,
        val srtPath: String? = null,
        val warning: String? = null,
    ) : ExportState
    data class Failed(val message: String) : ExportState
    data object Cancelled : ExportState
}

/**
 * One export at a time. Frames are rendered and encoded one by one, never kept all in RAM.
 * Audio path: TTS WAV per sentence -> real durations -> PCM mix -> AAC -> remux with H.264 video.
 * If audio cannot be combined, the silent video is saved and a clear warning is shown.
 */
class ExportManager(private val activity: Activity) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()
    private var job: Job? = null
    private val renderer = WebViewFrameRenderer(activity)

    fun isActive(): Boolean = job?.isActive == true

    fun start(html: String, spec: VideoSpec, options: ExportOptions = ExportOptions()) {
        if (job?.isActive == true) return
        job = scope.launch {
            val workDir = File(activity.cacheDir, "ps_export_${System.currentTimeMillis()}").apply { mkdirs() }
            val videoTemp = File(workDir, "video.mp4")
            val audioTemp = File(workDir, "audio.m4a")
            val finalTemp = File(workDir, "final.mp4")
            var encoder: VideoFrameEncoder? = null
            var tts: AndroidTtsEngine? = null
            try {
                var warning: String? = null
                val parsed = NarrationParser.parse(html)
                val cues = (parsed as? NarrationParse.Ok)?.cues.orEmpty()
                val narrationOn = options.mode.narrationOn
                val subtitlesOn = options.mode.subtitlesOn
                if (narrationOn && cues.isEmpty()) {
                    warning = if (parsed is NarrationParse.Invalid) {
                        "متن روایت (window.__narration) در این کد نامعتبر است: ${parsed.reason} ویدیو بی‌صدا ساخته شد."
                    } else {
                        "این کد متن روایت (window.__narration) ندارد؛ ویدیو بی‌صدا ساخته شد."
                    }
                }

                // ---- 1. Local TTS: one WAV per sentence, real duration from the WAV file ----
                var audioReady = false
                var clips: List<PcmClip> = emptyList()
                var realDurations: List<Int> = emptyList()
                var wordTimings: List<List<WordTiming>?> = emptyList()

                if (narrationOn && cues.isNotEmpty()) {
                    _state.value = ExportState.Preparing("آماده‌سازی موتور صدای گوشی…")
                    try {
                        val engine = AndroidTtsEngine(activity)
                        tts = engine
                        val connected = withContext(Dispatchers.Main) { engine.connect() }
                        if (!connected) throw TtsException(TTS_ENGINE_MISSING_HELP)

                        val chosenVoice = options.voiceName.trim()
                        if (chosenVoice.isEmpty() && !engine.isFaAvailable()) {
                            throw TtsException(TTS_FA_VOICE_MISSING_HELP)
                        }
                        if (!engine.applyVoice(chosenVoice)) {
                            if (chosenVoice.isEmpty()) {
                                throw TtsException("صدای پیش‌فرض فارسی روی گوشی فعال نشد. $TTS_FA_VOICE_MISSING_HELP")
                            }
                            throw TtsException(
                                "صدای انتخاب‌شده «$chosenVoice» روی گوشی پیدا نشد. در بخش «صدا و زیرنویس» صدای دیگری انتخاب کنید.",
                            )
                        }
                        if (chosenVoice.isNotEmpty()) {
                            val v = engine.voices().firstOrNull { it.name == chosenVoice }
                            if (v != null && !v.locale.language.equals("fa", true)) {
                                warning = "صدای انتخاب‌شده فارسی نیست (${v.locale.toLanguageTag()})؛ تلفظ فارسی ممکن است درست نباشد."
                            }
                        }
                        engine.setSpeechRate(options.speechRate)

                        val tmpClips = ArrayList<PcmClip>()
                        val tmpDurations = ArrayList<Int>()
                        val tmpWords = ArrayList<List<WordTiming>?>()
                        for ((i, cue) in cues.withIndex()) {
                            ensureActive()
                            _state.value = ExportState.Preparing("ساخت صدای روایت… ${i + 1} از ${cues.size}")
                            val wavFile = File(workDir, "utt_$i.wav")
                            val clip = engine.synthesizeToFile(cue.text, wavFile)
                            val dur = clip.wav.durationMs
                            if (dur <= 0) throw TtsException("فایل صدای جمله ${i + 1} خالی بود.")
                            tmpClips += PcmClip(Math.round(cue.start * 1000.0).toInt(), clip.wav)
                            tmpDurations += dur
                            val fromEngine = NarrationTiming.wordsFromRanges(
                                cue.text, clip.ranges, dur, clip.wav.sampleRate,
                            )
                            tmpWords += fromEngine.ifEmpty { null }
                        }
                        clips = tmpClips
                        realDurations = tmpDurations
                        wordTimings = tmpWords
                        audioReady = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // Audio failed: keep going and produce a silent video with a clear warning.
                        warning = "صداگذاری انجام نشد: ${e.message ?: e.javaClass.simpleName} ویدیو بی‌صدا ساخته شد."
                        audioReady = false
                        clips = emptyList()
                        realDurations = emptyList()
                        wordTimings = emptyList()
                    } finally {
                        try { tts?.shutdown() } catch (_: Exception) {}
                        tts = null
                    }
                }
                ensureActive()

                // ---- 2. Subtitle timing: real WAV durations, or estimates when audio is missing ----
                val durationsForSubs = if (audioReady) {
                    realDurations
                } else {
                    cues.map { NarrationTiming.estimateDurationMs(it.text.trim(), options.speechRate) }
                }
                val timings: List<CueTiming> = if (cues.isNotEmpty()) {
                    NarrationTiming.build(
                        cues = cues,
                        audioDurationsMs = durationsForSubs,
                        totalDurationSeconds = spec.durationSeconds,
                        wordTimings = if (audioReady) wordTimings else emptyList(),
                    )
                } else emptyList()

                val overlayJs = if (subtitlesOn && cues.isNotEmpty()) SubtitleOverlay.buildJs(timings) else ""

                // ---- 3. Video frames ----
                _state.value = ExportState.Preparing("آماده‌سازی صفحه…")
                renderer.prepare(html, spec.width, spec.height, overlayJs)
                ensureActive()
                _state.value = ExportState.Preparing("آماده‌سازی کدک ویدیو…")
                val enc = VideoFrameEncoder(spec.width, spec.height, spec.fps, videoTemp)
                encoder = enc
                withContext(Dispatchers.Default) { enc.start() }
                val total = spec.totalFrames
                val bitmap = Bitmap.createBitmap(spec.width, spec.height, Bitmap.Config.ARGB_8888)
                _state.value = ExportState.Running(0, total, 0)
                for (i in 0 until total) {
                    ensureActive()
                    val t = Timebase.seekTime(i, spec.fps, spec.durationSeconds)
                    renderer.drawFrame(t, bitmap)
                    ensureActive()
                    withContext(Dispatchers.Default) { enc.encodeFrame(bitmap, i) }
                    _state.value = ExportState.Running(i + 1, total, Timebase.progressPercent(i + 1, total))
                }
                bitmap.recycle()
                _state.value = ExportState.Preparing("نهایی‌سازی فایل MP4…")
                withContext(Dispatchers.Default) { enc.finish() }
                encoder = null

                if (!videoTemp.exists() || videoTemp.length() < 1024L) {
                    throw IllegalStateException("فایل ویدیو ساخته نشد یا خالی است.")
                }
                if (!hasTrack(videoTemp, "video/")) {
                    throw IllegalStateException("فایل ویدیو معتبر نیست (ترک تصویری پیدا نشد).")
                }

                // ---- 4. Audio: mix PCM on one timeline, AAC encode, remux with video ----
                var outputTemp = videoTemp
                var hasAudio = false
                if (audioReady) {
                    _state.value = ExportState.Preparing("ترکیب صدا با ویدیو…")
                    try {
                        ensureActive()
                        val mixed = withContext(Dispatchers.Default) {
                            PcmMixer.mix(clips, spec.durationSeconds * 1000, AudioPcmEncoder.SAMPLE_RATE)
                        }
                        ensureActive()
                        withContext(Dispatchers.Default) {
                            AudioPcmEncoder(audioTemp, AudioPcmEncoder.SAMPLE_RATE).encode(mixed)
                            Mp4Muxer.merge(videoTemp, audioTemp, finalTemp)
                        }
                        ensureActive()
                        if (!finalTemp.exists() || finalTemp.length() < 1024L) {
                            error("فایل ترکیبی ساخته نشد.")
                        }
                        if (!hasTrack(finalTemp, "video/") || !hasTrack(finalTemp, "audio/")) {
                            error("ترک تصویری یا صوتی در فایل نهایی پیدا نشد.")
                        }
                        outputTemp = finalTemp
                        hasAudio = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        val msg = "ترکیب صدا با ویدیو ناموفق بود (${e.message ?: e.javaClass.simpleName})؛ ویدیو بی‌صدا ساخته شد."
                        warning = if (warning == null) msg else "$warning $msg"
                        hasAudio = false
                        outputTemp = videoTemp
                        try { finalTemp.delete() } catch (_: Exception) {}
                    }
                }

                // ---- 5. Save MP4 and (optionally) SRT ----
                _state.value = ExportState.Preparing("ذخیره در گالری…")
                val name = OutputNaming.fileName(spec.aspect, System.currentTimeMillis())
                val sizeBytes = outputTemp.length()
                val uri = withContext(Dispatchers.IO) { MediaStoreSaver.save(activity, outputTemp, name) }
                val path = MediaStoreSaver.displayPath(name)

                var srtPath: String? = null
                val hasSrtText = timings.any { it.endMs > it.startMs && it.text.isNotBlank() }
                if (subtitlesOn && hasSrtText) {
                    try {
                        val srt = SrtBuilder.build(timings)
                        val srtName = SrtBuilder.srtFileName(name)
                        withContext(Dispatchers.IO) { MediaStoreSaver.saveSrt(activity, srt, srtName) }
                        srtPath = MediaStoreSaver.displayPath(srtName)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        val msg = "ذخیره فایل زیرنویس (.srt) ناموفق بود: ${e.message ?: e.javaClass.simpleName}"
                        warning = if (warning == null) msg else "$warning $msg"
                    }
                }

                _state.value = ExportState.Done(uri, path, name, sizeBytes, hasAudio, srtPath, warning)
            } catch (e: CancellationException) {
                try { encoder?.abort() } catch (_: Exception) {}
                _state.value = ExportState.Cancelled
            } catch (e: Throwable) {
                try { encoder?.abort() } catch (_: Exception) {}
                _state.value = ExportState.Failed(friendlyError(e))
            } finally {
                try { tts?.shutdown() } catch (_: Exception) {}
                renderer.release()
                try { workDir.deleteRecursively() } catch (_: Exception) {}
                job = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun reset() {
        if (job?.isActive != true) _state.value = ExportState.Idle
    }

    private fun hasTrack(file: File, mimePrefix: String): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount).any { idx ->
                val mime = extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME).orEmpty()
                mime.startsWith(mimePrefix)
            }
        } catch (e: Exception) {
            false
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun friendlyError(e: Throwable): String {
        val msg = e.message
        return when {
            e is OutOfMemoryError -> "حافظه دستگاه کافی نبود. مدت ویدیو را کمتر کنید."
            msg.isNullOrBlank() -> "خروجی ویدیو ناموفق بود (${e.javaClass.simpleName})."
            else -> msg
        }
    }
}
