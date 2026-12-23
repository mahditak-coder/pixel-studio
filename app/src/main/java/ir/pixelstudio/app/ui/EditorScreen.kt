package ir.pixelstudio.app.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.speech.tts.Voice
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ir.pixelstudio.app.R
import ir.pixelstudio.app.audio.AndroidTtsEngine
import ir.pixelstudio.app.audio.MeasureResult
import ir.pixelstudio.app.audio.NEURAL_ENGINE_UNAVAILABLE_HELP
import ir.pixelstudio.app.audio.NarrationMeasurer
import ir.pixelstudio.app.audio.NarrationVoices
import ir.pixelstudio.app.audio.NeuralTtsEngine
import ir.pixelstudio.app.audio.PreviewAudioPlayer
import ir.pixelstudio.app.audio.TTS_ENGINE_MISSING_HELP
import ir.pixelstudio.app.audio.TTS_FA_VOICE_MISSING_HELP
import ir.pixelstudio.app.audio.TtsException
import ir.pixelstudio.app.core.AspectRatio
import ir.pixelstudio.app.core.ContractValidator
import ir.pixelstudio.app.core.GenerationManager
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.MetadataBuilder
import ir.pixelstudio.app.core.NarrationCue
import ir.pixelstudio.app.core.NarrationParse
import ir.pixelstudio.app.core.NarrationParser
import ir.pixelstudio.app.core.NarrationTiming
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.PagePreparer
import ir.pixelstudio.app.core.PcmClip
import ir.pixelstudio.app.core.PixelEngine
import ir.pixelstudio.app.core.Project
import ir.pixelstudio.app.core.ProjectOps
import ir.pixelstudio.app.core.ScriptPlan
import ir.pixelstudio.app.core.SceneTiming
import ir.pixelstudio.app.core.ScriptValidator
import ir.pixelstudio.app.core.SubtitleOverlay
import ir.pixelstudio.app.core.SubtitleStyle
import ir.pixelstudio.app.core.VideoSpec
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.render.ExportOptions
import ir.pixelstudio.app.render.ExportRequest
import ir.pixelstudio.app.render.ExportState
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import ir.pixelstudio.app.tts.NeuralVoiceModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Project screen with three segments: Preview / Script / Code.
 * Flow: review script (with fact-check flags) -> measure real voice durations -> generate animation
 * from those timings -> preview with the same renderer as export -> export.
 * One primary action at the bottom; everything auto-saves; generation and export survive navigation.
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
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    val aspect = project.aspect
    val duration = project.durationSeconds.coerceIn(10, 60)
    val html = project.html
    val narrationMode = project.narration
    val speechRate = project.speechRate.coerceIn(0.8f, 1.4f)
    val subtitleStyle = SubtitleStyle.fromId(project.subtitleStyle)
    val plan: ScriptPlan? = project.script
    val timings: List<SceneTiming> = project.timings
    val timingsFresh = plan != null && timings.size == plan.scenes.size && timings.isNotEmpty() &&
        timings.map { it.text } == plan.scenes.map { it.narration.trim() }

    val genStates by generationManager.states.collectAsState()
    val genState = genStates[project.id] ?: ir.pixelstudio.app.core.GenState()
    val exportState by exportManager.state.collectAsState()

    fun now(): Long = System.currentTimeMillis()
    fun saveProject(updated: Project) {
        onSave(updated)
    }

    var tab by remember { mutableIntStateOf(0) }
    var t by remember { mutableDoubleStateOf(0.0) }
    var playing by remember { mutableStateOf(false) }
    var codeText by remember { mutableStateOf(project.html) }
    var codeError by remember { mutableStateOf<String?>(null) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(project.title) }
    var actionNotice by remember { mutableStateOf<String?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var previewAudioMessage by remember { mutableStateOf<String?>(null) }
    var previewClips by remember(project.id, project.timingsJson, project.voiceName, project.speechRate) { mutableStateOf<List<PcmClip>?>(null) }
    var measuring by remember { mutableStateOf(false) }
    var measureStage by remember { mutableStateOf<String?>(null) }
    var measureError by remember { mutableStateOf<String?>(null) }

    // --- Local narration engines for "play sample" in the audio sheet ---
    val previewTts = remember { AndroidTtsEngine(context) }
    var ttsReady by remember { mutableStateOf<Boolean?>(null) }
    var neuralReady by remember { mutableStateOf<Boolean?>(null) }
    var ttsVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var ttsFaAvailable by remember { mutableStateOf(false) }
    var ttsMessage by remember { mutableStateOf<String?>(null) }
    var sampleBusy by remember { mutableStateOf(false) }
    var sampleJob by remember { mutableStateOf<Job?>(null) }
    var sampleGeneration by remember { mutableIntStateOf(0) }
    val previewAudio = remember { PreviewAudioPlayer() }

    fun stopSample() {
        sampleGeneration += 1
        sampleJob?.cancel()
        sampleJob = null
        sampleBusy = false
        previewTts.stop()
        previewAudio.stop()
    }

    LaunchedEffect(Unit) {
        neuralReady = withContext(Dispatchers.IO) { NeuralVoiceModel.isAvailable(context) }
        val ok = previewTts.connect()
        ttsReady = ok
        if (ok) {
            ttsVoices = previewTts.voices()
            ttsFaAvailable = previewTts.isFaAvailable()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            sampleJob?.cancel()
            previewTts.shutdown()
            previewAudio.release()
        }
    }

    // Entry from the home composer: generate the script for a brand new project once.
    LaunchedEffect(autoStartScript, project.id) {
        if (autoStartScript && !project.hasScript && project.html.isBlank() && !genState.running && genState.error == null) {
            generationManager.startScript(project, aspect, duration)
        }
    }

    // Keep the code editor in sync with model output / restores / edits saved elsewhere.
    LaunchedEffect(project.html) {
        if (codeText.trim() != project.html.trim()) {
            codeText = project.html
            codeError = null
        }
    }

    // An old export result becomes stale when the code, script or audio settings change.
    LaunchedEffect(html, project.scriptJson, project.narrationMode, project.voiceName, project.speechRate, project.subtitleStyle, project.musicEnabled, project.sfxEnabled, project.musicVolume) {
        val st = exportManager.state.value
        if (st is ExportState.Done || st is ExportState.Failed || st is ExportState.Cancelled) {
            exportManager.reset()
        }
    }

    // Auto-validate and auto-save code edits (debounced, coalesced so history is not flooded).
    LaunchedEffect(codeText, tab) {
        if (tab != 2 || genState.running) return@LaunchedEffect
        val trimmed = codeText.trim()
        if (trimmed == project.html) {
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
            saveProject(
                ProjectOps.setHtml(project, trimmed, ProjectOps.CODE_EDIT_NOTE, now(), ProjectOps.CODE_EDIT_COALESCE_MS),
            )
        } else {
            codeError = "کد معتبر نیست:\n${check.message}"
        }
    }

    // --- Preview timings: measured when available, otherwise estimates (display only) ---
    val previewCues: List<NarrationCue> = remember(html, project.scriptJson) {
        val p = plan
        if (p != null && p.scenes.isNotEmpty()) {
            p.scenes.map { NarrationCue(0.0, it.narration.trim()) }
        } else {
            val parsed = NarrationParser.parse(html)
            (parsed as? NarrationParse.Ok)?.cues.orEmpty()
        }
    }
    val previewTimings = remember(timingsFresh, project.timingsJson, previewCues, speechRate, duration) {
        if (timingsFresh) timings.map { it.toCueTiming() }
        else if (previewCues.isNotEmpty()) NarrationTiming.estimateTimings(previewCues, duration, speechRate)
        else emptyList()
    }
    val fontCss = remember(context) {
        try {
            val bytes = context.assets.open("noqte.woff2").use { it.readBytes() }
            PixelEngine.fontFaceCss(Base64.getEncoder().encodeToString(bytes))
        } catch (e: Exception) {
            ""
        }
    }
    val previewOverlayJs = remember(previewTimings, project.narrationMode, subtitleStyle, aspect, fontCss) {
        if (narrationMode.subtitlesOn && previewTimings.isNotEmpty()) {
            SubtitleOverlay.buildJs(previewTimings, subtitleStyle, aspect, fontCss)
        } else ""
    }
    val latestT by rememberUpdatedState(t)
    val latestPlaying by rememberUpdatedState(playing)

    fun startPreviewAudio(from: Double) {
        val clips = previewClips
        if (clips != null && timingsFresh) {
            previewAudio.play(
                fromSeconds = from,
                durationSeconds = duration,
                clips = clips,
                timings = timings.map { it.toCueTiming() },
                musicEnabled = project.musicEnabled,
                sfxEnabled = project.sfxEnabled,
                musicVolume = project.musicVolume,
            )
            return
        }
        val p = plan
        if (p == null || !timingsFresh) {
            previewAudioMessage = "برای پخش صدای پیش‌نمایش، اول سناریو را بررسی کنید و زمان‌بندی صدا را بسازید."
            return
        }
        scope.launch {
            previewAudioMessage = "آماده‌سازی صدای پیش‌نمایش…"
            val res = NarrationMeasurer(context).measure(
                plan = p,
                durationSeconds = duration,
                voiceName = project.voiceName,
                speechRate = speechRate,
                workDir = File(context.cacheDir, "preview_audio_${project.id}"),
            )
            when (res) {
                is MeasureResult.Ok -> {
                    previewClips = res.clips
                    previewAudioMessage = null
                    if (latestPlaying) {
                        previewAudio.play(
                            fromSeconds = latestT,
                            durationSeconds = duration,
                            clips = res.clips,
                            timings = timings.map { it.toCueTiming() },
                            musicEnabled = project.musicEnabled,
                            sfxEnabled = project.sfxEnabled,
                            musicVolume = project.musicVolume,
                        )
                    }
                }
                is MeasureResult.Failure -> previewAudioMessage = "صدای پیش‌نمایش آماده نشد: ${res.message}"
            }
        }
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

    fun startAnimationFlow() {
        val p = plan ?: run {
            measureError = "اول سناریو را بسازید."
            return
        }
        if (project.topic.isBlank()) {
            measureError = "موضوع این پروژه خالی است."
            return
        }
        if (measuring || genState.running) return
        measureError = null
        actionNotice = null
        playing = false
        previewAudio.stop()
        if (timingsFresh) {
            generationManager.startAnimation(project, aspect, duration, p, timings)
            return
        }
        scope.launch {
            measuring = true
            measureStage = "اندازه‌گیری صدای روایت…"
            val res = NarrationMeasurer(context).measure(
                plan = p,
                durationSeconds = duration,
                voiceName = project.voiceName,
                speechRate = speechRate,
                workDir = File(context.cacheDir, "measure_${project.id}"),
                onProgress = { done, total -> measureStage = "اندازه‌گیری صدای روایت… ${faInt(done)} از ${faInt(total)}" },
            )
            measuring = false
            measureStage = null
            when (res) {
                is MeasureResult.Failure -> measureError = res.message
                is MeasureResult.Ok -> {
                    val updated = project.copy(
                        timingsJson = json.encodeToString(res.timings),
                        updatedAt = now(),
                    )
                    saveProject(updated)
                    generationManager.startAnimation(updated, aspect, duration, p, res.timings)
                }
            }
        }
    }

    fun startExport() {
        if (project.html.isBlank()) return
        val check = ContractValidator.validate(project.html, duration.toDouble())
        if (!check.valid) {
            actionNotice = "کد فعلی معتبر نیست؛ آن را در بخش «کد» اصلاح کنید."
            tab = 2
            return
        }
        playing = false
        previewAudio.stop()
        actionNotice = null
        measureError = null
        saveProject(project.copy(updatedAt = now()))
        val meta = MetadataBuilder.build(project.title, plan, project.topic)
        exportManager.start(
            request = ExportRequest(
                html = project.html,
                spec = VideoSpec(aspect, duration, 30),
                options = ExportOptions(
                    mode = narrationMode,
                    voiceName = project.voiceName,
                    speechRate = speechRate,
                    subtitleStyle = subtitleStyle,
                    musicEnabled = project.musicEnabled,
                    sfxEnabled = project.sfxEnabled,
                    musicVolume = project.musicVolume,
                ),
                metadata = meta,
                scriptPlan = plan,
            ),
            projectId = project.id,
        )
    }

    fun restoreVersion(index: Int) {
        val restored = ProjectOps.restoreVersion(project, index, now())
        saveProject(restored)
        codeText = restored.html
        codeError = null
        t = 0.0
        playing = false
        previewAudio.stop()
        exportManager.reset()
        showHistorySheet = false
    }

    val validCurrentHtml = remember(html, duration) {
        html.isNotBlank() && ContractValidator.validate(html, duration.toDouble()).valid
    }
    val primaryMode: PrimaryMode = when {
        plan == null -> PrimaryMode.SCRIPT
        !timingsFresh || !validCurrentHtml -> PrimaryMode.ANIMATION
        else -> PrimaryMode.EXPORT
    }
    val canPrimary = !genState.running && !measuring &&
        (primaryMode != PrimaryMode.ANIMATION || plan != null) &&
        (primaryMode != PrimaryMode.EXPORT || validCurrentHtml)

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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            EditorBottomBar(
                project = project,
                tab = tab,
                genState = genState,
                measuring = measuring,
                measureStage = measureStage,
                measureError = measureError,
                exportState = exportState,
                actionNotice = actionNotice,
                canPrimary = canPrimary,
                primaryLabel = primaryLabel(primaryMode, project),
                onOpenSettings = onOpenSettings,
                onPrimary = {
                    when (primaryMode) {
                        PrimaryMode.SCRIPT -> {
                            if (project.topic.isBlank()) {
                                measureError = "موضوع این پروژه خالی است. به خانه برگردید و موضوع را بنویسید."
                            } else {
                                generationManager.startScript(project, aspect, duration)
                            }
                        }
                        PrimaryMode.ANIMATION -> startAnimationFlow()
                        PrimaryMode.EXPORT -> startExport()
                    }
                },
                onCancelExport = { exportManager.cancel() },
                onCancelGeneration = { generationManager.cancel(project.id) },
                onShare = {
                    val st = exportState as? ExportState.Done
                    if (st != null) {
                        actionNotice = if (FileActions.shareVideo(context, st.uri)) null else "برنامه‌ای برای اشتراک‌گذاری پیدا نشد."
                    }
                },
                onOpenVideo = {
                    val st = exportState as? ExportState.Done
                    if (st != null) {
                        actionNotice = if (FileActions.openVideo(context, st.uri)) null else "پخش‌کننده‌ای برای ویدیو پیدا نشد."
                    }
                },
                onOpenFolder = {
                    actionNotice = if (FileActions.openFolder(context, OutputNaming.RELATIVE_PATH)) null else "برنامه فایل‌مدیر برای باز کردن پوشه پیدا نشد."
                },
                onRegenerateScript = {
                    if (project.topic.isBlank()) {
                        measureError = "موضوع این پروژه خالی است."
                    } else {
                        playing = false
                        previewAudio.stop()
                        generationManager.startScript(project, aspect, duration)
                    }
                },
                onRegenerateAnimation = { startAnimationFlow() },
                onRename = {
                    renameText = project.title
                    showRename = true
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            PixelSegmented(
                options = listOf("پیش‌نمایش", "سناریو", "کد"),
                selectedIndex = tab,
                onSelect = { index ->
                    playing = false
                    previewAudio.stop()
                    tab = index
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            when (tab) {
                0 -> Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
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
                            when {
                                html.isNotBlank() -> PreviewWebView(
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
                                genState.running -> Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                                    Text(
                                        genState.stage.ifBlank { "در حال کار…" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White,
                                    )
                                }
                                else -> Text(
                                    "هنوز انیمیشنی ساخته نشده",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }

                    previewError?.let { msg ->
                        ErrorCard(
                            message = msg,
                            actionLabel = "باز کردن کد",
                            onAction = { tab = 2; previewError = null },
                        )
                    }

                    if (html.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                onClick = { togglePlay() },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (playing) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_pause),
                                            contentDescription = "توقف",
                                            modifier = Modifier.size(22.dp),
                                        )
                                    } else {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "پخش", modifier = Modifier.size(24.dp))
                                    }
                                }
                            }
                            Slider(
                                value = t.toFloat().coerceIn(0f, duration.toFloat()),
                                onValueChange = {
                                    playing = false
                                    previewAudio.stop()
                                    t = it.toDouble()
                                },
                                valueRange = 0f..duration.toFloat(),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 6.dp),
                            )
                            Text(
                                text = "${faInt(t.toInt().coerceIn(0, duration))} از ${faInt(duration)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PixelChip(
                                text = if (narrationMode.narrationOn) "روایت روشن" else "روایت خاموش",
                                selected = narrationMode.narrationOn,
                                onClick = {
                                    playing = false
                                    previewAudio.stop()
                                    stopSample()
                                    saveProject(ProjectOps.setNarrationOn(project, !narrationMode.narrationOn, now()))
                                },
                                enabled = !genState.running,
                                compact = true,
                            )
                            PixelChip(
                                text = if (narrationMode.subtitlesOn) "زیرنویس روشن" else "زیرنویس خاموش",
                                selected = narrationMode.subtitlesOn,
                                onClick = {
                                    saveProject(ProjectOps.setSubtitlesOn(project, !narrationMode.subtitlesOn, now()))
                                },
                                enabled = !genState.running && narrationMode.narrationOn,
                                compact = true,
                            )
                            if (narrationMode.narrationOn) {
                                PixelChip(
                                    text = "صدا و زیرنویس · ${faDigits(String.format(Locale.US, "%.2f", speechRate))}×",
                                    selected = false,
                                    onClick = { showAudioSheet = true },
                                    enabled = !genState.running,
                                    compact = true,
                                )
                            }
                        }

                        previewAudioMessage?.let { msg -> MutedText(msg) }
                        if (narrationMode.narrationOn && previewCues.isEmpty()) {
                            val msg = when (val parsed = NarrationParser.parse(html)) {
                                is NarrationParse.Invalid -> "متن روایت این کد نامعتبر است: ${parsed.reason}؛ ویدیو بی‌صدا ساخته می‌شود."
                                else -> "این کد متن روایت ندارد؛ ویدیو بی‌صدا ساخته می‌شود."
                            }
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (plan != null && timings.isNotEmpty() && !timingsFresh) {
                            MutedText("متن سناریو بعد از اندازه‌گیری عوض شده؛ دکمه اصلی زمان‌بندی صدا را دوباره می‌سازد.")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                1 -> ScriptTab(
                    modifier = Modifier.weight(1f),
                    plan = plan,
                    project = project,
                    genState = genState,
                    measuring = measuring,
                    duration = duration,
                    onNarrationChange = { index, newText ->
                        val p = plan ?: return@ScriptTab
                        val scenes = p.scenes.toMutableList()
                        if (index in scenes.indices) {
                            scenes[index] = scenes[index].copy(narration = newText.trim())
                            saveProject(
                                project.copy(
                                    scriptJson = ScriptValidator.encode(p.copy(scenes = scenes)),
                                    timingsJson = "",
                                    updatedAt = now(),
                                ),
                            )
                        }
                    },
                    onRegenerateScene = { index, instruction ->
                        val p = plan ?: return@ScriptTab
                        generationManager.regenerateScene(project, p, index, duration, instruction, aspect)
                    },
                    onEditVisual = { index, newVisual ->
                        val p = plan ?: return@ScriptTab
                        val scenes = p.scenes.toMutableList()
                        if (index in scenes.indices) {
                            scenes[index] = scenes[index].copy(visual = newVisual.trim())
                            saveProject(project.copy(scriptJson = ScriptValidator.encode(p.copy(scenes = scenes)), updatedAt = now()))
                        }
                    },
                    onOpenScriptTab = { tab = 1 },
                )

                else -> Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val status = when {
                            genState.running -> "در حال ساخت کد…"
                            codeError != null -> "کد نامعتبر است؛ نسخه قبلی فعال می‌ماند"
                            codeText.trim() != project.html -> "در حال بررسی و ذخیره خودکار…"
                            project.html.isNotBlank() -> "کد معتبر · ذخیره خودکار"
                            else -> "کدی وجود ندارد"
                        }
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (codeError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (project.htmlHistory.isNotEmpty()) {
                            PixelChip(
                                text = "نسخه‌ها (${faInt(project.htmlHistory.size)})",
                                selected = false,
                                onClick = { showHistorySheet = true },
                                compact = true,
                            )
                        }
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = codeText,
                            onValueChange = {
                                codeText = it
                                codeError = null
                            },
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                            ),
                            shape = MaterialTheme.shapes.medium,
                            enabled = !genState.running,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(340.dp),
                        )
                    }
                    codeError?.let { msg ->
                        ErrorCard(
                            message = msg,
                            actionLabel = "بازگردانی به کد ذخیره‌شده",
                            onAction = {
                                codeText = project.html
                                codeError = null
                            },
                        )
                    }
                    if (project.htmlHistory.isNotEmpty() && html.isNotBlank()) {
                        val fresh = remember(plan, timingsFresh) { plan == null || timingsFresh }
                        if (!fresh) {
                            MutedText("این کد برای سناریوی قبلی است. برای هماهنگی با متن جدید، دوباره انیمیشن بسازید.")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }

    if (showAudioSheet) {
        AudioSheet(
            project = project,
            ttsReady = ttsReady,
            neuralReady = neuralReady,
            ttsVoices = ttsVoices,
            ttsFaAvailable = ttsFaAvailable,
            ttsMessage = ttsMessage,
            sampleBusy = sampleBusy,
            onPickVoice = { name ->
                saveProject(project.copy(voiceName = name, timingsJson = "", updatedAt = now()))
                previewClips = null
                stopSample()
                ttsMessage = null
                if (!NarrationVoices.isNeuralSelection(name) && ttsReady == true) {
                    val ok = previewTts.applyVoice(NarrationVoices.androidVoiceName(name))
                    previewTts.setSpeechRate(project.speechRate)
                    if (!ok) ttsMessage = "صدای انتخاب‌شده روی گوشی پیدا نشد."
                }
            },
            onRateChange = { rate ->
                saveProject(project.copy(speechRate = rate, timingsJson = "", updatedAt = now()))
                previewClips = null
            },
            onPlaySample = {
                stopSample()
                val gen = sampleGeneration
                sampleBusy = true
                sampleJob = scope.launch {
                    try {
                        val sample = plan?.scenes?.firstOrNull { it.narration.isNotBlank() }?.narration?.trim()
                            ?: "سلام. این نمونه صدای روایت پیکسل استودیو است."
                        val voice = project.voiceName.trim()
                        val useNeural = NarrationVoices.isNeuralSelection(voice) && neuralReady == true
                        if (useNeural) {
                            ttsMessage = "در حال ساخت نمونه صدا…"
                            val engine = NeuralTtsEngine(context)
                            try {
                                if (!engine.connect()) throw TtsException(NEURAL_ENGINE_UNAVAILABLE_HELP)
                                engine.setSpeechRate(project.speechRate)
                                val clip = engine.synthesize(sample, File(context.cacheDir, "tts_sample.wav"))
                                ttsMessage = null
                                previewAudio.playWav(clip.wav)
                            } finally {
                                engine.shutdown()
                            }
                        } else if (ttsReady != true) {
                            ttsMessage = TTS_ENGINE_MISSING_HELP
                        } else if (voice == NarrationVoices.NEURAL) {
                            ttsMessage = NEURAL_ENGINE_UNAVAILABLE_HELP
                        } else {
                            val androidVoice = NarrationVoices.androidVoiceName(voice)
                            when {
                                androidVoice.isEmpty() && !ttsFaAvailable -> ttsMessage = TTS_FA_VOICE_MISSING_HELP
                                !previewTts.applyVoice(androidVoice) -> ttsMessage = if (androidVoice.isEmpty()) {
                                    TTS_FA_VOICE_MISSING_HELP
                                } else {
                                    "صدای انتخاب‌شده روی گوشی پیدا نشد. صدای دیگری انتخاب کنید."
                                }
                                else -> {
                                    previewTts.setSpeechRate(project.speechRate)
                                    ttsMessage = null
                                    previewTts.speak(sample)
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        ttsMessage = e.message ?: "ساخت نمونه صدا ناموفق بود."
                    } finally {
                        if (sampleGeneration == gen) sampleBusy = false
                    }
                }
            },
            onSubtitleStyle = { style ->
                saveProject(project.copy(subtitleStyle = style.id, updatedAt = now()))
            },
            onMusicToggle = { on -> saveProject(project.copy(musicEnabled = on, updatedAt = now())) },
            onSfxToggle = { on -> saveProject(project.copy(sfxEnabled = on, updatedAt = now())) },
            onMusicVolume = { v -> saveProject(project.copy(musicVolume = v, updatedAt = now())) },
            onDismiss = {
                showAudioSheet = false
                stopSample()
            },
        )
    }

    if (showHistorySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val dateFormat = remember { SimpleDateFormat("MM/dd HH:mm", Locale.US) }
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("نسخه‌های قبلی کد", style = MaterialTheme.typography.titleMedium)
                MutedText("با برگشت به هر نسخه، کد فعلی هم در همین فهرست نگه داشته می‌شود.")
                project.htmlHistory.forEachIndexed { index, version ->
                    Surface(
                        onClick = { restoreVersion(index) },
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_history),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = version.note.ifBlank { "نسخه قبلی" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${faDigits(dateFormat.format(Date(version.savedAt)))} · ${faInt(version.html.length)} کاراکتر",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("برگرداندن", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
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
                    singleLine = true,
                    label = { Text("نام پروژه") },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = renameText.trim()
                        if (clean.isNotEmpty()) saveProject(ProjectOps.rename(project, clean, now()))
                        showRename = false
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("ذخیره") }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("انصراف") }
            },
        )
    }
}

private enum class PrimaryMode { SCRIPT, ANIMATION, EXPORT }

private fun primaryLabel(mode: PrimaryMode, project: Project): String = when (mode) {
    PrimaryMode.SCRIPT -> "نوشتن سناریو"
    PrimaryMode.ANIMATION -> if (project.html.isBlank()) "اندازه‌گیری صدا و ساخت انیمیشن" else "ساخت دوباره انیمیشن"
    PrimaryMode.EXPORT -> "ساخت ویدیو"
}

/** Script review/editor: editable narration per scene, fact-check notes, uncertain claim flags, per-scene regenerate. */
@Composable
private fun ScriptTab(
    modifier: Modifier = Modifier,
    plan: ScriptPlan?,
    project: Project,
    genState: ir.pixelstudio.app.core.GenState,
    measuring: Boolean,
    duration: Int,
    onNarrationChange: (Int, String) -> Unit,
    onRegenerateScene: (Int, String) -> Unit,
    onEditVisual: (Int, String) -> Unit,
    onOpenScriptTab: () -> Unit,
) {
    var regenIndex by remember { mutableStateOf<Int?>(null) }
    var regenInstruction by remember { mutableStateOf("") }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (plan == null) {
            Text(
                text = if (genState.running) "در حال نوشتن سناریو…" else "هنوز سناریویی ساخته نشده است.",
                style = MaterialTheme.typography.bodyMedium,
            )
            MutedText("دکمه پایین صفحه سناریو را می‌نویسد. بعد از آن می‌توانید متن هر صحنه را ویرایش کنید.")
            return@Column
        }
        MutedText(
            "متن هر صحنه را می‌توانید عوض کنید. مواردی که مدل «نیاز به بررسی» علامت زده باید خودتان با منبع علمی بسنجید. " +
                "تغییر متن، زمان‌بندی صدا را پاک می‌کند و دکمه اصلی آن را دوباره می‌سازد.",
        )
        plan.scenes.forEachIndexed { index, scene ->
            key(index) {
                ScriptSceneCard(
                    index = index,
                    scene = scene,
                    enabled = !genState.running && !measuring,
                    onNarrationChange = { onNarrationChange(index, it) },
                    onVisualChange = { onEditVisual(index, it) },
                    onRegenerate = {
                        regenInstruction = ""
                        regenIndex = index
                    },
                )
            }
        }
        if (project.musicEnabled) {
            MutedText("موسیقی و افکت‌ها هنگام خروجی ساخته می‌شوند و صدای روایت را قطع نمی‌کنند.")
        }
        Spacer(Modifier.height(4.dp))
    }

    regenIndex?.let { index ->
        AlertDialog(
            onDismissRequest = { regenIndex = null },
            title = { Text("نوشتن دوباره صحنه ${faInt(index + 1)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MutedText("می‌توانید یک راهنما بنویسید (اختیاری):")
                    OutlinedTextField(
                        value = regenInstruction,
                        onValueChange = { regenInstruction = it },
                        placeholder = { Text("مثلاً: کوتاه‌تر و ساده‌تر") },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRegenerateScene(index, regenInstruction)
                    regenIndex = null
                }) { Text("بازنویسی") }
            },
            dismissButton = {
                TextButton(onClick = { regenIndex = null }) { Text("انصراف") }
            },
        )
    }
}

@Composable
private fun ScriptSceneCard(
    index: Int,
    scene: ir.pixelstudio.app.core.ScriptScene,
    enabled: Boolean,
    onNarrationChange: (String) -> Unit,
    onVisualChange: (String) -> Unit,
    onRegenerate: () -> Unit,
) {
    var narration by remember(scene.narration) { mutableStateOf(scene.narration) }
    var visual by remember(scene.visual) { mutableStateOf(scene.visual) }
    LaunchedEffect(narration) {
        delay(700)
        if (narration.trim() != scene.narration) onNarrationChange(narration)
    }
    LaunchedEffect(visual) {
        delay(900)
        if (visual.trim() != scene.visual) onVisualChange(visual)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "صحنه ${faInt(index + 1)}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (scene.hasUncertainClaim) {
                    Text(
                        text = "نیاز به بررسی",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            OutlinedTextField(
                value = narration,
                onValueChange = { narration = it },
                label = { Text("متن روایت (فارسی)") },
                enabled = enabled,
                minLines = 2,
                shape = MaterialTheme.shapes.medium,
                supportingText = { Text("${faInt(narration.trim().length)} کاراکتر") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = visual,
                onValueChange = { visual = it },
                label = { Text("تصویر صحنه (برای انیماتور)") },
                enabled = enabled,
                minLines = 1,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )
            if (scene.factCheck.isNotBlank()) {
                Text(
                    text = "بررسی علمی: ${scene.factCheck}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (scene.hasUncertainClaim) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            scene.claims.filter { it.text.isNotBlank() }.forEach { claim ->
                Text(
                    text = (if (claim.uncertain) "نامطمئن: " else "ادعا: ") + claim.text +
                        if (claim.note.isNotBlank()) " — ${claim.note}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (claim.uncertain) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = onRegenerate,
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("نوشتن دوباره این صحنه") }
        }
    }
}

/** Bottom action area: one primary button whose state changes, plus one small overflow menu. */
@Composable
private fun EditorBottomBar(
    project: Project,
    tab: Int,
    genState: ir.pixelstudio.app.core.GenState,
    measuring: Boolean,
    measureStage: String?,
    measureError: String?,
    exportState: ExportState,
    actionNotice: String?,
    canPrimary: Boolean,
    primaryLabel: String,
    onOpenSettings: () -> Unit,
    onPrimary: () -> Unit,
    onCancelExport: () -> Unit,
    onCancelGeneration: () -> Unit,
    onShare: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenFolder: () -> Unit,
    onRegenerateScript: () -> Unit,
    onRegenerateAnimation: () -> Unit,
    onRename: () -> Unit,
) {
    val context = LocalContext.current
    val busyExport = exportState is ExportState.Running || exportState is ExportState.Preparing
    val doneState = exportState as? ExportState.Done
    var menuOpen by remember { mutableStateOf(false) }
    val running = genState.running || measuring

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (genState.error == null && measureError == null) {
                genState.error?.let { }
            }
            genState.error?.let { msg ->
                ErrorCard(message = msg, actionLabel = "تنظیمات هوش مصنوعی", onAction = onOpenSettings)
            }
            measureError?.let { msg -> ErrorCard(message = msg) }
            genState.notice?.takeIf { !genState.running && genState.error == null }?.let { MutedText(it) }
            when (val st = exportState) {
                is ExportState.Failed -> ErrorCard(st.message)
                is ExportState.Cancelled -> MutedText("خروجی لغو شد. فایلی ساخته نشد.")
                else -> Unit
            }
            if (doneState != null) {
                DoneCard(
                    done = doneState,
                    onShare = onShare,
                    onOpenVideo = onOpenVideo,
                    onOpenFolder = onOpenFolder,
                    onCopyMetadata = {
                        val text = buildString {
                            appendLine(doneState.title)
                            appendLine(doneState.description)
                            appendLine(doneState.hashtags.joinToString(" "))
                            append(doneState.displayPath)
                        }
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Pixel Studio", text))
                    },
                )
            }
            actionNotice?.let { MutedText(it) }

            when {
                running -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = {},
                        enabled = false,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (measuring) (measureStage ?: "اندازه‌گیری صدای روایت…") else genState.stage.ifBlank { "در حال کار…" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = onCancelGeneration,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) { Text("لغو") }
                }
                busyExport -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val label = when (exportState) {
                        is ExportState.Running -> "در حال ساخت ویدیو… ${faInt(exportState.percent)}٪"
                        is ExportState.Preparing -> exportState.message
                        else -> ""
                    }
                    Button(
                        onClick = {},
                        enabled = false,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                    ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(
                        onClick = onCancelExport,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) { Text("لغو") }
                }
                else -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (doneState == null) {
                        Button(
                            onClick = onPrimary,
                            enabled = canPrimary,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp),
                        ) { Text(primaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    } else {
                        Button(
                            onClick = onShare,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp),
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("اشتراک‌گذاری ویدیو")
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "گزینه‌های بیشتر")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("ساخت دوباره سناریو") },
                                onClick = {
                                    menuOpen = false
                                    onRegenerateScript()
                                },
                            )
                            if (project.hasScript) {
                                DropdownMenuItem(
                                    text = { Text("ساخت دوباره انیمیشن") },
                                    onClick = {
                                        menuOpen = false
                                        onRegenerateAnimation()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("تغییر نام پروژه") },
                                onClick = {
                                    menuOpen = false
                                    onRename()
                                },
                            )
                        }
                    }
                }
            }
            if (doneState == null && tab != 1 && project.hasScript && !busyExport && !running) {
                // Secondary path only appears while the script is not open; the script tab itself has the editor.
            }
        }
    }
}

@Composable
private fun DoneCard(
    done: ExportState.Done,
    onShare: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenFolder: () -> Unit,
    onCopyMetadata: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("ویدیو ذخیره شد", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(done.displayPath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val details = buildString {
            append(if (done.hasAudio) "دارای صدا" else "بی‌صدا")
            if (!done.srtPath.isNullOrBlank()) append(" · زیرنویس: ${done.srtPath.substringAfterLast('/')}")
            if (!done.coverPath.isNullOrBlank()) append(" · کاور: ${done.coverPath.substringAfterLast('/')}")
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onOpenVideo, modifier = Modifier.heightIn(min = 48.dp)) { Text("باز کردن ویدیو") }
            TextButton(onClick = onOpenFolder, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_folder), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("پوشه")
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCopyMetadata, modifier = Modifier.heightIn(min = 48.dp)) { Text("کپی متن انتشار") }
        }
    }
}

/** Audio, voice and subtitle sheet. All changes auto-save into the project. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioSheet(
    project: Project,
    ttsReady: Boolean?,
    neuralReady: Boolean?,
    ttsVoices: List<Voice>,
    ttsFaAvailable: Boolean,
    ttsMessage: String?,
    sampleBusy: Boolean,
    onPickVoice: (String) -> Unit,
    onRateChange: (Float) -> Unit,
    onPlaySample: () -> Unit,
    onSubtitleStyle: (SubtitleStyle) -> Unit,
    onMusicToggle: (Boolean) -> Unit,
    onSfxToggle: (Boolean) -> Unit,
    onMusicVolume: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sheetRate by remember(project.speechRate) { mutableFloatStateOf(project.speechRate) }
    var sheetVolume by remember(project.musicVolume) { mutableFloatStateOf(project.musicVolume) }
    val style = SubtitleStyle.fromId(project.subtitleStyle)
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("صدا، موسیقی و زیرنویس", style = MaterialTheme.typography.titleMedium)
            MutedText("روایت بدون اینترنت ساخته می‌شود: با صدای فارسی همراه برنامه، و در صورت نبود آن با موتور صدای گوشی.")
            val checking = ttsReady == null || neuralReady == null
            val neuralOk = neuralReady == true
            val androidOk = ttsReady == true
            if (checking) {
                MutedText("در حال آماده‌سازی موتور صدا…")
            } else if (!neuralOk && !androidOk) {
                ErrorCard(TTS_ENGINE_MISSING_HELP)
            } else {
                if (!neuralOk) {
                    MutedText("مدل صدای فارسی آفلاین در این نسخه در دسترس نیست؛ روایت با موتور صدای گوشی ساخته می‌شود.")
                } else if (!androidOk) {
                    MutedText("موتور صدای گوشی در دسترس نیست؛ فقط صدای فارسی آفلاین همراه برنامه فهرست شده است.")
                }
                if (neuralOk) {
                    MutedText("صدای فارسی آفلاین همراه برنامه")
                    SelectRow(
                        text = NarrationVoices.NEURAL_LABEL,
                        selected = NarrationVoices.isNeuralSelection(project.voiceName),
                        secondary = "بدون اینترنت",
                        onClick = { onPickVoice("") },
                    )
                }
                if (androidOk) {
                    if (!ttsFaAvailable) ErrorCard(TTS_FA_VOICE_MISSING_HELP)
                    val faVoices = ttsVoices.filter { it.locale.language.equals("fa", true) }
                        .sortedBy { if (it.isNetworkConnectionRequired) 1 else 0 }
                    val otherVoices = ttsVoices.filter { !it.locale.language.equals("fa", true) }
                        .sortedWith(compareBy({ if (it.isNetworkConnectionRequired) 1 else 0 }, { it.locale.toLanguageTag() }, { it.name }))
                    MutedText("صدای گوشی")
                    SelectRow(
                        text = NarrationVoices.SYSTEM_DEFAULT_LABEL,
                        selected = project.voiceName == NarrationVoices.SYSTEM_DEFAULT,
                        secondary = if (ttsFaAvailable) null else "روی گوشی فعال نیست",
                        onClick = { onPickVoice(NarrationVoices.SYSTEM_DEFAULT) },
                    )
                    faVoices.forEach { v ->
                        SelectRow(
                            text = v.name,
                            selected = project.voiceName == v.name,
                            secondary = if (v.isNetworkConnectionRequired) "نیازمند اینترنت (تأییدنشده)" else "فارسی",
                            onClick = { onPickVoice(v.name) },
                        )
                    }
                    if (otherVoices.isNotEmpty()) {
                        MutedText("صدای زبان دیگر (تأییدنشده برای فارسی)")
                        otherVoices.take(20).forEach { v ->
                            SelectRow(
                                text = "${v.locale.toLanguageTag()} — ${v.name}",
                                selected = project.voiceName == v.name,
                                secondary = if (v.isNetworkConnectionRequired) "نیازمند اینترنت" else null,
                                onClick = { onPickVoice(v.name) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("سرعت صدا: ${faDigits(String.format(Locale.US, "%.2f", sheetRate))}×", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = sheetRate,
                    onValueChange = { sheetRate = ((it * 20f).roundToInt() / 20f).coerceIn(0.8f, 1.4f) },
                    onValueChangeFinished = { onRateChange(sheetRate) },
                    valueRange = 0.8f..1.4f,
                    steps = 11,
                )
                OutlinedButton(
                    onClick = onPlaySample,
                    enabled = !sampleBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) { Text(if (sampleBusy) "در حال ساخت نمونه صدا…" else "پخش نمونه صدا") }
                ttsMessage?.let { MutedText(it) }
            }

            Text("زیرنویس", style = MaterialTheme.typography.bodyMedium)
            MutedText("زیرنویس کلمه‌به‌کلمه روشن می‌شود و فاصله حروف فارسی را به هم نمی‌زند.")
            SubtitleStyle.entries.forEach { s ->
                SelectRow(
                    text = s.label,
                    selected = s == style,
                    onClick = { onSubtitleStyle(s) },
                )
            }

            Text("موسیقی و افکت", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelChip(
                    text = if (project.musicEnabled) "موسیقی روشن" else "موسیقی خاموش",
                    selected = project.musicEnabled,
                    onClick = { onMusicToggle(!project.musicEnabled) },
                    compact = true,
                )
                PixelChip(
                    text = if (project.sfxEnabled) "افکت روشن" else "افکت خاموش",
                    selected = project.sfxEnabled,
                    onClick = { onSfxToggle(!project.sfxEnabled) },
                    compact = true,
                )
            }
            if (project.musicEnabled) {
                Text(
                    "بلندی موسیقی: ${faDigits(String.format(Locale.US, "%.2f", sheetVolume))}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Slider(
                    value = sheetVolume,
                    onValueChange = { sheetVolume = (it * 20f).roundToInt() / 20f },
                    onValueChangeFinished = { onMusicVolume(sheetVolume.coerceIn(0f, 0.5f)) },
                    valueRange = 0f..0.5f,
                    steps = 9,
                )
                MutedText("موسیقی وقتی روایت پخش می‌شود آرام‌تر می‌شود (ducking). بلندی نهایی حدود ‎-14 LUFS تنظیم می‌شود.")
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
