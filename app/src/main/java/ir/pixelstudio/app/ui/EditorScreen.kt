package ir.pixelstudio.app.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ir.pixelstudio.app.audio.MeasureResult
import ir.pixelstudio.app.audio.NarrationEngines
import ir.pixelstudio.app.audio.NarrationMeasurer
import ir.pixelstudio.app.audio.PreviewAudioPlayer
import ir.pixelstudio.app.core.AudioMixdown
import ir.pixelstudio.app.core.AspectRatio
import ir.pixelstudio.app.core.ContractValidator
import ir.pixelstudio.app.core.ConversationFlow
import ir.pixelstudio.app.core.ConversationStep
import ir.pixelstudio.app.core.FrameScaler
import ir.pixelstudio.app.core.GenState
import ir.pixelstudio.app.core.GenerationManager
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.MetadataBuilder
import ir.pixelstudio.app.core.MusicSfx
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.PagePreparer
import ir.pixelstudio.app.core.PcmClip
import ir.pixelstudio.app.core.PixelEngine
import ir.pixelstudio.app.core.Project
import ir.pixelstudio.app.core.ProjectOps
import ir.pixelstudio.app.core.SubtitleOverlay
import ir.pixelstudio.app.core.SubtitleStyle
import ir.pixelstudio.app.core.VideoSpec
import ir.pixelstudio.app.core.WavAudio
import ir.pixelstudio.app.core.WavPcm
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.render.ExportOptions
import ir.pixelstudio.app.render.ExportRequest
import ir.pixelstudio.app.render.ExportState
import ir.pixelstudio.app.render.WebViewFrameRenderer
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import java.util.Locale

private fun conversationFolder(context: Context, projectId: String): File =
    File(context.filesDir, "conversation/$projectId")

private fun wavDurationMs(path: String): Int? = runCatching {
    val file = File(path)
    if (!file.exists()) null else WavPcm.parse(file.readBytes())?.durationMs
}.getOrNull()

private fun formatClock(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toInt()
    val m = total / 60
    val s = total % 60
    return faDigits(String.format(Locale.US, "%d:%02d", m, s))
}

private fun formatSeconds(ms: Int): String {
    val sec = ((ms + 500) / 1000).coerceAtLeast(1)
    return "${faInt(sec)} ثانیه"
}

/**
 * Single conversation page for one project: scenario review, voice sample, full narration,
 * real-canvas preview frames, inline video preview and the final MP4 card, as one vertical thread.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    project: Project,
    autoStartScript: Boolean,
    secretStore: SecretStore,
    settingsStore: SettingsStore,
    llmClient: LlmClient,
    exportManager: ExportManager,
    generationManager: GenerationManager,
    onSave: (Project) -> Project,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? Activity
    val conversationJson = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }
    val latestProject by rememberUpdatedState(project)

    val aspect = project.aspect
    val duration = project.durationSeconds.coerceIn(10, 60)
    val plan = project.script
    val timings = project.timings
    val html = project.html
    val narrationMode = project.narration
    val speechRate = project.speechRate.coerceIn(0.8f, 1.4f)
    val subtitleStyle = SubtitleStyle.fromId(project.subtitleStyle)
    val timingsFresh = ConversationFlow.timingsFresh(project)

    fun now(): Long = System.currentTimeMillis()
    fun fileExists(path: String): Boolean {
        if (path.isBlank()) return false
        val file = File(path)
        return file.exists() && file.length() > 0L
    }
    val step = ConversationFlow.resolvedStep(project, { fileExists(it) })

    val genStates by generationManager.states.collectAsState()
    val genState = genStates[project.id] ?: GenState()
    val exportState by exportManager.state.collectAsState()

    val previewAudio = remember { PreviewAudioPlayer() }

    // Local state of the conversation thread.
    var drafts by remember(project.id) { mutableStateOf<List<String>>(plan?.scenes?.map { it.narration } ?: emptyList()) }
    var draftsDirty by remember(project.id) { mutableStateOf(false) }
    var scenarioError by remember { mutableStateOf<String?>(null) }

    var sampleBusy by remember { mutableStateOf(false) }
    var sampleError by remember { mutableStateOf<String?>(null) }
    var sampleJob by remember { mutableStateOf<Job?>(null) }
    var autoSampleKey by remember { mutableStateOf("") }
    var sampleVersion by remember { mutableIntStateOf(0) }

    var fullBusy by remember { mutableStateOf(false) }
    var fullError by remember { mutableStateOf<String?>(null) }
    var fullStage by remember { mutableStateOf("در حال ساخت روایت کامل…") }
    var fullJob by remember { mutableStateOf<Job?>(null) }
    var autoFullKey by remember { mutableStateOf("") }

    var framesBusy by remember { mutableStateOf(false) }
    var framesError by remember { mutableStateOf<String?>(null) }
    var framesStage by remember { mutableStateOf("در حال آماده‌سازی صفحه…") }
    var framesJob by remember { mutableStateOf<Job?>(null) }
    var autoFramesKey by remember { mutableStateOf("") }
    var autoAnimationKey by remember { mutableStateOf("") }
    var framesVersion by remember { mutableIntStateOf(0) }

    var t by remember(project.id) { mutableDoubleStateOf(0.0) }
    var playing by remember(project.id) { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var previewAudioMessage by remember { mutableStateOf<String?>(null) }
    var actionNotice by remember { mutableStateOf<String?>(null) }
    var showCodeSheet by remember { mutableStateOf(false) }
    var codeText by remember { mutableStateOf(project.html) }
    var codeError by remember { mutableStateOf<String?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember(project.title) { mutableStateOf(project.title) }

    val fontCss = remember(context) {
        try {
            val bytes = context.assets.open("noqte.woff2").use { it.readBytes() }
            PixelEngine.fontFaceCss(Base64.getEncoder().encodeToString(bytes))
        } catch (_: Exception) {
            ""
        }
    }

    fun overlayFor(p: Project): String {
        val pTimings = p.timings
        if (!p.narration.subtitlesOn || pTimings.isEmpty()) return ""
        return SubtitleOverlay.buildJs(
            timings = pTimings.map { it.toCueTiming() },
            style = SubtitleStyle.fromId(p.subtitleStyle),
            aspect = p.aspect,
            fontCss = fontCss,
        )
    }
    val previewOverlayJs = remember(timings, project.narrationMode, project.subtitleStyle, aspect, fontCss) {
        overlayFor(project)
    }

    val previewClip: List<PcmClip>? = remember(project.fullAudioPath, step) {
        if (project.fullAudioPath.isBlank()) null else runCatching {
            val f = File(project.fullAudioPath)
            if (!f.exists()) null else WavPcm.parse(f.readBytes())?.let { listOf(PcmClip(0, it)) }
        }.getOrNull()
    }

    fun playAudioFile(path: String) {
        if (path.isBlank()) return
        scope.launch {
            val wav = withContext(Dispatchers.IO) {
                runCatching { File(path).readBytes() }.getOrNull()?.let { WavPcm.parse(it) }
            }
            if (wav != null) previewAudio.playWav(wav)
        }
    }

    fun generateSample() {
        val currentPlan = latestProject.script ?: return
        if (sampleBusy) return
        val spoken = ConversationFlow.sampleSpeechText(currentPlan)
        if (spoken.isBlank()) {
            sampleError = "متن سناریو خالی است."
            return
        }
        sampleJob?.cancel()
        sampleError = null
        sampleBusy = true
        previewAudio.stop()
        val snapshot = latestProject
        sampleJob = scope.launch {
            try {
                val dir = conversationFolder(context, snapshot.id).apply { mkdirs() }
                val tmp = File(dir, "sample_tmp.wav")
                val out = File(dir, "sample.wav")
                tmp.delete()
                val opened = NarrationEngines.open(context, snapshot.voiceName)
                try {
                    opened.synth.setSpeechRate(snapshot.speechRate.coerceIn(0.8f, 1.4f))
                    opened.synth.synthesize(spoken, tmp)
                } finally {
                    try { opened.synth.shutdown() } catch (_: Exception) {}
                }
                if (!tmp.exists() || tmp.length() == 0L) error("فایل نمونه صدا ساخته نشد.")
                if (out.exists()) out.delete()
                if (!tmp.renameTo(out)) {
                    tmp.copyTo(out, overwrite = true)
                    tmp.delete()
                }
                sampleVersion += 1
                onSave(ProjectOps.setSampleAudio(latestProject, out.absolutePath, now()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                sampleError = e.message ?: "ساخت نمونه صدا ناموفق بود."
            } finally {
                sampleBusy = false
                sampleJob = null
            }
        }
    }

    fun generateFull() {
        val currentPlan = latestProject.script ?: return
        if (fullBusy) return
        fullJob?.cancel()
        fullError = null
        fullBusy = true
        fullStage = "در حال ساخت روایت کامل…"
        previewAudio.stop()
        val snapshot = latestProject
        val dur = snapshot.durationSeconds.coerceIn(10, 60)
        fullJob = scope.launch {
            try {
                val dir = conversationFolder(context, snapshot.id).apply { mkdirs() }
                val workDir = File(dir, "measure").apply { mkdirs() }
                val result = NarrationMeasurer(context).measure(
                    plan = currentPlan,
                    durationSeconds = dur,
                    voiceName = snapshot.voiceName,
                    speechRate = snapshot.speechRate.coerceIn(0.8f, 1.4f),
                    workDir = workDir,
                    onProgress = { index, total ->
                        fullStage = "در حال ساخت صدای صحنه ${faInt(index)} از ${faInt(total)}…"
                    },
                )
                when (result) {
                    is MeasureResult.Failure -> fullError = result.message
                    is MeasureResult.Ok -> {
                        fullStage = "در حال ساخت فایل صدا…"
                        val bytes = withContext(Dispatchers.IO) {
                            val pcm = AudioMixdown.build(
                                clips = result.clips,
                                timings = result.timings.map { it.toCueTiming() },
                                totalMs = dur * 1000,
                                musicEnabled = false,
                                sfxEnabled = false,
                                musicVolume = 0f,
                                sampleRate = MusicSfx.SAMPLE_RATE,
                                normalize = true,
                            )
                            WavPcm.encode(WavAudio(MusicSfx.SAMPLE_RATE, 1, pcm))
                        }
                        val out = File(dir, "full.wav")
                        withContext(Dispatchers.IO) {
                            out.parentFile?.mkdirs()
                            out.writeBytes(bytes)
                        }
                        val timingsJson = conversationJson.encodeToString(result.timings)
                        onSave(ProjectOps.setFullNarration(latestProject, timingsJson, out.absolutePath, now()))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                fullError = e.message ?: "ساخت روایت کامل ناموفق بود."
            } finally {
                fullBusy = false
                fullJob = null
            }
        }
    }

    fun captureFrames() {
        val act = activity
        if (act == null) {
            framesError = "ساخت نماهای پیش‌نمایش در این صفحه ممکن نیست."
            return
        }
        val snapshot = latestProject
        if (snapshot.html.isBlank() || framesBusy) return
        framesJob?.cancel()
        framesError = null
        framesBusy = true
        framesStage = "در حال آماده‌سازی صفحه…"
        previewAudio.stop()
        val overlay = overlayFor(snapshot)
        val w = snapshot.aspect.logicalWidth
        val h = snapshot.aspect.logicalHeight
        val dur = snapshot.durationSeconds.coerceIn(10, 60)
        framesJob = scope.launch {
            val renderer = WebViewFrameRenderer(act)
            try {
                val dir = conversationFolder(context, snapshot.id).apply { mkdirs() }
                renderer.prepare(snapshot.html, w, h, overlay, dur.toDouble())
                val paths = ArrayList<String>()
                val times = ConversationFlow.frameTimes(dur)
                for ((index, time) in times.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    framesStage = "در حال ساخت نمای ${faInt(index + 1)} از ${faInt(times.size)}…"
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    renderer.drawFrame(time, bmp)
                    val pixels = IntArray(w * h)
                    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                    val factor = 3
                    val up = FrameScaler.upscale(pixels, w, h, factor)
                    val out = Bitmap.createBitmap(w * factor, h * factor, Bitmap.Config.ARGB_8888)
                    out.setPixels(up, 0, w * factor, 0, 0, w * factor, h * factor)
                    val file = File(dir, ConversationFlow.FRAME_FILE_NAMES.getOrElse(index) { "frame_$index.png" })
                    withContext(Dispatchers.IO) {
                        FileOutputStream(file).use { stream ->
                            out.compress(Bitmap.CompressFormat.PNG, 100, stream)
                        }
                    }
                    bmp.recycle()
                    out.recycle()
                    paths += file.absolutePath
                }
                framesVersion += 1
                onSave(ProjectOps.setFrames(latestProject, paths, now()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                framesError = e.message ?: "ساخت نماهای پیش‌نمایش ناموفق بود."
            } finally {
                renderer.release()
                framesBusy = false
                framesJob = null
            }
        }
    }

    fun startPreviewAudio(from: Double) {
        val clip = previewClip
        if (clip == null) {
            previewAudioMessage = "فایل صدای روایت پیدا نشد."
            return
        }
        previewAudioMessage = null
        previewAudio.play(
            fromSeconds = from,
            durationSeconds = duration,
            clips = clip,
            timings = timings.map { it.toCueTiming() },
            musicEnabled = project.musicEnabled,
            sfxEnabled = project.sfxEnabled,
            musicVolume = project.musicVolume,
        )
    }

    fun togglePlay() {
        if (playing) {
            playing = false
            previewAudio.stop()
        } else {
            playing = true
            startPreviewAudio(t)
        }
    }

    fun startExport() {
        val snapshot = latestProject
        if (snapshot.html.isBlank()) return
        val check = ContractValidator.validate(snapshot.html, duration.toDouble())
        if (!check.valid) {
            actionNotice = "کد فعلی معتبر نیست؛ آن را از «نمایش کد» اصلاح کنید."
            return
        }
        playing = false
        previewAudio.stop()
        actionNotice = null
        exportManager.reset()
        val meta = MetadataBuilder.build(snapshot.title, snapshot.script, snapshot.topic)
        exportManager.start(
            request = ExportRequest(
                html = snapshot.html,
                spec = VideoSpec(aspect, duration, 30),
                options = ExportOptions(
                    mode = narrationMode,
                    voiceName = snapshot.voiceName,
                    speechRate = speechRate,
                    subtitleStyle = subtitleStyle,
                    musicEnabled = snapshot.musicEnabled,
                    sfxEnabled = snapshot.sfxEnabled,
                    musicVolume = snapshot.musicVolume,
                ),
                metadata = meta,
                scriptPlan = snapshot.script,
            ),
            projectId = snapshot.id,
        )
    }

    fun restoreVersion(index: Int) {
        val restored = ProjectOps.restoreVersion(latestProject, index, now())
        val updated = ProjectOps.invalidateFrames(restored, now())
        onSave(updated)
        codeText = restored.html
        codeError = null
        playing = false
        previewAudio.stop()
        exportManager.reset()
    }

    fun copyMetadata() {
        val snapshot = latestProject
        val meta = MetadataBuilder.build(snapshot.title, snapshot.script, snapshot.topic)
        val text = buildString {
            append(meta.title)
            if (meta.description.isNotBlank()) append("\n\n").append(meta.description)
            if (meta.hashtags.isNotEmpty()) append("\n\n").append(meta.hashtags.joinToString(" "))
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("video metadata", text))
        actionNotice = "متن انتشار کپی شد."
    }

    // Keep drafts in sync when the saved script changes from outside (generation, approval).
    LaunchedEffect(project.scriptJson) {
        val saved = latestProject.script?.scenes?.map { it.narration } ?: emptyList()
        if (!draftsDirty) drafts = saved
    }

    DisposableEffect(Unit) {
        onDispose {
            sampleJob?.cancel()
            fullJob?.cancel()
            framesJob?.cancel()
            previewAudio.release()
        }
    }

    // New project from the home composer: write the script once.
    LaunchedEffect(autoStartScript, project.id) {
        if (autoStartScript && plan == null && html.isBlank() && !genState.running && genState.error == null) {
            generationManager.startScript(latestProject, aspect, duration)
        }
    }

    // Scenario approved: build the first-sentence voice sample when it is missing.
    LaunchedEffect(step, project.id, project.sampleAudioPath, plan != null) {
        if (step != ConversationStep.SAMPLE || plan == null) return@LaunchedEffect
        if (fileExists(project.sampleAudioPath)) return@LaunchedEffect
        if (!sampleBusy && sampleError == null) {
            val key = "${project.id}:${project.scriptJson.length}:${project.scriptJson.hashCode()}"
            if (autoSampleKey != key) {
                autoSampleKey = key
                generateSample()
            }
        }
    }

    // Sample approved: build the full narration WAV and timeline when it is missing.
    LaunchedEffect(step, project.id, project.fullAudioPath, project.timingsJson) {
        if (step != ConversationStep.FULL_AUDIO) return@LaunchedEffect
        if (!fullBusy && fullError == null && project.fullAudioPath.isBlank()) {
            val key = "${project.id}:${project.timingsJson.hashCode()}:${project.sampleAudioPath}"
            if (autoFullKey != key) {
                autoFullKey = key
                generateFull()
            }
        }
    }

    // Full narration ready and no animation code yet: write the animation code once.
    LaunchedEffect(step, html.isBlank(), genState.running, genState.error, plan != null, timingsFresh) {
        if (step != ConversationStep.FRAMES || plan == null || !timingsFresh) return@LaunchedEffect
        if (html.isBlank() && !genState.running && genState.error == null) {
            val key = "${project.id}:${project.timingsJson.hashCode()}"
            if (autoAnimationKey != key) {
                autoAnimationKey = key
                generationManager.startAnimation(latestProject, aspect, duration, plan, timings)
            }
        }
    }

    // Animation code present but frames missing or outdated: capture the three frames once.
    LaunchedEffect(step, html, project.timingsJson, project.subtitleStyle, framesBusy, framesError, showCodeSheet, project.framePaths) {
        if (step != ConversationStep.FRAMES || html.isBlank() || framesBusy || framesError != null || showCodeSheet) {
            return@LaunchedEffect
        }
        if (ConversationFlow.framesReady(project, { fileExists(it) })) return@LaunchedEffect
        val key = "${project.id}:${html.hashCode()}:${project.timingsJson.hashCode()}:${project.subtitleStyle}"
        if (autoFramesKey != key) {
            autoFramesKey = key
            captureFrames()
        }
    }

    // An old export result becomes stale when the code, script or audio settings change.
    LaunchedEffect(html, project.scriptJson, project.narrationMode, project.voiceName, project.speechRate, project.subtitleStyle, project.musicEnabled, project.sfxEnabled, project.musicVolume) {
        val st = exportManager.state.value
        if (st is ExportState.Done || st is ExportState.Failed || st is ExportState.Cancelled) {
            exportManager.reset()
        }
    }

    // Keep the code sheet in sync with generated code and restores.
    LaunchedEffect(project.html) {
        if (!showCodeSheet && codeText.trim() != project.html.trim()) codeText = project.html
    }

    // Auto-validate and auto-save code edits inside the code sheet (debounced, coalesced history).
    // The effect is keyed on the text only, so closing the sheet does not cancel a pending save.
    LaunchedEffect(codeText) {
        if (!showCodeSheet) return@LaunchedEffect
        val trimmed = codeText.trim()
        if (trimmed == latestProject.html) {
            codeError = null
            return@LaunchedEffect
        }
        delay(700)
        if (trimmed.isBlank()) {
            codeError = "کد خالی است."
            return@LaunchedEffect
        }
        val check = ContractValidator.validate(trimmed, duration.toDouble())
        if (check.valid) {
            codeError = null
            playing = false
            previewAudio.stop()
            var updated = ProjectOps.setHtml(
                latestProject,
                trimmed,
                ProjectOps.CODE_EDIT_NOTE,
                now(),
                ProjectOps.CODE_EDIT_COALESCE_MS,
            )
            updated = ProjectOps.invalidateFrames(updated, now())
            exportManager.reset()
            onSave(updated)
        } else {
            codeError = "کد معتبر نیست:\n${check.message}"
        }
    }

    val sampleDurationMs = remember(project.sampleAudioPath, sampleVersion) { wavDurationMs(project.sampleAudioPath) }
    val fullDurationMs = remember(project.fullAudioPath) { wavDurationMs(project.fullAudioPath) }
    val validCurrentHtml = remember(html, duration) {
        html.isNotBlank() && ContractValidator.validate(html, duration.toDouble()).valid
    }
    val liveDone = exportState as? ExportState.Done
    val doneReached = step == ConversationStep.DONE
    val finalDone: ExportState.Done? = when {
        liveDone != null && liveDone.projectId == project.id -> liveDone
        project.hasExport -> {
            val meta = MetadataBuilder.build(project.title, plan, project.topic)
            ExportState.Done(
                uri = Uri.parse(project.lastExportUri),
                displayPath = project.lastExportDisplayPath,
                fileName = project.lastExportName,
                sizeBytes = 0L,
                hasAudio = narrationMode.narrationOn,
                title = meta.title,
                description = meta.description,
                hashtags = meta.hashtags,
                projectId = project.id,
            )
        }
        else -> null
    }
    val framesReady = ConversationFlow.framesReady(project, { fileExists(it) })

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = project.title.ifBlank { "پروژه بی‌نام" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${faDigits(aspect.id)} · ${faInt(duration)} ثانیه",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "گزینه‌های بیشتر")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("تغییر نام پروژه") },
                                onClick = {
                                    showMenu = false
                                    renameText = latestProject.title
                                    showRename = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("ساخت دوباره سناریو") },
                                enabled = plan != null && !genState.running && project.topic.isNotBlank(),
                                onClick = {
                                    showMenu = false
                                    playing = false
                                    previewAudio.stop()
                                    exportManager.reset()
                                    draftsDirty = false
                                    generationManager.startScript(latestProject, aspect, duration)
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Regenerating the script while a scenario already exists.
            if (plan != null && genState.running) {
                MessageCard {
                    StepProgressRow(
                        text = genState.stage.ifBlank { "در حال نوشتن سناریو…" },
                        onCancel = { generationManager.cancel(project.id) },
                    )
                }
            }
            if (plan != null && genState.error != null) {
                ErrorCard(
                    message = genState.error.orEmpty(),
                    actionLabel = "تنظیمات هوش مصنوعی",
                    onAction = onOpenSettings,
                )
            }

            // 1. Scenario card.
            if (plan == null) {
                MessageCard {
                    Text(
                        text = if (genState.running) "در حال نوشتن سناریو" else "سناریوی ویدیو",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    when {
                        genState.running -> StepProgressRow(
                            text = genState.stage.ifBlank { "در حال نوشتن سناریو…" },
                            onCancel = { generationManager.cancel(project.id) },
                        )
                        genState.error != null -> ErrorCard(
                            message = genState.error.orEmpty(),
                            actionLabel = "تنظیمات هوش مصنوعی",
                            onAction = onOpenSettings,
                        )
                        else -> {
                            genState.notice?.let { MutedText(it) }
                            MutedText("سناریو برای موضوع «${project.topic}» ساخته می‌شود.")
                            PrimaryAction(
                                text = if (project.topic.isBlank()) "موضوع خالی است" else "ساخت سناریو",
                                enabled = project.topic.isNotBlank() && !genState.running,
                                onClick = {
                                    generationManager.clearError(project.id)
                                    generationManager.startScript(latestProject, aspect, duration)
                                },
                            )
                        }
                    }
                }
            } else if (!doneReached && step == ConversationStep.SCENARIO) {
                MessageCard {
                    Text("سناریو", style = MaterialTheme.typography.titleMedium)
                    genState.notice?.let { MutedText(it) }
                    MutedText("متن هر صحنه را بخوانید یا ویرایش کنید، سپس سناریو را تأیید کنید.")
                    plan.scenes.forEachIndexed { index, scene ->
                        OutlinedTextField(
                            value = drafts.getOrElse(index) { scene.narration },
                            onValueChange = { value ->
                                val list = drafts.toMutableList()
                                while (list.size < plan.scenes.size) list.add("")
                                list[index] = value
                                drafts = list
                                draftsDirty = true
                                scenarioError = null
                            },
                            label = { Text("صحنه ${faInt(index + 1)}") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    scenarioError?.let { ErrorCard(it) }
                    PrimaryAction(
                        text = "تأیید سناریو",
                        enabled = !genState.running && drafts.size >= plan.scenes.size && drafts.all { it.isNotBlank() },
                        onClick = {
                            val clean = plan.scenes.mapIndexed { index, scene ->
                                scene.copy(narration = drafts.getOrElse(index) { scene.narration }.trim())
                            }
                            if (clean.isEmpty() || clean.any { it.narration.isBlank() }) {
                                scenarioError = "متن همه صحنه‌ها باید نوشته شود."
                            } else {
                                playing = false
                                previewAudio.stop()
                                exportManager.reset()
                                draftsDirty = false
                                onSave(ProjectOps.approveScenario(latestProject, plan.copy(scenes = clean), now()))
                            }
                        },
                    )
                }
            } else {
                CompletedStepRow("سناریو تأیید شد")
            }

            // 2. Voice sample card.
            if (plan != null && project.scenarioApproved) {
                if (!doneReached && step == ConversationStep.SAMPLE) {
                    MessageCard {
                        Text("نمونه صدا", style = MaterialTheme.typography.titleMedium)
                        val firstSentence = ConversationFlow.sampleSpeechText(plan)
                        if (firstSentence.isNotBlank()) {
                            Text(firstSentence, style = MaterialTheme.typography.bodyMedium)
                        }
                        MutedText("نمونه از جمله اول سناریو ساخته می‌شود تا صدای روایت را پیش از ساخت کامل بشنوید.")
                        when {
                            sampleBusy -> StepProgressRow(
                                text = "در حال ساخت نمونه صدا…",
                                onCancel = {
                                    sampleJob?.cancel()
                                    sampleJob = null
                                    sampleBusy = false
                                    previewAudio.stop()
                                },
                            )
                            sampleError != null -> ErrorCard(
                                message = sampleError.orEmpty(),
                            )
                            else -> {
                                if (fileExists(project.sampleAudioPath)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        SecondaryAction("پخش نمونه") { playAudioFile(project.sampleAudioPath) }
                                        sampleDurationMs?.let { MutedText(formatSeconds(it)) }
                                    }
                                } else {
                                    MutedText("نمونه صدا هنوز ساخته نشده است.")
                                }
                            }
                        }
                        PrimaryAction(
                            text = "تأیید صدا",
                            enabled = !sampleBusy && fileExists(project.sampleAudioPath),
                            onClick = {
                                previewAudio.stop()
                                onSave(ProjectOps.approveSample(latestProject, now()))
                            },
                        )
                        SecondaryAction(
                            text = "نمونه دیگر",
                            enabled = !sampleBusy,
                            onClick = {
                                sampleError = null
                                generateSample()
                            },
                        )
                    }
                } else {
                    CompletedStepRow("صدا تأیید شد")
                }
            }

            // 3. Full narration card.
            if (plan != null && project.sampleApproved) {
                val fullComplete = timingsFresh && fileExists(project.fullAudioPath)
                if (!doneReached && step == ConversationStep.FULL_AUDIO) {
                    MessageCard {
                        Text("روایت کامل", style = MaterialTheme.typography.titleMedium)
                        MutedText("روایت همه صحنه‌ها با همان صدای نمونه ساخته می‌شود و زمان‌بندی آن با ویدیو هماهنگ می‌ماند.")
                        when {
                            fullBusy -> StepProgressRow(
                                text = fullStage,
                                onCancel = {
                                    fullJob?.cancel()
                                    fullJob = null
                                    fullBusy = false
                                    previewAudio.stop()
                                    fullStage = "در حال ساخت روایت کامل…"
                                },
                            )
                            fullError != null -> ErrorCard(
                                message = fullError.orEmpty(),
                                actionLabel = "تلاش دوباره",
                                onAction = {
                                    fullError = null
                                    generateFull()
                                },
                            )
                            else -> {
                                MutedText("ساخت روایت کامل متوقف شد.")
                                SecondaryAction("ساخت دوباره روایت") {
                                    fullError = null
                                    generateFull()
                                }
                            }
                        }
                    }
                } else if (fullComplete) {
                    CompletedStepRow(
                        text = "روایت کامل آماده شد" + (fullDurationMs?.let { " · ${formatSeconds(it)}" } ?: ""),
                        trailing = {
                            SecondaryAction("پخش روایت") { playAudioFile(project.fullAudioPath) }
                        },
                    )
                }
            }

            // 4. Build message with the code link, then the frames card.
            if (plan != null && project.sampleApproved && timingsFresh) {
                if (html.isBlank()) {
                    if (!doneReached && step == ConversationStep.FRAMES) {
                        MessageCard {
                            Text("کد انیمیشن", style = MaterialTheme.typography.titleMedium)
                            when {
                                genState.running -> StepProgressRow(
                                    text = genState.stage.ifBlank { "در حال نوشتن کد انیمیشن…" },
                                    onCancel = { generationManager.cancel(project.id) },
                                )
                                genState.error != null -> {
                                    ErrorCard(
                                        message = genState.error.orEmpty(),
                                        actionLabel = "تنظیمات هوش مصنوعی",
                                        onAction = onOpenSettings,
                                    )
                                    SecondaryAction("تلاش دوباره") {
                                        generationManager.clearError(project.id)
                                        generationManager.startAnimation(latestProject, aspect, duration, plan, timings)
                                    }
                                }
                                else -> {
                                    genState.notice?.let { MutedText(it) }
                                    MutedText("کد انیمیشن هنوز ساخته نشده است.")
                                    SecondaryAction("ساخت کد انیمیشن") {
                                        generationManager.startAnimation(latestProject, aspect, duration, plan, timings)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "کد انیمیشن ساخته شد",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                codeText = latestProject.html
                                codeError = null
                                showCodeSheet = true
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("نمایش کد")
                        }
                    }

                    if (!doneReached && step == ConversationStep.FRAMES) {
                        MessageCard {
                            Text("نماهای پیش‌نمایش", style = MaterialTheme.typography.titleMedium)
                            MutedText("سه نمای ابتدا، وسط و انتها از خود انیمیشن گرفته می‌شود.")
                            when {
                                framesBusy -> StepProgressRow(
                                    text = framesStage,
                                    onCancel = {
                                        framesJob?.cancel()
                                        framesJob = null
                                        framesBusy = false
                                        previewAudio.stop()
                                    },
                                )
                                framesError != null -> ErrorCard(
                                    message = framesError.orEmpty(),
                                    actionLabel = "تلاش دوباره",
                                    onAction = {
                                        framesError = null
                                        captureFrames()
                                    },
                                )
                                framesReady -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ConversationFlow.FRAME_LABELS.forEachIndexed { index, label ->
                                            FramePreview(
                                                path = project.framePaths.getOrElse(index) { "" },
                                                label = label,
                                                version = framesVersion,
                                                ratio = aspect.logicalWidth.toFloat() / aspect.logicalHeight.toFloat(),
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                                else -> MutedText("نماها هنوز ساخته نشده‌اند.")
                            }
                            if (framesReady) {
                                PrimaryAction(
                                    text = "تأیید نماها",
                                    enabled = !framesBusy,
                                    onClick = {
                                        playing = false
                                        previewAudio.stop()
                                        t = 0.0
                                        onSave(ProjectOps.approveFrames(latestProject, now()))
                                    },
                                )
                                SecondaryAction(
                                    text = "بازسازی",
                                    enabled = !framesBusy,
                                    onClick = {
                                        framesError = null
                                        captureFrames()
                                    },
                                )
                            } else if (!framesBusy && framesError == null) {
                                SecondaryAction("ساخت نماها") { captureFrames() }
                            }
                        }
                    } else if (step.ordinal > ConversationStep.FRAMES.ordinal || doneReached) {
                        CompletedStepRow("نماها تأیید شد")
                    }
                }
            }

            // 5. Inline video preview and MP4 export.
            if (plan != null && timingsFresh && project.framesApproved) {
                if (!doneReached && step == ConversationStep.PREVIEW) {
                    MessageCard {
                        Text("پیش‌نمایش ویدیو", style = MaterialTheme.typography.titleMedium)
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val ratio = aspect.logicalWidth.toFloat() / aspect.logicalHeight.toFloat()
                            val maxPreviewHeight = 380.dp
                            val previewWidth = if (maxWidth / ratio <= maxPreviewHeight) maxWidth else maxPreviewHeight * ratio
                            Box(
                                modifier = Modifier
                                    .width(previewWidth)
                                    .aspectRatio(ratio)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.Black)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                PreviewWebView(
                                    html = html,
                                    t = t,
                                    playing = playing,
                                    durationSeconds = duration,
                                    overlayJs = previewOverlayJs,
                                    onTime = { t = it },
                                    onLoop = { startPreviewAudio(0.0) },
                                    onError = { previewError = it },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SecondaryAction(if (playing) "توقف" else "پخش") { togglePlay() }
                            Slider(
                                value = t.toFloat().coerceIn(0f, duration.toFloat()),
                                onValueChange = { value ->
                                    playing = false
                                    previewAudio.stop()
                                    t = value.toDouble()
                                },
                                valueRange = 0f..duration.toFloat(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            MutedText(formatClock(t))
                            MutedText(formatClock(duration.toDouble()))
                        }
                        previewError?.let { error ->
                            ErrorCard(
                                message = error,
                                actionLabel = "نمایش کد",
                                onAction = {
                                    previewError = null
                                    codeText = latestProject.html
                                    codeError = null
                                    showCodeSheet = true
                                },
                            )
                        }
                        previewAudioMessage?.let { MutedText(it) }
                        when (val st = exportState) {
                            is ExportState.Preparing -> StepProgressRow(
                                text = st.message,
                                onCancel = { exportManager.cancel() },
                            )
                            is ExportState.Running -> StepProgressRow(
                                text = "در حال ساخت ویدیو… ${faInt(st.percent)}٪ (${faInt(st.frame)} از ${faInt(st.total)})",
                                onCancel = { exportManager.cancel() },
                            )
                            is ExportState.Failed -> ErrorCard(
                                message = st.message,
                            )
                            is ExportState.Cancelled -> MutedText("خروجی لغو شد. فایلی ساخته نشد.")
                            else -> Unit
                        }
                        actionNotice?.let { MutedText(it) }
                        val exportBusy = exportState is ExportState.Preparing || exportState is ExportState.Running
                        PrimaryAction(
                            text = "تأیید و ساخت MP4",
                            enabled = !exportBusy && validCurrentHtml,
                            onClick = { startExport() },
                        )
                        if (!validCurrentHtml) {
                            MutedText("کد فعلی معتبر نیست؛ از «نمایش کد» اصلاح کنید.")
                        }
                    }
                } else if (doneReached) {
                    CompletedStepRow("پیش‌نمایش تأیید شد")
                }
            }

            // 6. Final card.
            if (doneReached) {
                val done = finalDone
                if (done != null) {
                    FinalCard(
                        done = done,
                        notice = actionNotice,
                        onShare = {
                            actionNotice = if (FileActions.shareVideo(context, done.uri)) null else "برنامه‌ای برای اشتراک‌گذاری پیدا نشد."
                        },
                        onOpenVideo = {
                            actionNotice = if (FileActions.openVideo(context, done.uri)) null else "پخش‌کننده‌ای برای ویدیو پیدا نشد."
                        },
                        onOpenFolder = {
                            actionNotice = if (FileActions.openFolder(context, OutputNaming.RELATIVE_PATH)) null else "برنامه فایل‌مدیر برای باز کردن پوشه پیدا نشد."
                        },
                        onCopyMetadata = { copyMetadata() },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("تغییر نام پروژه") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("نام پروژه") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newTitle = renameText.trim()
                        if (newTitle.isNotEmpty()) {
                            onSave(ProjectOps.rename(latestProject, newTitle, now()))
                            showRename = false
                        }
                    },
                    enabled = renameText.trim().isNotEmpty(),
                ) { Text("ذخیره") }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("انصراف") }
            },
        )
    }

    if (showCodeSheet) {
        CodeSheet(
            code = codeText,
            error = codeError,
            history = project.htmlHistory,
            onCodeChange = { codeText = it },
            onRestore = { index -> restoreVersion(index) },
            onDismiss = { showCodeSheet = false },
        )
    }
}

@Composable
private fun MessageCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun CompletedStepRow(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Check,
            contentDescription = "انجام شد",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
private fun PrimaryAction(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
    ) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SecondaryAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(text)
    }
}

@Composable
private fun StepProgressRow(text: String, onCancel: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (onCancel != null) {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text("لغو") }
        }
    }
}

@Composable
private fun FramePreview(path: String, label: String, version: Int, ratio: Float, modifier: Modifier = Modifier) {
    val bitmap = remember(path, version) {
        if (path.isBlank()) null else runCatching {
            val file = File(path)
            if (!file.exists()) null else BitmapFactory.decodeFile(path)?.asImageBitmap()
        }.getOrNull()
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FinalCard(
    done: ExportState.Done,
    notice: String?,
    onShare: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenFolder: () -> Unit,
    onCopyMetadata: () -> Unit,
) {
    MessageCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text("ویدیو آماده شد", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (done.displayPath.isNotBlank()) {
            Text(
                text = done.displayPath,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val details = buildString {
            append(if (done.hasAudio) "دارای صدا" else "بی‌صدا")
            if (done.sizeBytes > 0) {
                val mb = (done.sizeBytes / (1024 * 1024)).toInt()
                append(" · ")
                append(faInt(mb))
                append(" مگابایت")
            }
        }
        Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (done.title.isNotBlank()) {
            Text("عنوان: ${done.title}", style = MaterialTheme.typography.bodySmall)
        }
        if (done.description.isNotBlank()) {
            Text(done.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (done.hashtags.isNotEmpty()) {
            Text(done.hashtags.joinToString(" "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        done.warning?.let { warn ->
            Text(warn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        PrimaryAction(text = "اشتراک‌گذاری ویدیو", onClick = onShare)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SecondaryAction("باز کردن ویدیو") { onOpenVideo() }
            SecondaryAction("پوشه") { onOpenFolder() }
        }
        SecondaryAction("کپی متن انتشار") { onCopyMetadata() }
        notice?.let { MutedText(it) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CodeSheet(
    code: String,
    error: String?,
    history: List<ir.pixelstudio.app.core.CodeVersion>,
    onCodeChange: (String) -> Unit,
    onRestore: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("کد انیمیشن", style = MaterialTheme.typography.titleMedium)
            MutedText("تغییرات معتبر به‌طور خودکار ذخیره می‌شود. با تغییر کد، نماها دوباره ساخته می‌شوند.")
            OutlinedTextField(
                value = code,
                onValueChange = onCodeChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 10,
                maxLines = 18,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp),
            )
            if (error != null) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (history.isNotEmpty()) {
                Text("نسخه‌های قبلی", style = MaterialTheme.typography.titleSmall)
                history.forEachIndexed { index, version ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = version.note.ifBlank { "نسخه قبلی" },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            MutedText(
                                faDigits(
                                    java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
                                        .format(java.util.Date(version.savedAt)),
                                ),
                            )
                        }
                        SecondaryAction("بازگردانی", enabled = version.html.isNotBlank()) { onRestore(index) }
                    }
                }
            }
        }
    }
}

/**
 * Preview WebView. Uses the exact same PagePreparer (pixel engine + app-owned clock) and
 * SubtitleOverlay as export, so preview and exported frames match.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PreviewWebView(
    html: String,
    t: Double,
    playing: Boolean,
    durationSeconds: Int,
    overlayJs: String,
    onTime: (Double) -> Unit,
    onLoop: () -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var ready by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val latestT by rememberUpdatedState(t)
    val latestOnTime by rememberUpdatedState(onTime)
    val latestOnLoop by rememberUpdatedState(onLoop)
    val latestOnError by rememberUpdatedState(onError)

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    databaseEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = true
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setSupportZoom(false)
                    javaScriptCanOpenWindowsAutomatically = false
                }
                overScrollMode = android.view.View.OVER_SCROLL_NEVER
                setBackgroundColor(android.graphics.Color.BLACK)
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        val url = request?.url?.toString().orEmpty()
                        if (url.startsWith("data:") || url.startsWith("about:")) return null
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                    override fun onPageFinished(view: WebView?, url: String?) {
                        ready = true
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                        if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                            latestOnError("خطای صفحه: ${consoleMessage.message().take(160)}")
                        }
                        return true
                    }
                }
                webView = this
            }
        },
    )

    LaunchedEffect(html) {
        ready = false
        val wv = webView ?: return@LaunchedEffect
        if (html.isNotBlank()) {
            wv.loadDataWithBaseURL(null, PagePreparer.prepare(html), "text/html", "UTF-8", null)
        } else {
            wv.loadUrl("about:blank")
        }
    }

    LaunchedEffect(ready, overlayJs) {
        if (!ready) return@LaunchedEffect
        val wv = webView ?: return@LaunchedEffect
        if (overlayJs.isNotBlank()) {
            wv.evaluateJavascript(overlayJs, null)
        } else {
            wv.evaluateJavascript(
                "(function(){var o=document.getElementById('ps-sub-overlay');if(o&&o.parentNode)o.parentNode.removeChild(o);})()",
                null,
            )
        }
        // Show the first frame immediately and surface contract errors.
        wv.evaluateJavascript(PagePreparer.probeJs()) { value ->
            val v = value.orEmpty()
            if (v.contains("MISSING") || v.contains("ERR:") || v.contains("BAD_")) {
                latestOnError("صفحه با قرارداد زمان سازگار نیست: ${v.trim('"').take(120)}")
            }
        }
    }

    LaunchedEffect(t, ready, html) {
        if (!ready) return@LaunchedEffect
        val wv = webView ?: return@LaunchedEffect
        wv.evaluateJavascript(PagePreparer.seekJs(t)) { value ->
            val v = value.orEmpty()
            if (v.contains("ERR:")) {
                latestOnError("خطای انیمیشن در ثانیه ${String.format(Locale.US, "%.1f", t)}: ${v.trim('"').removePrefix("ERR:").take(140)}")
            }
        }
    }

    LaunchedEffect(playing, ready, html) {
        if (!playing || !ready) return@LaunchedEffect
        var last = System.nanoTime()
        while (isActive) {
            delay(33)
            val nowNs = System.nanoTime()
            val dt = (nowNs - last) / 1_000_000_000.0
            last = nowNs
            var nt = latestT + dt
            if (nt >= durationSeconds) {
                nt = 0.0
                latestOnTime(nt)
                latestOnLoop()
            } else {
                latestOnTime(nt)
            }
        }
    }
}
