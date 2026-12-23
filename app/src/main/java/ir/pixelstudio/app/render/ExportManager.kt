package ir.pixelstudio.app.render

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import ir.pixelstudio.app.core.AudioMixdown
import ir.pixelstudio.app.core.CueTiming
import ir.pixelstudio.app.core.FrameHealth
import ir.pixelstudio.app.core.FrameScaler
import ir.pixelstudio.app.core.MusicSfx
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.SceneTimeline
import ir.pixelstudio.app.core.SceneTiming
import ir.pixelstudio.app.core.ScriptPlan
import ir.pixelstudio.app.core.SrtBuilder
import ir.pixelstudio.app.core.SubtitleOverlay
import ir.pixelstudio.app.core.SubtitleSettings
import ir.pixelstudio.app.core.SubtitleStyle
import ir.pixelstudio.app.core.Timebase
import ir.pixelstudio.app.core.VideoMetadata
import ir.pixelstudio.app.core.VideoSpec
import ir.pixelstudio.app.core.VideoStyle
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

/** Per-export subtitle and audio options (stored per project). */
data class ExportOptions(
    val style: VideoStyle = VideoStyle.PIXEL_ART,
    val subtitlesEnabled: Boolean = true,
    val subtitleStyle: SubtitleStyle = SubtitleStyle.BAR,
    val subtitleSize: String = "md",
    val subtitlePosition: String = "bottom",
    val subtitleBgOpacity: Float = 0.55f,
    val subtitleHighlight: Boolean = true,
    val musicEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val musicVolume: Float = 0.20f,
) {
    fun subtitleSettings(): SubtitleSettings = SubtitleSettings(
        style = subtitleStyle,
        size = ir.pixelstudio.app.core.SubtitleSize.fromId(subtitleSize),
        position = ir.pixelstudio.app.core.SubtitlePosition.fromId(subtitlePosition),
        bgOpacity = subtitleBgOpacity,
        highlight = subtitleHighlight,
    ).normalized()
}

/** Everything one export needs. */
data class ExportRequest(
    val html: String,
    val spec: VideoSpec,
    val options: ExportOptions,
    val metadata: VideoMetadata,
    val scriptPlan: ScriptPlan? = null,
    val timings: List<SceneTiming> = emptyList(),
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
        val source: String = "silent",
        val projectId: String = "",
    ) : ExportState
    data class Failed(val message: String) : ExportState
    data object Cancelled : ExportState
}

/**
 * One export at a time, running in the application scope and kept alive by [ExportService].
 * The export is not cancelled when the user navigates away.
 *
 * Pipeline: scene timings -> subtitle overlay (same script as preview) -> WebView frames at the
 * renderer's canvas size -> exact integer upscale for Pixel Art -> blank/stale frame checks ->
 * H.264 with BT.709 limited-range metadata -> independent music + SFX mixdown with loudness
 * normalization (~-14 LUFS) -> AAC -> MP4 merge -> MediaStore + SRT + cover.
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
            val warnings = ArrayList<String>()
            try {
                val spec = request.spec
                val options = request.options
                val style = options.style
                val sceneRenderer = SceneRenderers.forStyle(style)
                val timings: List<CueTiming> = SceneTimeline.toCues(request.timings)
                val subtitlesOn = options.subtitlesEnabled
                val fontCss = loadFontCss(appContext)
                val overlayJs = if (subtitlesOn && timings.isNotEmpty()) {
                    SubtitleOverlay.buildJs(
                        cues = timings,
                        settings = options.subtitleSettings(),
                        aspect = spec.aspect,
                        fontCss = fontCss,
                    )
                } else ""
                if (subtitlesOn && timings.isEmpty()) {
                    warnings += "زیرنویس متنی برای این پروژه پیدا نشد."
                }

                // ---- 1. Video frames ----
                _state.value = ExportState.Preparing("آماده‌سازی صفحه…")
                val pixelScale = sceneRenderer.requiresPixelScaling
                val renderW: Int
                val renderH: Int
                val factor: Int
                if (pixelScale) {
                    renderW = spec.aspect.logicalWidth
                    renderH = spec.aspect.logicalHeight
                    factor = spec.aspect.integerScale
                    if (!FrameScaler.isExactIntegerScale(renderW, renderH, spec.width, spec.height)) {
                        throw IllegalStateException("اندازه منطقی با اندازه خروجی مقیاس صحیح ندارد.")
                    }
                } else {
                    renderW = spec.width
                    renderH = spec.height
                    factor = 1
                }
                val r = WebViewFrameRenderer(host)
                renderer = r
                r.prepare(
                    html = request.html,
                    width = renderW,
                    height = renderH,
                    overlayJs = overlayJs,
                    expectedDurationSeconds = spec.durationSeconds.toDouble(),
                    style = style,
                )
                ensureActive()
                _state.value = ExportState.Preparing("آماده‌سازی کدک ویدیو…")
                val enc = VideoFrameEncoder(spec.width, spec.height, spec.fps, videoTemp)
                encoder = enc
                withContext(Dispatchers.Default) { enc.start() }
                val total = spec.totalFrames
                val frame = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                val full = if (pixelScale) Bitmap.createBitmap(spec.width, spec.height, Bitmap.Config.ARGB_8888) else null
                val pixels = IntArray(renderW * renderH)
                val health = FrameHealth(staleWarnFrames = spec.fps * 4)
                val coverFrame = (request.metadata.coverTimeSeconds * spec.fps).roundToInt().coerceIn(0, total - 1)
                var coverPixels: IntArray? = null
                var blankRun = 0
                _state.value = ExportState.Running(0, total, 0)
                for (i in 0 until total) {
                    ensureActive()
                    val t = Timebase.seekTime(i, spec.fps, spec.durationSeconds)
                    r.drawFrame(t, frame)
                    ensureActive()
                    frame.getPixels(pixels, 0, renderW, 0, 0, renderW, renderH)
                    val check = health.check(pixels, renderW, renderH)
                    blankRun = if (check.blank) blankRun + 1 else 0
                    if (blankRun >= spec.fps) {
                        throw IllegalStateException(
                            "صفحه در ثانیه ${String.format(java.util.Locale.US, "%.1f", t)} بیش از یک ثانیه تصویر خالی کشید. کد انیمیشن را بررسی کنید.",
                        )
                    }
                    if (pixelScale && full != null) {
                        val upscaled = FrameScaler.upscale(pixels, renderW, renderH, factor)
                        if (i == coverFrame) coverPixels = upscaled.copyOf()
                        full.setPixels(upscaled, 0, spec.width, 0, 0, spec.width, spec.height)
                        withContext(Dispatchers.Default) { enc.encodeFrame(full, i) }
                    } else {
                        if (i == coverFrame) coverPixels = pixels.copyOf()
                        withContext(Dispatchers.Default) { enc.encodeFrame(frame, i) }
                    }
                    _state.value = ExportState.Running(i + 1, total, Timebase.progressPercent(i + 1, total))
                }
                frame.recycle()
                full?.recycle()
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

                // ---- 2. Independent audio: music + SFX mixdown, loudness ~ -14 LUFS, AAC ----
                var outputTemp = videoTemp
                var hasAudio = false
                val audioWanted = options.musicEnabled || options.sfxEnabled
                if (audioWanted) {
                    _state.value = ExportState.Preparing("ترکیب صدا با ویدیو…")
                    try {
                        ensureActive()
                        val totalMs = spec.durationSeconds * 1000
                        val sceneStarts = SceneTimeline.toCues(request.timings).map { it.startMs }
                        val mixed = withContext(Dispatchers.Default) {
                            AudioMixdown.build(
                                totalMs = totalMs,
                                musicEnabled = options.musicEnabled,
                                sfxEnabled = options.sfxEnabled,
                                musicVolume = options.musicVolume,
                                sampleRate = MusicSfx.SAMPLE_RATE,
                                normalize = true,
                                style = style,
                                sceneStartsMs = sceneStarts,
                            )
                        }
                        ensureActive()
                        if (mixed.isEmpty()) {
                            warnings += "صدای خروجی خالی بود؛ ویدیو بی‌صدا ساخته شد."
                        } else {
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
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        warnings += "ترکیب صدا با ویدیو ناموفق بود (${e.message ?: e.javaClass.simpleName})؛ ویدیو بی‌صدا ساخته شد."
                        hasAudio = false
                        outputTemp = videoTemp
                        try { finalTemp.delete() } catch (_: Exception) {}
                    }
                }

                // ---- 3. Save MP4, SRT and cover ----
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

                val source = when {
                    !hasAudio -> "silent"
                    options.musicEnabled && options.sfxEnabled -> "music+sfx"
                    options.musicEnabled -> "music"
                    else -> "sfx"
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
                    source = source,
                    projectId = projectId,
                )
            } catch (e: CancellationException) {
                try { encoder?.abort() } catch (_: Exception) {}
                _state.value = ExportState.Cancelled
            } catch (e: Throwable) {
                try { encoder?.abort() } catch (_: Exception) {}
                _state.value = ExportState.Failed(friendlyError(e))
            } finally {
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

        /** Subtitle font faces (Vazirmatn) embedded as base64 TTF from assets/fonts. */
        fun loadFontCss(context: Context): String {
            val regular = readFont(context, "fonts/vazirmatn_regular.ttf")
            val bold = readFont(context, "fonts/vazirmatn_bold.ttf")
            if (regular == null && bold == null) return SubtitleOverlay.DEFAULT_FONT_CSS
            val sb = StringBuilder()
            if (regular != null) {
                sb.append("@font-face{font-family:\"Vazirmatn\";src:url(data:font/ttf;base64,")
                sb.append(regular)
                sb.append(") format(\"truetype\");font-weight:400;font-display:block;}")
            }
            if (bold != null) {
                sb.append("@font-face{font-family:\"Vazirmatn\";src:url(data:font/ttf;base64,")
                sb.append(bold)
                sb.append(") format(\"truetype\");font-weight:700 900;font-display:block;}")
            }
            return sb.toString()
        }

        private fun readFont(context: Context, assetPath: String): String? {
            return try {
                val bytes = context.assets.open(assetPath).use { it.readBytes() }
                Base64.getEncoder().encodeToString(bytes)
            } catch (e: Exception) {
                null
            }
        }
    }
}
