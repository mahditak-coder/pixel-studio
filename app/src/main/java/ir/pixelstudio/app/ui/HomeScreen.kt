package ir.pixelstudio.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.pixelstudio.app.core.AspectRatio
import ir.pixelstudio.app.core.Project
import ir.pixelstudio.app.core.ProjectOps
import ir.pixelstudio.app.core.ProjectTransfer
import ir.pixelstudio.app.core.TopicSuggestions
import ir.pixelstudio.app.render.ExportState

/**
 * Home: project list (or a short empty state) and ONE composer at the bottom.
 * The composer is the single entry for making a new video: topic + quick duration/aspect sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    projects: List<Project>,
    modifier: Modifier = Modifier,
    exportState: ExportState = ExportState.Idle,
    activeExportProjectId: String? = null,
    onCreateProject: (topic: String, aspect: AspectRatio, duration: Int) -> Unit,
    onOpenProject: (Project) -> Unit,
    onRenameProject: (Project, String) -> Unit,
    onDuplicateProject: (Project) -> Unit,
    onDeleteProject: (Project) -> Unit,
    onExportProjects: () -> String = { "" },
    onImportProjects: (String) -> String = { "" },
) {
    val context = LocalContext.current
    var transferNotice by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ProjectTransfer.MIME)) { uri ->
        if (uri != null) {
            transferNotice = try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(onExportProjects().toByteArray(Charsets.UTF_8))
                } ?: error("empty")
                "فایل پشتیبان پروژه‌ها ذخیره شد."
            } catch (e: Exception) {
                "ذخیره فایل پروژه‌ها ناموفق بود."
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            transferNotice = try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("empty")
                onImportProjects(raw)
            } catch (e: Exception) {
                "خواندن فایل پروژه‌ها ناموفق بود."
            }
        }
    }
    var topic by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var aspect by remember { mutableStateOf(AspectRatio.TALL) }
    var duration by remember { mutableIntStateOf(30) }
    var showQuickSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val visible = remember(projects, query) { ProjectOps.filtered(projects, query) }

    fun send() {
        val clean = topic.trim()
        if (clean.isEmpty()) return
        keyboard?.hide()
        onCreateProject(clean, aspect, duration)
        topic = ""
    }

    Column(modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        ) {
            Text(
                text = "Pixel Studio",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            var headerMenu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { headerMenu = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "پشتیبان پروژه‌ها")
                }
                DropdownMenu(expanded = headerMenu, onDismissRequest = { headerMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("خروجی گرفتن از پروژه‌ها") },
                        onClick = {
                            headerMenu = false
                            exportLauncher.launch(ProjectTransfer.suggestedFileName(System.currentTimeMillis()))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("ورود پروژه‌ها") },
                        onClick = {
                            headerMenu = false
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                    )
                }
            }
        }
        transferNotice?.let { msg ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 20.dp, end = 12.dp, bottom = 4.dp),
            ) {
                MutedText(msg, Modifier.weight(1f))
                TextButton(onClick = { transferNotice = null }) { Text("بستن") }
            }
        }

        if (projects.isEmpty()) {
            // Empty state: one clear action that focuses the single composer below.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "از یک موضوع، ویدیوی کوتاه پیکسل‌آرت بساز",
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    MutedText(
                        text = "موضوع را بنویس یا یکی از پیشنهادها را بزن. هوش مصنوعی انیمیشن، زیرنویس فارسی و موسیقی را می‌سازد.",
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = { focusRequester.requestFocus() },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("نوشتن اولین موضوع")
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // Search appears only when the list is long enough to need it, and it filters for real.
                if (projects.size >= 6) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("جست‌وجو در پروژه‌ها") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "پاک کردن جست‌وجو")
                                }
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                if (visible.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        MutedText("پروژه‌ای با این نام پیدا نشد.")
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(visible.size, key = { visible[it].id }) { index ->
                            val p = visible[index]
                            ProjectCard(
                                project = p,
                                exportStatus = when {
                                    activeExportProjectId != p.id -> null
                                    exportState is ExportState.Running -> "در حال ساخت ویدیو… ${faInt(exportState.percent)}٪"
                                    exportState is ExportState.Preparing -> exportState.message
                                    else -> null
                                },
                                onOpen = { onOpenProject(p) },
                                onRename = {
                                    renameTarget = p
                                    renameText = p.title
                                },
                                onDuplicate = { onDuplicateProject(p) },
                                onDelete = { deleteTarget = p },
                            )
                        }
                        item { Spacer(Modifier.height(4.dp)) }
                    }
                }
            }
        }

        HomeComposer(
            topic = topic,
            onTopicChange = { topic = it },
            aspect = aspect,
            duration = duration,
            onOpenQuickSettings = { showQuickSheet = true },
            onSend = { send() },
            focusRequester = focusRequester,
        )
        Spacer(Modifier.height(8.dp))
    }

    if (showQuickSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQuickSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            QuickSettingsSheet(
                aspect = aspect,
                duration = duration,
                onPickAspect = { aspect = it },
                onPickDuration = { duration = it },
                onDone = { showQuickSheet = false },
            )
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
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
                        if (clean.isNotEmpty()) onRenameProject(target, clean)
                        renameTarget = null
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("ذخیره") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("انصراف") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف پروژه؟") },
            text = { Text("پروژه «${target.title}» و کد آن برای همیشه حذف می‌شود. فایل‌های MP4 ساخته‌شده در گالری پاک نمی‌شوند.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProject(target)
                    deleteTarget = null
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("انصراف") }
            },
        )
    }
}

@Composable
private fun HomeComposer(
    topic: String,
    onTopicChange: (String) -> Unit,
    aspect: AspectRatio,
    duration: Int,
    onOpenQuickSettings: () -> Unit,
    onSend: () -> Unit,
    focusRequester: FocusRequester,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TopicSuggestions.ALL.forEach { suggestion ->
                PixelChip(
                    text = suggestion,
                    selected = false,
                    onClick = { onTopicChange(suggestion) },
                    compact = true,
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)) {
                BasicTextField(
                    value = topic,
                    onValueChange = onTopicChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .focusRequester(focusRequester),
                    decorationBox = { inner ->
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            if (topic.isEmpty()) {
                                Text(
                                    text = "موضوعت را بنویس...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            inner()
                        }
                    },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PixelChip(
                        text = "${faDigits(aspect.id)} · ${faInt(duration)} ثانیه",
                        selected = false,
                        onClick = onOpenQuickSettings,
                        compact = true,
                    )
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = onSend,
                        enabled = topic.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (topic.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (topic.isNotBlank()) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "ساخت انیمیشن",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSettingsSheet(
    aspect: AspectRatio,
    duration: Int,
    onPickAspect: (AspectRatio) -> Unit,
    onPickDuration: (Int) -> Unit,
    onDone: () -> Unit,
) {
    val durations = listOf(10, 15, 30, 45, 60)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("مدت و نسبت ویدیوی تازه", style = MaterialTheme.typography.titleMedium)
        MutedText("مدت")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            durations.forEach { d ->
                PixelChip(
                    text = "${faInt(d)} ثانیه",
                    selected = d == duration,
                    onClick = { onPickDuration(d) },
                    compact = true,
                )
            }
        }
        MutedText("نسبت تصویر")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AspectRatio.ALL.forEach { ar ->
                PixelChip(
                    text = ar.label,
                    selected = ar == aspect,
                    onClick = { onPickAspect(ar) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) { Text("تأیید") }
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    exportStatus: String?,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = project.title.ifBlank { "پروژه بی‌نام" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${faDigits(project.aspect.id)} · ${faInt(project.durationSeconds)} ثانیه",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = exportStatus ?: when {
                        project.hasExport -> "آخرین خروجی: ${project.lastExportName}"
                        project.hasScript -> "سناریو آماده بازبینی"
                        project.hasHtml -> "آماده ساخت ویدیو"
                        else -> "بدون انیمیشن"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (project.hasExport) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "گزینه‌های پروژه")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("تغییر نام") },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("کپی پروژه") },
                        onClick = {
                            menuOpen = false
                            onDuplicate()
                        },
                        leadingIcon = {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(ir.pixelstudio.app.R.drawable.ic_copy),
                                contentDescription = null,
                            )
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                    )
                }
            }
        }
    }
}
