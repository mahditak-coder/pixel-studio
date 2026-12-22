package ir.pixelstudio.app.ui

import android.annotation.SuppressLint
import android.speech.tts.Voice
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.SolidColor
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
import ir.pixelstudio.app.audio.TTS_ENGINE_MISSING_HELP
import ir.pixelstudio.app.audio.TTS_FA_VOICE_MISSING_HELP
import ir.pixelstudio.app.core.AspectRatio
import ir.pixelstudio.app.core.ContractValidator
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.LlmConfig
import ir.pixelstudio.app.core.LlmResult
import ir.pixelstudio.app.core.NarrationParse
import ir.pixelstudio.app.core.NarrationParser
import ir.pixelstudio.app.core.NarrationTiming
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.Project
import ir.pixelstudio.app.core.ProjectOps
import ir.pixelstudio.app.core.Provider
import ir.pixelstudio.app.core.SubtitleOverlay
import ir.pixelstudio.app.core.VideoSpec
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.render.ExportOptions
import ir.pixelstudio.app.render.ExportState
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Project screen. One primary stateful action at the bottom, minimal preview controls,
 * status chips as the only narration/subtitle toggles, and a Preview/Code segment.
 * Everything is auto-saved through [onSave]; there is no separate save button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    initialProject: Project,
    autoGenerate: Boolean,
    secretStore: SecretStore,
    settingsStore: SettingsStore,
    llmClient: LlmClient,
    exportManager: ExportManager,
    onSave: (Project) -> Project,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var project by remember { mutableStateOf(initialProject) }
    val aspect = remember { project.aspect }
    val duration = remember { project.durationSeconds.coerceIn(10, 60) }
    val html = project.html
    val narrationMode = project.narration
    val speechRate = project.speechRate.coerceIn(0.8f, 1.4f)

    fun now(): Long = System.currentTimeMillis()
    fun saveProject(updated: Project) {
        project = onSave(updated)
    }

    var generating by remember { mutableStateOf(false) }
    var genError by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var codeText by remember { mutableStateOf(initialProject.html) }
    var codeError by remember { mutableStateOf<String?>(null) }
    var t by remember { mutableDoubleStateOf(0.0) }
    var playing by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(initialProject.title) }
    var actionNotice by remember { mutableStateOf<String?>(null) }
    val exportState by exportManager.state.collectAsState()

    // --- Local TTS engine for "play sample" (export uses its own engine) ---
    val previewTts = remember { AndroidTtsEngine(context) }
    var ttsReady by remember { mutableStateOf<Boolean?>(null) }
    var ttsVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var ttsFaAvailable by remember { mutableStateOf(false) }
    var ttsMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val ok = previewTts.connect()
        ttsReady = ok
        if (ok) {
            ttsVoices = previewTts.voices()
            ttsFaAvailable = previewTts.isFaAvailable()
        }
    }
    DisposableEffect(Unit) {
        onDispose { previewTts.shutdown() }
    }

    fun commitHtml(newHtml: String, note: String) {
        if (newHtml == project.html) return
        saveProject(ProjectOps.setHtml(project, newHtml, note, now()))
    }

    fun startGenerate() {
        if (generating) return
        if (project.topic.isBlank()) {
            genError = "موضوع این پروژه خالی است. به خانه برگردید و موضوع را بنویسید."
            return
        }
        playing = false
        generating = true
        genError = null
        actionNotice = null
        exportManager.reset()
        val provider = Provider.fromId(settingsStore.providerId)
        val model = settingsStore.model(provider)
        saveProject(project.copy(providerId = provider.id, model = model.trim(), updatedAt = now()))
        scope.launch {
            val key = withContext(Dispatchers.IO) { secretStore.getKey(provider) }
            val cfg = LlmConfig(provider, key, model, settingsStore.baseUrl(provider))
            val result = llmClient.generateHtml(cfg, project.topic, aspect, duration)
            when (result) {
                is LlmResult.Failure -> genError = result.message
                is LlmResult.Success -> {
                    val code = result.value
                    val check = ContractValidator.validate(code)
                    if (!check.valid) {
                        genError = "کد تولیدشده با قرارداد اپ سازگار نیست:\n${check.message}"
                    } else {
                        val withCode = ProjectOps.setHtml(project, code, "قبل از ساخت دوباره", now())
                            .copy(providerId = provider.id, model = model.trim(), updatedAt = now())
                        saveProject(withCode)
                        codeText = code
                        codeError = null
                        t = 0.0
                        playing = false
                    }
                }
            }
            generating = false
        }
    }

    fun startExport() {
        if (project.html.isBlank()) return
        val check = ContractValidator.validate(project.html)
        if (!check.valid) {
            genError = "کد فعلی معتبر نیست:\n${check.message}"
            return
        }
        playing = false
        genError = null
        actionNotice = null
        saveProject(project.copy(updatedAt = now()))
        exportManager.start(
            project.html,
            VideoSpec(aspect, duration, 30),
            ExportOptions(mode = narrationMode, voiceName = project.voiceName, speechRate = speechRate),
        )
    }

    fun restoreVersion(index: Int) {
        val restored = ProjectOps.restoreVersion(project, index, now())
        saveProject(restored)
        codeText = restored.html
        codeError = null
        t = 0.0
        playing = false
        exportManager.reset()
        showHistorySheet = false
    }

    // Entry from the home composer: generate the code for a brand new project once.
    LaunchedEffect(Unit) {
        if (!exportManager.isActive()) exportManager.reset()
        if (autoGenerate && project.html.isBlank() && !generating && genError == null) {
            startGenerate()
        }
    }

    // Any change to code or narration settings makes an old export result stale.
    LaunchedEffect(html, project.narrationMode, project.voiceName, project.speechRate) {
        val st = exportManager.state.value
        if (st is ExportState.Done || st is ExportState.Failed || st is ExportState.Cancelled) {
            exportManager.reset()
        }
    }

    // Remember the last exported file on the project (shown on home cards).
    LaunchedEffect(exportState) {
        val st = exportState
        if (st is ExportState.Done && project.lastExportName != st.fileName) {
            saveProject(ProjectOps.recordExport(project, st.fileName, now()))
        }
    }

    // Auto-validate and auto-save code edits (debounced).
    LaunchedEffect(codeText, tab) {
        if (tab != 1 || generating) return@LaunchedEffect
        val trimmed = codeText.trim()
        if (trimmed == project.html) {
            codeError = null
            return@LaunchedEffect
        }
        delay(400)
        if (trimmed.isBlank()) {
            codeError = "کد خالی است."
            return@LaunchedEffect
        }
        val check = ContractValidator.validate(trimmed)
        if (check.valid) {
            codeError = null
            if (trimmed != project.html) {
                playing = false
                commitHtml(trimmed, "قبل از ویرایش کد")
            }
        } else {
            codeError = "کد معتبر نیست:\n${check.message}"
        }
    }

    val parsedNarration = remember(html) { NarrationParser.parse(html) }
    val previewCues = (parsedNarration as? NarrationParse.Ok)?.cues.orEmpty()
    val previewOverlayJs = remember(html, project.narrationMode, speechRate, duration) {
        if (narrationMode.subtitlesOn && previewCues.isNotEmpty()) {
            val durations = previewCues.map { NarrationTiming.estimateDurationMs(it.text.trim(), speechRate) }
            SubtitleOverlay.buildJs(NarrationTiming.build(previewCues, durations, duration))
        } else {
            ""
        }
    }

    var sheetRate by remember(speechRate) { mutableFloatStateOf(speechRate) }

    fun pickVoice(name: String) {
        saveProject(project.copy(voiceName = name, updatedAt = now()))
        previewTts.stop()
        if (ttsReady == true) {
            val ok = previewTts.applyVoice(name)
            previewTts.setSpeechRate(sheetRate)
            ttsMessage = when {
                ok -> null
                name.isBlank() -> TTS_FA_VOICE_MISSING_HELP
                else -> "صدای انتخاب‌شده روی گوشی پیدا نشد."
            }
        }
    }

    fun playSample() {
        if (ttsReady != true) {
            ttsMessage = TTS_ENGINE_MISSING_HELP
            return
        }
        val sample = previewCues.firstOrNull { it.text.isNotBlank() }?.text?.trim()
            ?: "سلام. این نمونه صدای روایت پیکسل استودیو است."
        when {
            project.voiceName.isBlank() && !ttsFaAvailable -> ttsMessage = TTS_FA_VOICE_MISSING_HELP
            !previewTts.applyVoice(project.voiceName) -> ttsMessage = if (project.voiceName.isBlank()) {
                TTS_FA_VOICE_MISSING_HELP
            } else {
                "صدای انتخاب‌شده روی گوشی پیدا نشد. صدای دیگری انتخاب کنید."
            }
            else -> {
                previewTts.setSpeechRate(sheetRate)
                ttsMessage = null
                previewTts.speak(sample)
            }
        }
    }

    fun selectTab(index: Int) {
        if (index == 1 && codeText.isBlank() && project.html.isNotBlank()) {
            codeText = project.html
            codeError = null
        }
        tab = index
    }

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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            EditorBottomBar(
                generating = generating,
                exportState = exportState,
                htmlBlank = project.html.isBlank(),
                genError = genError,
                actionNotice = actionNotice,
                onOpenSettings = onOpenSettings,
                onPrimary = { if (project.html.isBlank()) startGenerate() else startExport() },
                onCancel = { exportManager.cancel() },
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
                    actionNotice = if (FileActions.openFolder(context, OutputNaming.RELATIVE_PATH)) null else "برنامه فایل‌منیجر برای باز کردن پوشه پیدا نشد."
                },
                onRegenerate = { startGenerate() },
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
                options = listOf("پیش‌نمایش", "کد"),
                selectedIndex = tab,
                onSelect = { selectTab(it) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (tab == 0) {
                Column(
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
                                    aspect = aspect,
                                    t = t,
                                    playing = playing,
                                    durationSeconds = duration,
                                    overlayJs = previewOverlayJs,
                                    onTime = { t = it },
                                    modifier = Modifier.fillMaxSize(),
                                )
                                generating -> Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                                    Text(
                                        "در حال نوشتن کد انیمیشن…",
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

                    if (html.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                onClick = { playing = !playing },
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
                                        Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = "پخش",
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }
                            Slider(
                                value = t.toFloat().coerceIn(0f, duration.toFloat()),
                                onValueChange = {
                                    playing = false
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
                                    previewTts.stop()
                                    saveProject(ProjectOps.setNarrationOn(project, !narrationMode.narrationOn, now()))
                                },
                                enabled = !generating,
                                compact = true,
                            )
                            PixelChip(
                                text = if (narrationMode.subtitlesOn) "زیرنویس روشن" else "زیرنویس خاموش",
                                selected = narrationMode.subtitlesOn,
                                onClick = {
                                    saveProject(ProjectOps.setSubtitlesOn(project, !narrationMode.subtitlesOn, now()))
                                },
                                enabled = !generating && narrationMode.narrationOn,
                                compact = true,
                            )
                            if (narrationMode.narrationOn) {
                                PixelChip(
                                    text = "صدا · ${faDigits(String.format(Locale.US, "%.2f", speechRate))}×",
                                    selected = false,
                                    onClick = { showVoiceSheet = true },
                                    enabled = !generating,
                                    compact = true,
                                )
                            }
                        }

                        if (narrationMode.narrationOn && previewCues.isEmpty()) {
                            val msg = when (parsedNarration) {
                                is NarrationParse.Invalid ->
                                    "متن روایت این کد نامعتبر است: ${parsedNarration.reason} ویدیو بی‌صدا ساخته می‌شود."
                                else ->
                                    "این کد متن روایت (window.__narration) ندارد؛ ویدیو بی‌صدا ساخته می‌شود."
                            }
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            } else {
                Column(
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
                            generating -> "در حال ساخت کد…"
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
                            enabled = !generating,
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
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }

    if (showVoiceSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                showVoiceSheet = false
                previewTts.stop()
            },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("صدا و سرعت روایت", style = MaterialTheme.typography.titleMedium)
                MutedText("روایت روی خود گوشی و بدون اینترنت ساخته می‌شود.")
                when (ttsReady) {
                    null -> MutedText("در حال بررسی موتور صدای گوشی…")
                    false -> ErrorCard(TTS_ENGINE_MISSING_HELP)
                    true -> {
                        if (!ttsFaAvailable) ErrorCard(TTS_FA_VOICE_MISSING_HELP)
                        val faVoices = ttsVoices.filter { it.locale.language.equals("fa", true) }
                            .sortedBy { if (it.isNetworkConnectionRequired) 1 else 0 }
                        val otherVoices = ttsVoices.filter { !it.locale.language.equals("fa", true) }
                            .sortedWith(
                                compareBy(
                                    { if (it.isNetworkConnectionRequired) 1 else 0 },
                                    { it.locale.toLanguageTag() },
                                    { it.name },
                                ),
                            )
                        val selectedVoice = ttsVoices.firstOrNull { it.name == project.voiceName }
                        Spacer(Modifier.height(4.dp))
                        MutedText("صدا")
                        SelectRow(
                            text = "صدای پیش‌فرض فارسی (fa-IR)",
                            selected = project.voiceName.isBlank(),
                            secondary = if (ttsFaAvailable) null else "روی گوشی فعال نیست",
                            onClick = { pickVoice("") },
                        )
                        faVoices.forEach { v ->
                            SelectRow(
                                text = v.name,
                                selected = project.voiceName == v.name,
                                secondary = if (v.isNetworkConnectionRequired) "نیازمند اینترنت (تأییدنشده)" else "فارسی",
                                onClick = { pickVoice(v.name) },
                            )
                        }
                        if (otherVoices.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            MutedText("صدای زبان دیگر (تأییدنشده برای فارسی)")
                            otherVoices.take(20).forEach { v ->
                                SelectRow(
                                    text = "${v.locale.toLanguageTag()} — ${v.name}",
                                    selected = project.voiceName == v.name,
                                    secondary = if (v.isNetworkConnectionRequired) "نیازمند اینترنت" else null,
                                    onClick = { pickVoice(v.name) },
                                )
                            }
                        }
                        if (project.voiceName.isNotBlank() && selectedVoice != null &&
                            !selectedVoice.locale.language.equals("fa", true)
                        ) {
                            Text(
                                "هشدار: این صدا فارسی نیست؛ تلفظ فارسی درست نخواهد بود.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "سرعت صدا: ${faDigits(String.format(Locale.US, "%.2f", sheetRate))}×",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = sheetRate,
                            onValueChange = { sheetRate = ((it * 20f).roundToInt() / 20f).coerceIn(0.8f, 1.4f) },
                            onValueChangeFinished = {
                                saveProject(project.copy(speechRate = sheetRate, updatedAt = now()))
                            },
                            valueRange = 0.8f..1.4f,
                            steps = 11,
                        )
                        OutlinedButton(
                            onClick = { playSample() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) { Text("پخش نمونه صدا") }
                        ttsMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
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
                            Text(
                                text = "برگرداندن",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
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
                        if (clean.isNotEmpty()) {
                            saveProject(ProjectOps.rename(project, clean, now()))
                        }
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

/** Bottom action area: one primary button whose state changes, plus one small overflow menu. */
@Composable
private fun EditorBottomBar(
    generating: Boolean,
    exportState: ExportState,
    htmlBlank: Boolean,
    genError: String?,
    actionNotice: String?,
    onOpenSettings: () -> Unit,
    onPrimary: () -> Unit,
    onCancel: () -> Unit,
    onShare: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenFolder: () -> Unit,
    onRegenerate: () -> Unit,
    onRename: () -> Unit,
) {
    val busy = exportState is ExportState.Running || exportState is ExportState.Preparing
    val doneState = exportState as? ExportState.Done
    var menuOpen by remember { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            genError?.let { msg ->
                ErrorCard(
                    message = msg,
                    actionLabel = "تنظیمات هوش مصنوعی",
                    onAction = onOpenSettings,
                )
            }
            when (val st = exportState) {
                is ExportState.Failed -> ErrorCard(st.message)
                is ExportState.Cancelled -> MutedText("خروجی لغو شد. فایلی ساخته نشد.")
                else -> Unit
            }
            if (doneState != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ویدیو ذخیره شد",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = doneState.displayPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val details = buildString {
                        append(if (doneState.hasAudio) "دارای صدا" else "بی‌صدا")
                        if (!doneState.srtPath.isNullOrBlank()) {
                            append(" · زیرنویس: ")
                            append(doneState.srtPath.substringAfterLast('/'))
                        }
                    }
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    doneState.warning?.let { warn ->
                        Text(warn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            actionNotice?.let { MutedText(it) }

            when {
                generating -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text("در حال ساخت کد انیمیشن…", style = MaterialTheme.typography.labelLarge)
                }
                busy -> Row(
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
                        onClick = onCancel,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) { Text("لغو") }
                }
                doneState != null -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = onShare,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("اشتراک‌گذاری ویدیو")
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TextButton(onClick = onOpenVideo, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("باز کردن ویدیو")
                        }
                        TextButton(onClick = onOpenFolder, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_folder),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("پوشه")
                        }
                        Spacer(Modifier.weight(1f))
                        Box {
                            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.MoreVert, contentDescription = "گزینه‌های بیشتر")
                            }
                            EditorMenu(
                                expanded = menuOpen,
                                onDismiss = { menuOpen = false },
                                onRegenerate = onRegenerate,
                                onRename = onRename,
                                canRegenerate = !htmlBlank,
                            )
                        }
                    }
                }
                else -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = onPrimary,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                    ) { Text(if (htmlBlank) "ساخت انیمیشن" else "ساخت ویدیو") }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_expand_more),
                                contentDescription = "گزینه‌های بیشتر",
                            )
                        }
                        EditorMenu(
                            expanded = menuOpen,
                            onDismiss = { menuOpen = false },
                            onRegenerate = onRegenerate,
                            onRename = onRename,
                            canRegenerate = !htmlBlank,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRegenerate: () -> Unit,
    onRename: () -> Unit,
    canRegenerate: Boolean,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("ساخت دوباره انیمیشن") },
            enabled = canRegenerate,
            onClick = {
                onDismiss()
                onRegenerate()
            },
        )
        DropdownMenuItem(
            text = { Text("تغییر نام پروژه") },
            onClick = {
                onDismiss()
                onRename()
            },
        )
    }
}

/**
 * Live preview WebView. JavaScript is enabled, but there is NO JavascriptInterface,
 * file access is disabled, network loads are blocked, and all sub-resource requests
 * are refused. Only console error text is read back for display.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewWebView(
    html: String,
    aspect: AspectRatio,
    t: Double,
    playing: Boolean,
    durationSeconds: Int,
    overlayJs: String = "",
    onTime: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    val latestT by rememberUpdatedState(t)
    val latestDuration by rememberUpdatedState(durationSeconds)
    val latestOnTime by rememberUpdatedState(onTime)

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                @Suppress("DEPRECATION")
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
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
                }
                webView = this
            }
        },
    )

    LaunchedEffect(html) {
        ready = false
        val wv = webView ?: return@LaunchedEffect
        if (html.isNotBlank()) {
            wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        } else {
            wv.loadUrl("about:blank")
        }
    }

    LaunchedEffect(ready, html) {
        if (!ready) return@LaunchedEffect
        val wv = webView ?: return@LaunchedEffect
        val css = "html,body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;width:100vw;height:100vh}" +
            "canvas#stage{display:block!important;width:100vw!important;height:100vh!important;image-rendering:pixelated!important;image-rendering:crisp-edges!important}"
        wv.evaluateJavascript(
            "(function(){var s=document.createElement('style');s.textContent=${
                css.replace("\\", "\\\\").replace("\"", "\\\"")
            };document.head.appendChild(s);return 'ok';})()",
            null,
        )
    }

    LaunchedEffect(ready, html, overlayJs) {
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
    }

    LaunchedEffect(t, ready, html) {
        if (!ready) return@LaunchedEffect
        val wv = webView ?: return@LaunchedEffect
        val ts = String.format(Locale.US, "%.4f", t)
        wv.evaluateJavascript("(function(){try{window.__seek($ts);}catch(e){}})()", null)
    }

    LaunchedEffect(playing, ready, html) {
        if (!playing || !ready) return@LaunchedEffect
        var last = System.nanoTime()
        while (isActive) {
            delay(33)
            val now = System.nanoTime()
            val dt = (now - last) / 1_000_000_000.0
            last = now
            var nt = latestT + dt
            if (nt >= latestDuration) nt = 0.0
            latestOnTime(nt)
        }
    }
}
