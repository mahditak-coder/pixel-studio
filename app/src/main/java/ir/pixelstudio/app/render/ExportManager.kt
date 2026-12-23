package ir.pixelstudio.app.render

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import ir.pixelstudio.app.audio.AndroidTtsEngine
import ir.pixelstudio.app.audio.TTS_ENGINE_MISSING_HELP
import ir.pixelstudio.app.audio.TTS_FA_VOICE_MISSING_HELP
import ir.pixelstudio.app.audio.TtsException
import ir.pixelstudio.app.core.AudioMixdown
import ir.pixelstudio.app.core.CueTiming
import ir.pixelstudio.app.core.FrameHealth
import ir.pixelstudio.app.core.FrameScaler
import ir.pixelstudio.app.core.MusicSfx
import ir.pixelstudio.app.core.NarrationMode
import ir.pixelstudio.app.core.NarrationParse
import ir.pixelstudio.app.core.NarrationParser
import ir.pixelstudio.app.core.NarrationTiming
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.PcmClip
import ir.pixelstudio.app.core.PersianText
import ir.pixelstudio.app.core.PixelEngine
import ir.pixelstudio.app.core.ScheduleResult
import ir.pixelstudio.app.core.ScriptPlan
import ir.pixelstudio.app.core.SrtBuilder
import ir.pixelstudio.app.core.SubtitleOverlay
import ir.pixelstudio.app.core.SubtitleStyle
import ir.pixelstudio.app.core.Timebase
import ir.pixelstudio.app.core.VideoMetadata
import ir.pixelstudio.app.core.VideoSpec
import ir.pixelstudio.app.core.WavAudio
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
import java.util.Base64
import kotlin.math.roundToInt

/** Per-export narration, subtitle and audio options (stored per project). */
data class ExportOptions(
    val mode: NarrationMode = NarrationMode.NARRATION_AND_SUBTITLES,
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
    val subtitleStyle: SubtitleStyle = SubtitleStyle.BAR,
    val musicEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val musicVolume: Float = 0.20f,
)

/** Everything one export needs. */
data class ExportRequest(
    val html: String,
    val spec: VideoSpec,
    val options: ExportOptions,
    val metadata: VideoMetadata,
    val scriptPlan: ScriptPlan? = null,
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
        val coverPath: String? = null,
        val warning: String? = null,
        val title: String = "",
        val description: String = "",
        val hashtags: List<String> = emptyList(),
        val source: String = "",
        val projectId: String = "",
    ) : ExportState
    data class Failed(val message: String) : ExportState
    data object Cancelled : ExportState
}

/** Thrown when measured narration cannot fit without overlap or cut-off. Fails the export clearly. */
class NarrationFitException(message: String) : Exception(message)

/**
 * One export at a time, running in the application scope and kept alive by [ExportService].
 * The export is not cancelled when the user navigates away.
 *
 * Pipeline: narration timing (real WAV durations, non-overlapping schedule) -> subtitle overlay
 * (same script as preview) -> logical-size WebView frames -> exact integer upscale to 1080p ->
 * blank/stale frame checks -> H.264 with BT.709 limited-range metadata -> chiptune music + SFX
 * with ducking + loudness normalization (~-14 LUFS) -> AAC -> MP4 merge -> MediaStore + SRT + cover.
 */
class ExportManager(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()
    private var job: Job? = null
    private var activity: Activity? = null
    private var renderer: WebViewFrameRenderer? = null
    private var activeProjectId: String? = null

    fun attach(activity: Activity) {
        this.activity = activity
    }

    fun isActive(): Boolean = job?.isActive == true

    fun activeProject(): String? = if (isActive()) activeProjectId else null

    fun start(request: ExportRequest, projectId: String = "") {
        if (job?.isActive == true) return
        val host = activity ?: run {
            _state.value = ExportState.Failed("صفحه برنامه در دسترس نیست. برنامه را دوباره باز کنید.")
            return
        }
        activeProjectId = projectId
        try {
            ExportService.start(appContext)
        } catch (e: Exception) {
            Log.w(TAG, "could not start foreground service: ${e.javaClass.simpleName}")
        }
        job = scope.launch {
            val workDir = File(appContext.cacheDir, "ps_export_${System.currentTimeMillis()}").apply { mkdirs() }
            val videoTemp = File(workDir, "video.mp4")
            val audioTemp = File(workDir, "audio.m4a")
            val finalTemp = File(workDir, "final.mp4")
            var encoder: VideoFrameEncoder? = null
            var tts: AndroidTtsEngine? = null
            val warnings = ArrayList<String>()
            try {
                val parsed = NarrationParser.parse(request.html)
                val cues = (parsed as? NarrationParse.Ok)?.cues.orEmpty()
                val narrationOn = request.options.mode.narrationOn
                val subtitlesOn = request.options.mode.subtitlesOn
                val spec = request.spec
                if (narrationOn && cues.isEmpty()) {
                    warnings += if (parsed is NarrationParse.Invalid) {
                        "متن روایت (window.__narration) در این کد نامعتبر است: ${parsed.reason}؛ ویدیو بی‌صدا ساخته شد."
                    } else {
                        "این کد متن روایت (window.__narration) ندارد؛ ویدیو بی‌صدا ساخته شد."
                    }
                }

                // ---- 1. Local TTS: one WAV per sentence, real durations, non-overlapping schedule ----
                var audioReady = false
                var clips: List<PcmClip> = emptyList()
                var timings: List<CueTiming> = emptyList()

                if (narrationOn && cues.isNotEmpty()) {
                    _state.value = ExportState.Preparing("آماده‌سازی موتور صدای گوشی…")
                    try {
                        val engine = AndroidTtsEngine(appContext)
                        tts = engine
                        val connected = withContext(Dispatchers.Main) { engine.connect() }
                        if (!connected) throw TtsException(TTS_ENGINE_MISSING_HELP)

                        val chosenVoice = request.options.voiceName.trim()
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
                                warnings += "صدای انتخاب‌شده فارسی نیست (${v.locale.toLanguageTag()})؛ تلفظ فارسی ممکن است درست نباشد."
                            }
                        }
                        engine.setSpeechRate(request.options.speechRate)

                        val wavs = ArrayList<WavAudio>()
                        val durations = ArrayList<Int>()
                        val wordsList = ArrayList<List<WordTiming>?>()
                        for ((i, cue) in cues.withIndex()) {
                            ensureActive()
                            _state.value = ExportState.Preparing("ساخت صدای روایت… ${i + 1} از ${cues.size}")
                            val spoken = PersianText.normalizeForSpeech(cue.text).ifBlank { cue.text.trim() }
                            val wavFile = File(workDir, "utt_$i.wav")
                            val clip = engine.synthesizeToFile(spoken, wavFile)
                            val dur = clip.wav.durationMs
                            if (dur <= 0) throw TtsException("فایل صدای جمله ${i + 1} خالی بود.")
                            wavs += clip.wav
                            durations += dur
                            val fromEngine = if (spoken == cue.text.trim()) {
                                NarrationTiming.wordsFromRanges(cue.text, clip.ranges, dur, clip.wav.sampleRate)
                            } else {
                                emptyList()
                            }
                            wordsList += fromEngine.ifEmpty { null }
                        }
                        when (val schedule = NarrationTiming.schedule(cues, durations, spec.durationSeconds, wordsList)) {
                            is ScheduleResult.DoesNotFit -> throw NarrationFitException(schedule.message)
                            is ScheduleResult.Ok -> {
                                timings = schedule.timings
                                clips = schedule.timings.mapIndexed { idx, t ->
                                    PcmClip(t.audioStartMs, wavs[idx])
                                }
                                if (schedule.adjusted) {
                                    warnings += "برای جلوگیری از هم‌پوشانی صدا، شروع بعضی جمله‌ها کمی دیرتر شد."
                                }
                            }
                        }
                        audioReady = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: NarrationFitException) {
                        throw e
                    } catch (e: Throwable) {
                        warnings += "صداگذاری انجام نشد: ${e.message ?: e.javaClass.simpleName}؛ ویدیو بی‌صدا ساخته شد."
                        audioReady = false
                        clips = emptyList()
                        timings = emptyList()
                    } finally {
                        try { tts?.shutdown() } catch (_: Exception) {}
                        tts = null
                    }
                }
                ensureActive()

                // ---- 2. Subtitle timings: real measured durations, or display-only estimates if audio failed ----
                if (timings.isEmpty() && cues.isNotEmpty() && narrationOn) {
                    timings = NarrationTiming.estimateTimings(cues, spec.durationSeconds, request.options.speechRate)
                    if (audioReady) warnings += "زمان‌بندی زیرنویس تقریبی است."
                }
                val fontCss = loadFontCss()
                val overlayJs = if (subtitlesOn && timings.isNotEmpty()) {
                    SubtitleOverlay.buildJs(
                        timings = timings,
                        style = request.options.subtitleStyle,
                        aspect = spec.aspect,
                        fontCss = fontCss,
                    )
                } else ""

                // ---- 3. Video frames: logical-size WebView -> exact integer upscale -> H.264 ----
                _state.value = ExportState.Preparing("آماده‌سازی صفحه…")
                val logicalW = spec.aspect.logicalWidth
                val logicalH = spec.aspect.logicalHeight
                val factor = spec.aspect.integerScale
                if (!FrameScaler.isExactIntegerScale(logicalW, logicalH, spec.width, spec.height)) {
                    throw IllegalStateException("اندازه منطقی با اندازه خروجی مقیاس صحیح ندارد.")
                }
                val r = WebViewFrameRenderer(host)
                renderer = r
                r.prepare(request.html, logicalW, logicalH, overlayJs, expectedDurationSeconds = spec.durationSeconds.toDouble())
                ensureActive()
                _state.value = ExportState.Preparing("آماده‌سازی کدک ویدیو…")
                val enc = VideoFrameEncoder(spec.width, spec.height, spec.fps, videoTemp)
                encoder = enc
                withContext(Dispatchers.Default) { enc.start() }
                val total = spec.totalFrames
                val small = Bitmap.createBitmap(logicalW, logicalH, Bitmap.Config.ARGB_8888)
                val full = Bitmap.createBitmap(spec.width, spec.height, Bitmap.Config.ARGB_8888)
                val smallPixels = IntArray(logicalW * logicalH)
                val health = FrameHealth(staleWarnFrames = spec.fps * 4)
                val coverFrame = (request.metadata.coverTimeSeconds * spec.fps).roundToInt().coerceIn(0, total - 1)
                var coverPixels: IntArray? = null
                var blankRun = 0
                _state.value = ExportState.Running(0, total, 0)
                for (i in 0 until total) {
                    ensureActive()
                    val t = Timebase.seekTime(i, spec.fps, spec.durationSeconds)
                    r.drawFrame(t, small)
                    ensureActive()
                    small.getPixels(smallPixels, 0, logicalW, 0, 0, logicalW, logicalH)
                    val check = health.check(smallPixels, logicalW, logicalH)
                    blankRun = if (check.blank) blankRun + 1 else 0
                    if (blankRun >= spec.fps) {
                        throw IllegalStateException(
                            "صفحه در ثانیه ${"%.1f".format(java.util.Locale.US, t)} بیش از یک ثانیه تصویر خالی کشید. کد انیمیشن را بررسی کنید.",
                        )
                    }
                    val upscaled = FrameScaler.upscale(smallPixels, logicalW, logicalH, factor)
                    if (i == coverFrame) coverPixels = upscaled.copyOf()
                    full.setPixels(upscaled, 0, spec.width, 0, 0, spec.width, spec.height)
                    withContext(Dispatchers.Default) { enc.encodeFrame(full, i) }
                    _state.value = ExportState.Running(i + 1, total, Timebase.progressPercent(i + 1, total))
                }
                small.recycle()
                full.recycle()
                if (health.frames > 0 && health.blankFrames == health.frames) {
                    throw IllegalStateException("همه فریم‌ها خالی بودند؛ انیمیشن چیزی رسم نکرده است.")
                }
                warnings += health.warnings(spec.fps)
                _state.value = ExportState.Preparing("نهایی‌سازی فایل MP4…")
                withContext(Dispatchers.Default) { enc.finish() }
                encoder = null

                if (!videoTemp.exists() || videoTemp.length() < 1024L) {
                    throw IllegalStateException("فایل ویدیو ساخته نشد یا خالی است.")
                }
                if (!hasTrack(videoTemp, "video/")) {
                    throw IllegalStateException("فایل ویدیو معتبر نیست (ترک تصویری پیدا نشد).")
                }

                // ---- 4. Audio: narration + ducked chiptune music + SFX, loudness ~ -14 LUFS, AAC ----
                var outputTemp = videoTemp
                var hasAudio = false
                if (audioReady && clips.isNotEmpty()) {
                    _state.value = ExportState.Preparing("ترکیب صدا با ویدیو…")
                    try {
                        ensureActive()
                        val totalMs = spec.durationSeconds * 1000
                        val mixed = withContext(Dispatchers.Default) {
                            buildFinalAudio(clips, timings, totalMs, request.options)
                        }
                        ensureActive()
                        withContext(Dispatchers.Default) {
                            AudioPcmEncoder(audioTemp, MusicSfx.SAMPLE_RATE, bitrate = 128_000).encode(mixed)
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
                        warnings += "ترکیب صدا با ویدیو ناموفق بود (${e.message ?: e.javaClass.simpleName})؛ ویدیو بی‌صدا ساخته شد."
                        hasAudio = false
                        outputTemp = videoTemp
                        try { finalTemp.delete() } catch (_: Exception) {}
                    }
                }

                // ---- 5. Save MP4, SRT and cover ----
                _state.value = ExportState.Preparing("ذخیره در گالری…")
                val stamp = System.currentTimeMillis()
                val name = OutputNaming.fileName(spec.aspect, stamp)
                val sizeBytes = outputTemp.length()
                val uri = withContext(Dispatchers.IO) { MediaStoreSaver.save(appContext, outputTemp, name) }
                val path = MediaStoreSaver.displayPath(name)

                var srtPath: String? = null
                val hasSrtText = timings.any { it.endMs > it.startMs && it.text.isNotBlank() }
                if (subtitlesOn && hasSrtText) {
                    try {
                        val srt = SrtBuilder.build(timings)
                        val srtName = SrtBuilder.srtFileName(name)
                        withContext(Dispatchers.IO) { MediaStoreSaver.saveSrt(appContext, srt, srtName) }
                        srtPath = MediaStoreSaver.displayPath(srtName)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        warnings += "ذخیره فایل زیرنویس (.srt) ناموفق بود: ${e.message ?: e.javaClass.simpleName}"
                    }
                }

                var coverPath: String? = null
                val coverPix = coverPixels
                if (coverPix != null) {
                    try {
                        val coverName = OutputNaming.coverFileName(spec.aspect, stamp)
                        val coverBitmap = Bitmap.createBitmap(spec.width, spec.height, Bitmap.Config.ARGB_8888)
                        coverBitmap.setPixels(coverPix, 0, spec.width, 0, 0, spec.width, spec.height)
                        withContext(Dispatchers.IO) { MediaStoreSaver.saveCover(appContext, coverBitmap, coverName) }
                        coverBitmap.recycle()
                        coverPath = MediaStoreSaver.coverDisplayPath(coverName)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        warnings += "ذخیره تصویر کاور ناموفق بود: ${e.message ?: e.javaClass.simpleName}"
                    }
                }

                _state.value = ExportState.Done(
                    uri = uri,
                    displayPath = path,
                    fileName = name,
                    sizeBytes = sizeBytes,
                    hasAudio = hasAudio,
                    srtPath = srtPath,
                    coverPath = coverPath,
                    warning = warnings.joinToString(" ").ifBlank { null },
                    title = request.metadata.title,
                    description = request.metadata.description,
                    hashtags = request.metadata.hashtags,
                    source = if (hasAudio) "voice+music" else "silent",
                    projectId = projectId,
                )
            } catch (e: CancellationException) {
                try { encoder?.abort() } catch (_: Exception) {}
                _state.value = ExportState.Cancelled
            } catch (e: Throwable) {
                try { encoder?.abort() } catch (_: Exception) {}
                _state.value = ExportState.Failed(friendlyError(e))
            } finally {
                try { tts?.shutdown() } catch (_: Exception) {}
                try { renderer?.release() } catch (_: Exception) {}
                renderer = null
                try { workDir.deleteRecursively() } catch (_: Exception) {}
                job = null
                activeProjectId = null
                try { ExportService.stop(appContext) } catch (_: Exception) {}
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun reset() {
        if (job?.isActive != true) _state.value = ExportState.Idle
    }

    private fun loadFontCss(): String {
        return try {
            val bytes = appContext.assets.open("noqte.woff2").use { it.readBytes() }
            val b64 = Base64.getEncoder().encodeToString(bytes)
            PixelEngine.fontFaceCss(b64)
        } catch (e: Exception) {
            ""
        }
    }

    /** Builds the final mono PCM: narration + ducked chiptune music + SFX, normalized to -14 LUFS. */
    private fun buildFinalAudio(
        clips: List<PcmClip>,
        timings: List<CueTiming>,
        totalMs: Int,
        options: ExportOptions,
    ): ShortArray = AudioMixdown.build(
        clips = clips,
        timings = timings,
        totalMs = totalMs,
        musicEnabled = options.musicEnabled,
        sfxEnabled = options.sfxEnabled,
        musicVolume = options.musicVolume,
    )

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

    companion object {
        private const val TAG = "PixelExporter"
    }
}
