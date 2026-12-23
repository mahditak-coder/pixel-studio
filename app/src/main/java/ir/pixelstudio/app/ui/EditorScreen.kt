package ir.pixelstudio.app.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ir.pixelstudio.app.audio.PreviewAudioPlayer
import ir.pixelstudio.app.core.AspectRatio
import ir.pixelstudio.app.core.ContractValidator
import ir.pixelstudio.app.core.ConversationFlow
import ir.pixelstudio.app.core.ConversationStep
import ir.pixelstudio.app.core.GenState
import ir.pixelstudio.app.core.GenerationManager
import ir.pixelstudio.app.core.LlmClient
import ir.pixelstudio.app.core.MetadataBuilder
import ir.pixelstudio.app.core.OutputNaming
import ir.pixelstudio.app.core.PagePreparer
import ir.pixelstudio.app.core.Project
import ir.pixelstudio.app.core.ProjectOps
import ir.pixelstudio.app.core.SceneTimeline
import ir.pixelstudio.app.core.ScriptPlan
import ir.pixelstudio.app.core.ScriptScene
import ir.pixelstudio.app.core.ScriptValidator
import ir.pixelstudio.app.core.SubtitleOverlay
import ir.pixelstudio.app.core.SubtitlePosition
import ir.pixelstudio.app.core.SubtitleSize
import ir.pixelstudio.app.core.SubtitleStyle
import ir.pixelstudio.app.core.VideoMetadata
import ir.pixelstudio.app.core.VideoSpec
import ir.pixelstudio.app.core.VideoStyle
import ir.pixelstudio.app.render.ExportManager
import ir.pixelstudio.app.render.ExportOptions
import ir.pixelstudio.app.render.ExportRequest
import ir.pixelstudio.app.render.ExportState
import ir.pixelstudio.app.security.SecretStore
import ir.pixelstudio.app.security.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.Locale

private fun formatClock(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toInt()
    val m = total / 60
    val s = total % 60
    return faInt(m) + ":" + faDigits(String.format(Locale.US, "%02d", s))
}

private fun formatSeconds(ms: Int): String {
    val total = (ms / 1000)
    val m = total / 60
    val s = total % 60
    return faInt(m) + ":" + faDigits(String.format(Locale.US, "%02d", s))
}

private val DURATION_OPTIONS = listOf(10, 15, 20, 30, 45, 60)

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
    val context = LocalContext.current
    val latestProject by rememberUpdatedState(project)
    val aspect = project.aspect
    val duration = project.durationSeconds.coerceIn(10, 60)
    val plan = project.script
    val timings = project.timings
    val html = project.html
    val step = ConversationFlow.resolvedStep(project)
    val genStates by generationManager.states.collectAsState()
    val genState = genStates[project.id] ?: GenState()
    val exportState by exportManager.state.collectAsState()
    val previewAudio = remember { PreviewAudioPlayer() }

    var t by remember(project.id) { mutableDoubleStateOf(0.0) }
    var playing by remember(project.id) { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var actionNotice by remember { mutableStateOf<String?>(null) }
    var previewAudioMessage by remember { mutableStateOf<String?>(null) }
    var showCodeSheet by remember { mutableStateOf(false) }
    var codeText by remember(project.id) { mutableStateOf(project.html) }
    var codeError by remember { mutableStateOf<String?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember(project.title) { mutableStateOf(project.title) }
    var regenerateIndex by remember { mutableStateOf<Int?>(null) }

    val fontCss = remember(context) { ExportManager.loadFontCss(context) }
    val cues = remember(timings) { SceneTimeline.toCues(timings) }
    val overlayJs = remember(
        cues,
        project.subtitlesEnabled,
        project.subtitleStyle,
        project.subtitleSize,
        project.subtitlePosition,
        project.subtitleBgOpacity,
        project.subtitleHighlight,
        aspect,
        fontCss,
    ) {
        if (!project.subtitlesEnabled) {
            ""
        } else {
            SubtitleOverlay.buildJs(cues, project.subtitleSettings, aspect, fontCss)
        }
    }

    fun now(): Long = System.currentTimeMillis()

    fun chooseStyle(style: VideoStyle) {
        if (project.style == style.id && project.styleChosen) return
        val updated = ProjectOps.setStyle(latestProject, style, now())
        onSave(updated)
        exportManager.reset()
    }

    fun startScript() {
        generationManager.clearError(latestProject.id)
        generationManager.startScript(latestProject, aspect, duration)
    }

    fun approveScenario() {
        val p = latestProject
        val current = p.script ?: return
        val errors = ScriptValidator.validate(current)
        if (errors.isNotEmpty()) {
            actionNotice = errors.first()
            return
        }
        actionNotice = null
        onSave(ProjectOps.approveScenario(p, current, now()))
        previewAudio.stop()
        playing = false
        t = 0.0
        exportManager.reset()
    }

    fun startAnimation() {
        val p = latestProject
        generationManager.clearError(p.id)
        generationManager.startAnimation(p, aspect, duration, p.script, p.timings)
        previewAudio.stop()
        playing = false
        t = 0.0
    }

    fun startPreviewAudio(from: Double) {
        if (!project.musicEnabled && !project.sfxEnabled) {
            previewAudioMessage = "موسیقی و افکت صدا خاموش است."
            return
        }
        previewAudioMessage = null
        previewAudio.play(
            fromSeconds = from,
            durationSeconds = duration,
            musicEnabled = project.musicEnabled,
            sfxEnabled = project.sfxEnabled,
            musicVolume = project.musicVolume,
            style = project.videoStyle,
            sceneStartsMs = timings.map { it.startMs },
        )
    }

    fun togglePlay() {
        if (playing) {
            playing = false
            previewAudio.stop()
        } else {
            if (t >= duration) t = 0.0
            playing = true
            startPreviewAudio(t)
        }
    }

    fun startExport() {
        val snapshot = latestProject
        val currentPlan = snapshot.script ?: return
        if (snapshot.html.isBlank()) return
        val check = ContractValidator.validate(snapshot.html, duration.toDouble(), snapshot.videoStyle)
        if (!check.valid) {
            actionNotice = "کد فعلی معتبر نیست؛ آن را از «نمایش کد» اصلاح کنید."
            return
        }
        playing = false
        previewAudio.stop()
        actionNotice = null
        exportManager.reset()
        val settings = snapshot.subtitleSettings
        val meta = MetadataBuilder.build(currentPlan, snapshot.videoStyle)
        exportManager.start(
            request = ExportRequest(
                html = snapshot.html,
                spec = VideoSpec(aspect, duration, 30),
                options = ExportOptions(
                    style = snapshot.videoStyle,
                    subtitlesEnabled = snapshot.subtitlesEnabled,
                    subtitleStyle = settings.style,
                    subtitleSize = settings.size.id,
                    subtitlePosition = settings.position.id,
                    subtitleBgOpacity = settings.bgOpacity,
                    subtitleHighlight = settings.highlight,
                    musicEnabled = snapshot.musicEnabled,
                    sfxEnabled = snapshot.sfxEnabled,
                    musicVolume = snapshot.musicVolume,
                ),
                metadata = meta,
                scriptPlan = currentPlan,
                timings = snapshot.timings,
            ),
            projectId = snapshot.id,
        )
    }

    fun restoreVersion(index: Int) {
        val restored = ProjectOps.restoreVersion(latestProject, index, now())
        onSave(restored)
        codeText = restored.html
        codeError = null
        playing = false
        previewAudio.stop()
        t = 0.0
        exportManager.reset()
    }

    fun copyMetadata() {
        val snapshot = latestProject
        val currentPlan = snapshot.script
        val meta = if (currentPlan != null) {
            MetadataBuilder.build(currentPlan, snapshot.videoStyle)
        } else {
            VideoMetadata(snapshot.title, "", emptyList(), 1.0)
        }
        val text = buildString {
            append(meta.title)
            if (meta.description.isNotBlank()) append("\n\n").append(meta.description)
            if (meta.hashtags.isNotEmpty()) append("\n\n").append(meta.hashtags.joinToString(" "))
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("video metadata", text))
        actionNotice = "متن انتشار کپی شد."
    }

    // New project from the home composer: write the script once.
    LaunchedEffect(autoStartScript, project.id) {
        if (autoStartScript && plan == null && html.isBlank() && project.styleChosen && !genState.running && genState.error == null) {
            generationManager.startScript(latestProject, aspect, duration)
        }
    }

    // An old export result becomes stale when the code, script or audio/subtitle settings change.
    LaunchedEffect(
        html,
        project.scriptJson,
        project.durationSeconds,
        project.subtitlesEnabled,
        project.subtitleStyle,
        project.subtitleSize,
        project.subtitlePosition,
        project.subtitleBgOpacity,
        project.subtitleHighlight,
        project.musicEnabled,
        project.sfxEnabled,
        project.musicVolume,
    ) {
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
        val check = ContractValidator.validate(trimmed, duration.toDouble(), latestProject.videoStyle)
        if (check.valid) {
            codeError = null
            playing = false
            previewAudio.stop()
            val updated = ProjectOps.setHtml(
                project = latestProject,
                newHtml = trimmed,
                note = ProjectOps.CODE_EDIT_NOTE,
                now = now(),
                coalesceWindowMs = ProjectOps.CODE_EDIT_COALESCE_MS,
            )
            exportManager.reset()
            onSave(updated)
        } else {
            codeError = "کد معتبر نیست:\n${check.message}"
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            previewAudio.release()
        }
    }

    val validCurrentHtml = remember(html, duration, project.style) {
        html.isNotBlank() && ContractValidator.validate(html, duration.toDouble(), project.videoStyle).valid
    }
    val liveDone = (exportState as? ExportState.Done)?.takeIf { it.projectId == project.id || it.projectId.isBlank() }
    val doneReached = step == ConversationStep.DONE
    val finalDone: ExportState.Done? = when {
        liveDone != null -> liveDone
        project.hasExport -> {
            val meta = plan?.let { MetadataBuilder.build(it, project.videoStyle) }
            ExportState.Done(
                uri = Uri.parse(project.lastExportUri),
                displayPath = project.lastExportDisplayPath,
                fileName = project.lastExportName,
                sizeBytes = 0L,
                hasAudio = project.musicEnabled || project.sfxEnabled,
                title = meta?.title ?: project.title,
                description = meta?.description.orEmpty(),
                hashtags = meta?.hashtags.orEmpty(),
                projectId = project.id,
            )
        }
        else -> null
    }

    val timingsFresh = ConversationFlow.timingsFresh(project)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
                navigationIcon = {
                    IconButton(onClick = {
                        previewAudio.stop()
                        playing = false
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = project.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = ConversationFlow.stepLabel(step),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        codeText = latestProject.html
                        codeError = null
                        showCodeSheet = true
                    }) {
                        Text("کد", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "بیشتر")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("تغییر نام پروژه") },
                            onClick = {
                                renameText = latestProject.title
                                showRename = true
                                showMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("تنظیمات هوش مصنوعی") },
                            onClick = {
                                showMenu = false
                                onOpenSettings()
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Step 1: style.
            if (!project.styleChosen) {
                MessageCard {
                    Text("سبک تصویر", style = MaterialTheme.typography.titleMedium)
                    MutedText("یکی از دو سبک را انتخاب کنید. سبک روی سناریو، انیمیشن و متن انتشار اثر می‌گذارد.")
                    StyleOption(
                        style = VideoStyle.PIXEL_ART,
                        description = "صحنه‌های گرافیکی پیکسلی با موتور پیکسل‌آرت",
                        selected = false,
                        onClick = { chooseStyle(VideoStyle.PIXEL_ART) },
                    )
                    StyleOption(
                        style = VideoStyle.MOTION_GRAPHICS,
                        description = "نمودار، شکل، رنگ و متن صاف با موتور موشن‌گرافیک",
                        selected = false,
                        onClick = { chooseStyle(VideoStyle.MOTION_GRAPHICS) },
                    )
                }
                MutedText("پس از انتخاب سبک، سناریو ساخته می‌شود.")
            } else {
                CompletedStepRow(
                    text = "سبک: ${project.videoStyle.label}",
                    trailing = {
                        SecondaryAction("تغییر سبک") {
                            if (plan == null) {
                                onSave(project.copy(styleChosen = false, conversationStep = ConversationStep.STYLE.id))
                            } else {
                                actionNotice = "برای تغییر سبک، پروژه جدیدی بسازید یا سناریو را دوباره بسازید."
                            }
                        }
                    },
                )
            }

            // Step 2: script.
            if (project.styleChosen) {
                if (plan == null) {
                    if (step == ConversationStep.SCRIPT) {
                        MessageCard {
                            Text("سناریو", style = MaterialTheme.typography.titleMedium)
                            when {
                                genState.running -> StepProgressRow(
                                    text = genState.stage.ifBlank { "در حال نوشتن سناریو…" },
                                    onCancel = { generationManager.cancel(project.id) },
                                )
                                genState.error != null -> {
                                    ErrorCard(
                                        message = genState.error.orEmpty(),
                                        actionLabel = "تنظیمات هوش مصنوعی",
                                        onAction = onOpenSettings,
                                    )
                                    SecondaryAction("تلاش دوباره") { startScript() }
                                }
                                else -> {
                                    MutedText("مدت ویدیو را انتخاب کنید، سپس سناریو ساخته می‌شود.")
                                    DurationChips(
                                        selected = duration,
                                        onSelect = { seconds ->
                                            onSave(ProjectOps.setDuration(latestProject, seconds, now()))
                                        },
                                    )
                                    PrimaryAction("ساخت سناریو") { startScript() }
                                }
                            }
                        }
                    }
                } else if (!project.scenarioApproved) {
                    MessageCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (project.title.isBlank()) "سناریو" else plan.title,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryAction("ساخت دوباره سناریو", enabled = !genState.running) { startScript() }
                        }
                        if (genState.running) {
                            StepProgressRow(
                                text = genState.stage.ifBlank { "در حال نوشتن سناریو…" },
                                onCancel = { generationManager.cancel(project.id) },
                            )
                        }
                        genState.error?.let { error ->
                            ErrorCard(message = error, actionLabel = "تنظیمات هوش مصنوعی", onAction = onOpenSettings)
                        }
                        genState.notice?.let { MutedText(it) }
                        MutedText(
                            "زیرنویس هر صحنه را می‌توانید مستقیم ویرایش کنید. مدت ویدیو: ${faInt(duration)} ثانیه.",
                        )
                        DurationChips(
                            selected = duration,
                            onSelect = { seconds ->
                                onSave(ProjectOps.setDuration(latestProject, seconds, now()))
                            },
                        )
                        plan.scenes.forEachIndexed { index, scene ->
                            SceneEditorCard(
                                index = index,
                                scene = scene,
                                total = plan.scenes.size,
                                onSubtitleSave = { text ->
                                    onSave(ProjectOps.updateSceneSubtitle(latestProject, index, text, now()))
                                },
                                onVisualSave = { text ->
                                    onSave(ProjectOps.updateSceneVisual(latestProject, index, text, now()))
                                },
                                onRegenerate = { regenerateIndex = index },
                                regenerateEnabled = !genState.running,
                            )
                        }
                        plan.claims().forEach { claim ->
                            MutedText("نکته علمی: ${claim.text}")
                        }
                        actionNotice?.let { MutedText(it) }
                        PrimaryAction("تأیید سناریو") { approveScenario() }
                    }
                } else {
                    CompletedStepRow(
                        text = "سناریو تأیید شد · ${faInt(plan.scenes.size)} صحنه · ${faInt(duration)} ثانیه",
                        trailing = {
                            if (!project.animationApproved) {
                                SecondaryAction("ویرایش سناریو") {
                                    onSave(
                                        project.copy(
                                            scenarioApproved = false,
                                            animationApproved = false,
                                            conversationStep = ConversationStep.SCRIPT.id,
                                            updatedAt = now(),
                                        ),
                                    )
                                }
                            }
                        },
                    )
                    plan.scenes.forEachIndexed { index, scene ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = faInt(index + 1),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = scene.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Step 3: animation generation.
            if (project.scenarioApproved && plan != null) {
                if (html.isBlank()) {
                    if (step == ConversationStep.ANIMATION) {
                        MessageCard {
                            Text("ساخت انیمیشن", style = MaterialTheme.typography.titleMedium)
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
                                    SecondaryAction("تلاش دوباره") { startAnimation() }
                                }
                                else -> {
                                    genState.notice?.let { MutedText(it) }
                                    MutedText("انیمیشن با سبک «${project.videoStyle.label}» و مدت ${faInt(duration)} ثانیه ساخته می‌شود.")
                                    PrimaryAction("ساخت انیمیشن") { startAnimation() }
                                }
                            }
                        }
                    }
                } else {
                    if (!project.animationApproved) {
                        if (step == ConversationStep.PREVIEW) {
                            MessageCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "بازبینی انیمیشن",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    SecondaryAction("نمایش کد") {
                                        codeText = latestProject.html
                                        codeError = null
                                        showCodeSheet = true
                                    }
                                }
                                if (genState.running) {
                                    StepProgressRow(
                                        text = genState.stage.ifBlank { "در حال نوشتن کد انیمیشن…" },
                                        onCancel = { generationManager.cancel(project.id) },
                                    )
                                }
                                genState.error?.let { error ->
                                    ErrorCard(message = error, actionLabel = "تنظیمات هوش مصنوعی", onAction = onOpenSettings)
                                }
                                PreviewBox(
                                    html = html,
                                    t = t,
                                    playing = playing,
                                    durationSeconds = duration,
                                    overlayJs = overlayJs,
                                    style = project.videoStyle,
                                    aspect = aspect,
                                    onTime = { t = it },
                                    onLoop = {},
                                    onError = { previewError = it },
                                )
                                PlaybackControls(
                                    t = t,
                                    duration = duration,
                                    playing = playing,
                                    onToggle = {
                                        if (playing) {
                                            playing = false
                                        } else {
                                            playing = true
                                        }
                                    },
                                    onSeek = { value ->
                                        playing = false
                                        t = value
                                    },
                                )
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
                                PrimaryAction("تأیید انیمیشن") {
                                    onSave(ProjectOps.approveAnimation(latestProject, now()))
                                    previewError = null
                                }
                                SecondaryAction("ساخت دوباره انیمیشن", enabled = !genState.running) { startAnimation() }
                            }
                        } else {
                            CompletedStepRow("کد انیمیشن ساخته شد")
                        }
                    } else {
                        CompletedStepRow(
                            text = "انیمیشن تأیید شد",
                            trailing = {
                                SecondaryAction("نمایش کد") {
                                    codeText = latestProject.html
                                    codeError = null
                                    showCodeSheet = true
                                }
                            },
                        )
                    }
                }
            }

            // Step 5: subtitles and music/SFX settings.
            if (project.scenarioApproved && project.animationApproved && timingsFresh &&
                (step == ConversationStep.SETTINGS || step == ConversationStep.FINAL_PREVIEW)
            ) {
                MessageCard {
                    Text("زیرنویس", style = MaterialTheme.typography.titleMedium)
                    ToggleRow(
                        label = "زیرنویس فارسی",
                        checked = project.subtitlesEnabled,
                        onChange = { onSave(ProjectOps.setSubtitlesOn(latestProject, it, now())) },
                    )
                    if (project.subtitlesEnabled) {
                        MutedText("شکل زیرنویس")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SubtitleStyle.entries.forEach { style ->
                                PixelChip(
                                    text = style.label,
                                    selected = project.subtitleSettings.style == style,
                                    onClick = { onSave(ProjectOps.setSubtitleStyle(latestProject, style, now())) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        MutedText("اندازه")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SubtitleSize.entries.forEach { size ->
                                PixelChip(
                                    text = size.label,
                                    selected = project.subtitleSettings.size == size,
                                    onClick = { onSave(ProjectOps.setSubtitleSize(latestProject, size, now())) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        MutedText("جای زیرنویس")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SubtitlePosition.entries.forEach { position ->
                                PixelChip(
                                    text = position.label,
                                    selected = project.subtitleSettings.position == position,
                                    onClick = { onSave(ProjectOps.setSubtitlePosition(latestProject, position, now())) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        ToggleRow(
                            label = "برجسته‌سازی کلمه کلیدی",
                            checked = project.subtitleSettings.highlight,
                            onChange = { onSave(ProjectOps.setSubtitleHighlight(latestProject, it, now())) },
                        )
                        Text(
                            "شفافیت زمینه: ${faInt((project.subtitleSettings.bgOpacity * 100).toInt())}٪",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = project.subtitleSettings.bgOpacity,
                            onValueChange = { onSave(ProjectOps.setSubtitleBgOpacity(latestProject, it, now())) },
                            valueRange = 0f..0.95f,
                        )
                    }
                }

                MessageCard {
                    Text("موسیقی و افکت صدا", style = MaterialTheme.typography.titleMedium)
                    MutedText("موسیقی و افکت‌های صدا مستقل از روایت هستند و در ویدیو شنیده می‌شوند.")
                    ToggleRow(
                        label = "موسیقی پس‌زمینه",
                        checked = project.musicEnabled,
                        onChange = { onSave(ProjectOps.setMusicOn(latestProject, it, now())) },
                    )
                    ToggleRow(
                        label = "افکت‌های صدا",
                        checked = project.sfxEnabled,
                        onChange = { onSave(ProjectOps.setSfxOn(latestProject, it, now())) },
                    )
                    Text(
                        "صدای موسیقی: ${faInt((project.musicVolume * 100).toInt())}٪",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = project.musicVolume,
                        onValueChange = { onSave(ProjectOps.setMusicVolume(latestProject, it, now())) },
                        valueRange = 0f..1f,
                        enabled = project.musicEnabled,
                    )
                    if (!project.musicEnabled && !project.sfxEnabled) {
                        MutedText("موسیقی و افکت صدا خاموش است؛ خروجی بدون صدا خواهد بود.")
                    }
                }

                if (step == ConversationStep.SETTINGS) {
                    PrimaryAction("نمایش پیش‌نمایش نهایی") {
                        previewError = null
                        t = 0.0
                        playing = false
                        previewAudio.stop()
                        onSave(ProjectOps.openFinalPreview(latestProject, now()))
                    }
                }
            }

            // Step 6: final preview and export.
            if (project.scenarioApproved && project.animationApproved && timingsFresh &&
                (step == ConversationStep.FINAL_PREVIEW || step == ConversationStep.DONE)
            ) {
                if (!doneReached) {
                    MessageCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "پیش‌نمایش نهایی",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryAction("تنظیمات") {
                                playing = false
                                previewAudio.stop()
                                onSave(ProjectOps.backToSettings(latestProject, now()))
                            }
                        }
                        MutedText("این پیش‌نمایش دقیقاً همان زیرنویس، موسیقی و افکت صدا را دارد که در خروجی MP4 نوشته می‌شود.")
                        PreviewBox(
                            html = html,
                            t = t,
                            playing = playing,
                            durationSeconds = duration,
                            overlayJs = overlayJs,
                            style = project.videoStyle,
                            aspect = aspect,
                            onTime = { t = it },
                            onLoop = { if (playing) startPreviewAudio(0.0) },
                            onError = { previewError = it },
                        )
                        PlaybackControls(
                            t = t,
                            duration = duration,
                            playing = playing,
                            onToggle = { togglePlay() },
                            onSeek = { value ->
                                playing = false
                                previewAudio.stop()
                                t = value
                            },
                        )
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
                            is ExportState.Failed -> ErrorCard(message = st.message)
                            is ExportState.Cancelled -> MutedText("خروجی لغو شد. فایلی ساخته نشد.")
                            else -> Unit
                        }
                        actionNotice?.let { MutedText(it) }
                        val exportBusy = exportState is ExportState.Preparing || exportState is ExportState.Running
                        PrimaryAction(
                            text = "ساخت خروجی MP4",
                            enabled = !exportBusy && validCurrentHtml,
                            onClick = { startExport() },
                        )
                        if (!validCurrentHtml) {
                            MutedText("کد فعلی معتبر نیست؛ از «نمایش کد» اصلاح کنید.")
                        }
                    }
                } else {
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
                        SecondaryAction("تغییر زیرنویس یا صدا و ساخت دوباره") {
                            actionNotice = null
                            onSave(ProjectOps.backToSettings(latestProject, now()))
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (regenerateIndex != null) {
        val index = regenerateIndex ?: 0
        RegenerateSceneDialog(
            index = index,
            onDismiss = { regenerateIndex = null },
            onConfirm = { instruction ->
                regenerateIndex = null
                val p = latestProject
                val current = p.script ?: return@RegenerateSceneDialog
                generationManager.clearError(p.id)
                generationManager.regenerateScene(p, current, index, duration, instruction, aspect)
            },
        )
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

private fun ScriptPlan.claims(): List<ir.pixelstudio.app.core.ScriptClaim> =
    scenes.flatMap { it.claims }

@Composable
private fun StyleOption(
    style: VideoStyle,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    SelectRow(
        text = style.label,
        selected = selected,
        secondary = description,
        onClick = onClick,
    )
}

@Composable
private fun DurationChips(selected: Int, onSelect: (Int) -> Unit) {
    MutedText("مدت ویدیو (ثانیه)")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DURATION_OPTIONS.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { seconds ->
                    PixelChip(
                        text = faInt(seconds),
                        selected = selected == seconds,
                        onClick = { onSelect(seconds) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SceneEditorCard(
    index: Int,
    scene: ScriptScene,
    total: Int,
    onSubtitleSave: (String) -> Unit,
    onVisualSave: (String) -> Unit,
    onRegenerate: () -> Unit,
    regenerateEnabled: Boolean,
) {
    var subtitle by remember(index, scene.subtitle) { mutableStateOf(scene.subtitle) }
    var visual by remember(index, scene.visual) { mutableStateOf(scene.visual) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "صحنه ${faInt(index + 1)} از ${faInt(total)}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                SecondaryAction("بازنویسی این صحنه", enabled = regenerateEnabled) { onRegenerate() }
            }
            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = { Text("زیرنویس (روی ویدیو)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            if (subtitle.trim() != scene.subtitle.trim()) {
                SecondaryAction("ذخیره زیرنویس") { onSubtitleSave(subtitle) }
            }
            var showVisual by remember(index, scene.visual) { mutableStateOf(false) }
            if (scene.visual.isNotBlank() || showVisual) {
                OutlinedTextField(
                    value = visual,
                    onValueChange = { visual = it },
                    label = { Text("توضیح تصویر این صحنه") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                if (visual.trim() != scene.visual.trim()) {
                    SecondaryAction("ذخیره توضیح تصویر") { onVisualSave(visual) }
                }
            } else {
                SecondaryAction("ویرایش توضیح تصویر") { showVisual = true }
            }
            if (scene.highlight.isNotBlank()) {
                MutedText("کلمه کلیدی: ${scene.highlight}")
            }
            scene.claims.forEach { claim ->
                MutedText("نکته علمی: ${claim.text}" + if (claim.uncertain) " (نیازمند بررسی)" else "")
            }
        }
    }
}

@Composable
private fun RegenerateSceneDialog(
    index: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var instruction by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("بازنویسی صحنه ${faInt(index + 1)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MutedText("اگر توضیح خاصی برای این صحنه دارید بنویسید؛ در غیر این صورت خالی بگذارید.")
                OutlinedTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    label = { Text("توضیح اختیاری") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(instruction.trim()) }) { Text("بازنویسی") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}

@Composable
private fun PreviewBox(
    html: String,
    t: Double,
    playing: Boolean,
    durationSeconds: Int,
    overlayJs: String,
    style: VideoStyle,
    aspect: AspectRatio,
    onTime: (Double) -> Unit,
    onLoop: () -> Unit,
    onError: (String) -> Unit,
) {
    val targetRatio = aspect.logicalWidth.toFloat() / aspect.logicalHeight.toFloat()
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val maxPreviewHeight = 400.dp
        val previewWidth = if (maxWidth / targetRatio <= maxPreviewHeight) maxWidth else maxPreviewHeight * targetRatio
        Box(
            modifier = Modifier
                .width(previewWidth)
                .aspectRatio(targetRatio)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            PreviewWebView(
                html = html,
                t = t,
                playing = playing,
                durationSeconds = durationSeconds,
                overlayJs = overlayJs,
                style = style,
                onTime = onTime,
                onLoop = onLoop,
                onError = onError,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PlaybackControls(
    t: Double,
    duration: Int,
    playing: Boolean,
    onToggle: () -> Unit,
    onSeek: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SecondaryAction(if (playing) "توقف" else "پخش") { onToggle() }
            Slider(
                value = t.toFloat().coerceIn(0f, duration.toFloat()),
                onValueChange = { value -> onSeek(value.toDouble()) },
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
            append(if (done.hasAudio) "دارای موسیقی و افکت صدا" else "بی‌صدا")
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
        done.srtPath?.let { srt ->
            Text("فایل زیرنویس: $srt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            MutedText("تغییرات معتبر به‌طور خودکار ذخیره می‌شود. با تغییر کد، انیمیشن دوباره بررسی می‌شود.")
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
 * Preview WebView. Uses the exact same PagePreparer (engine + app-owned clock) and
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
    style: VideoStyle,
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

    LaunchedEffect(html, style) {
        ready = false
        val wv = webView ?: return@LaunchedEffect
        if (html.isNotBlank()) {
            wv.loadDataWithBaseURL(null, PagePreparer.prepare(html, style = style), "text/html", "UTF-8", null)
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
