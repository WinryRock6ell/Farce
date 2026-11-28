package com.jotnotes.app.ui.editor

import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.R
import com.jotnotes.app.data.Note
import com.jotnotes.app.data.TextSpan
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.ConfirmDialog
import com.jotnotes.app.ui.components.PaletteDialog
import com.jotnotes.app.ui.theme.ThemeMode
import com.jotnotes.app.ui.theme.isDarkTheme
import com.jotnotes.app.ui.theme.noteBackground
import com.jotnotes.app.util.Files
import com.jotnotes.app.util.StyleKind
import com.jotnotes.app.util.isActive
import com.jotnotes.app.util.remapSpans
import com.jotnotes.app.util.toggleLineMarkers
import com.jotnotes.app.util.toggleStyle
import com.jotnotes.app.util.toAnnotated
import kotlinx.coroutines.delay

private data class Snapshot(val value: TextFieldValue, val spans: List<TextSpan>)

private const val UNDO_GROUP_MS = 800L
private const val UNDO_LIMIT = 60
private const val SAVE_DELAY_MS = 500L

/** Closer to a phone note app: larger body text with generous line spacing. */
private val NoteTitleStyle = TextStyle(
    fontSize = 22.sp,
    lineHeight = 32.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.2.sp,
)

private val NoteBodyStyle = TextStyle(
    fontSize = 17.sp,
    lineHeight = 30.sp,
    letterSpacing = 0.3.sp,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(viewModel: AppViewModel, noteId: String, snackbar: SnackbarHostState) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val loaded = notes.firstOrNull { it.id == noteId }
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("笔记不存在", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val context = LocalContext.current
    val dark = isDarkTheme(ThemeMode.fromInt(viewModel.settings.themeMode))
    val notebookName = viewModel.notebook(loaded.notebookId)?.name.orEmpty()

    var title by remember(noteId) { mutableStateOf(loaded.title) }
    var spans by remember(noteId) { mutableStateOf(loaded.spans) }
    var attachments by remember(noteId) { mutableStateOf(loaded.attachments) }
    var palette by remember(noteId) { mutableStateOf(loaded.palette) }
    var value by remember(noteId) {
        mutableStateOf(TextFieldValue(toAnnotated(loaded.text, loaded.spans), TextRange(loaded.text.length)))
    }

    val undoStack = remember(noteId) { ArrayDeque<Snapshot>() }
    val redoStack = remember(noteId) { ArrayDeque<Snapshot>() }
    var undoCount by remember(noteId) { mutableStateOf(0) }
    var redoCount by remember(noteId) { mutableStateOf(0) }
    var lastEdit by remember(noteId) { mutableStateOf(0L) }

    var menuOpen by remember { mutableStateOf(false) }
    var paletteOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var attachOpen by remember { mutableStateOf(false) }

    fun currentNote(): Note = loaded.copy(
        title = title,
        text = value.text,
        spans = spans,
        attachments = attachments,
        palette = palette,
    )

    fun commit(newValue: TextFieldValue, newSpans: List<TextSpan>, force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (force || now - lastEdit > UNDO_GROUP_MS) {
            undoStack.addLast(Snapshot(value, spans))
            while (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
            redoStack.clear()
            undoCount = undoStack.size
            redoCount = 0
            lastEdit = now
        } else {
            lastEdit = now
        }
        value = newValue
        spans = newSpans
    }

    fun undo() {
        val snapshot = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(Snapshot(value, spans))
        value = snapshot.value
        spans = snapshot.spans
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastEdit = 0L
    }

    fun redo() {
        val snapshot = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(Snapshot(value, spans))
        value = snapshot.value
        spans = snapshot.spans
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastEdit = 0L
    }

    fun toggleFormat(kind: StyleKind) {
        val selection = value.selection
        if (selection.collapsed) return
        val updated = toggleStyle(spans, selection.min, selection.max, kind)
        commit(
            TextFieldValue(toAnnotated(value.text, updated), selection, value.composition),
            updated,
            force = true,
        )
    }

    fun toggleList(numbered: Boolean) {
        val selection = value.selection
        val result = toggleLineMarkers(value.text, selection.min, selection.max, numbered)
        val updated = remapSpans(spans, value.text, result.text)
        commit(
            TextFieldValue(
                toAnnotated(result.text, updated),
                TextRange(result.selectionStart, result.selectionEnd),
            ),
            updated,
            force = true,
        )
    }

    fun addFromUri(uri: Uri) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty().ifEmpty { "附件-${System.currentTimeMillis()}" }
        val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null) {
            viewModel.notify("读取文件失败")
            return
        }
        viewModel.addAttachment(noteId, name, mime, bytes) { attachment ->
            attachments = attachments + attachment
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { addFromUri(it) }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { addFromUri(it) }
    }

    fun exportPdf() {
        viewModel.exportPdf(currentNote(), notebookName) { file ->
            Files.share(context, file, "application/pdf")
        }
    }

    LaunchedEffect(title, value.text, spans, palette, attachments) {
        if (title == loaded.title && value.text == loaded.text && spans == loaded.spans &&
            palette == loaded.palette && attachments == loaded.attachments
        ) {
            return@LaunchedEffect
        }
        delay(SAVE_DELAY_MS)
        viewModel.persist(currentNote().copy(updatedAt = System.currentTimeMillis()))
    }

    DisposableEffect(noteId) {
        onDispose {
            val latest = viewModel.note(noteId)
            if (latest != null && !latest.trashed) {
                viewModel.persist(currentNote().copy(updatedAt = System.currentTimeMillis()))
            }
        }
    }

    val selection = value.selection
    val hasSelection = !selection.collapsed
    val boldActive = hasSelection && isActive(spans, selection.min, selection.max, StyleKind.BOLD)
    val italicActive = hasSelection && isActive(spans, selection.min, selection.max, StyleKind.ITALIC)
    val underlineActive = hasSelection && isActive(spans, selection.min, selection.max, StyleKind.UNDERLINE)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        topBar = {
            TopAppBar(
                title = { Text(notebookName.ifEmpty { "笔记" }) },
                navigationIcon = {
                    IconButton(onClick = { viewModel.goBack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { undo() }, enabled = undoCount > 0) {
                        Icon(
                            painter = painterResource(R.drawable.ic_undo),
                            contentDescription = "上一步",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(onClick = { redo() }, enabled = redoCount > 0) {
                        Icon(
                            painter = painterResource(R.drawable.ic_redo),
                            contentDescription = "下一步",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("背景颜色") },
                            onClick = {
                                menuOpen = false
                                paletteOpen = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("导出为 PDF") },
                            onClick = {
                                menuOpen = false
                                exportPdf()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除笔记") },
                            onClick = {
                                menuOpen = false
                                deleteOpen = true
                            },
                        )
                    }
                },
            )
        },
        bottomBar = {
            QuickBar(
                boldActive = boldActive,
                italicActive = italicActive,
                underlineActive = underlineActive,
                onBold = { toggleFormat(StyleKind.BOLD) },
                onItalic = { toggleFormat(StyleKind.ITALIC) },
                onUnderline = { toggleFormat(StyleKind.UNDERLINE) },
                onBullet = { toggleList(numbered = false) },
                onNumber = { toggleList(numbered = true) },
                attach = {
                    Box {
                        ToolIcon(R.drawable.ic_attach, "附件") { attachOpen = true }
                        DropdownMenu(expanded = attachOpen, onDismissRequest = { attachOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("图片") },
                                onClick = {
                                    attachOpen = false
                                    imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("文件") },
                                onClick = {
                                    attachOpen = false
                                    filePicker.launch(arrayOf("*/*"))
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(noteBackground(palette, dark)),
        ) {
            BasicTextField(
                value = title,
                onValueChange = { title = it.replace("\n", "") },
                singleLine = true,
                textStyle = NoteTitleStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                if (value.text.isEmpty()) {
                    Text(
                        text = "开始写…",
                        style = NoteBodyStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = { updated ->
                        val newSpans = remapSpans(spans, value.text, updated.text)
                        commit(
                            TextFieldValue(
                                toAnnotated(updated.text, newSpans),
                                updated.selection,
                                updated.composition,
                            ),
                            newSpans,
                            force = false,
                        )
                    },
                    textStyle = NoteBodyStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    attachments.forEach { attachment ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.clickable {
                                Files.open(
                                    context,
                                    viewModel.attachmentFile(noteId, attachment),
                                    attachment.mime,
                                )
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = attachment.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 150.dp),
                                )
                                IconButton(
                                    onClick = {
                                        viewModel.removeAttachment(currentNote(), attachment)
                                        attachments = attachments - attachment
                                    },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "移除附件",
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (paletteOpen) {
        PaletteDialog(
            selected = palette,
            darkTheme = dark,
            onSelect = { index ->
                palette = index
                viewModel.setPalette(currentNote(), index)
            },
            onDismiss = { paletteOpen = false },
        )
    }

    if (deleteOpen) {
        ConfirmDialog(
            title = "删除这条笔记？",
            text = "会移到回收站，30 天内可以恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                deleteOpen = false
                viewModel.deleteNote(noteId)
                viewModel.goBack()
            },
            onDismiss = { deleteOpen = false },
        )
    }
}

@Composable
private fun QuickBar(
    boldActive: Boolean,
    italicActive: Boolean,
    underlineActive: Boolean,
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onUnderline: () -> Unit,
    onBullet: () -> Unit,
    onNumber: () -> Unit,
    attach: @Composable () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            FormatChip("B", active = boldActive, weight = FontWeight.Bold, onClick = onBold)
            FormatChip("I", active = italicActive, weight = FontWeight.Medium, italic = true, onClick = onItalic)
            FormatChip("U", active = underlineActive, weight = FontWeight.Medium, underline = true, onClick = onUnderline)
            Spacer(Modifier.width(6.dp))
            ToolIcon(R.drawable.ic_bullet, "分点") { onBullet() }
            ToolIcon(R.drawable.ic_number, "编号") { onNumber() }
            Spacer(Modifier.weight(1f))
            attach()
        }
    }
}

@Composable
private fun FormatChip(
    label: String,
    active: Boolean,
    weight: FontWeight,
    italic: Boolean = false,
    underline: Boolean = false,
    onClick: () -> Unit,
) {
    val background by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
        label = "format-background-$label",
    )
    val foreground by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        label = "format-foreground-$label",
    )
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 16.sp,
                fontWeight = weight,
                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (underline) TextDecoration.Underline else null,
            ),
            color = foreground,
        )
    }
}

@Composable
private fun ToolIcon(iconRes: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(42.dp)) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
