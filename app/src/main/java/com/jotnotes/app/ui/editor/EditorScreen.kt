package com.jotnotes.app.ui.editor

import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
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
        mutableStateOf(TextFieldValue(toAnnotated(loaded.text, loaded.spans), TextRange(0)))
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
        topBar = {
            TopAppBar(
                title = { Text(notebookName.ifEmpty { "笔记" }) },
                navigationIcon = {
                    IconButton(onClick = { viewModel.goBack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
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
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(top = padding.calculateTopPadding())
                .fillMaxSize()
                .background(noteBackground(palette, dark))
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            BasicTextField(
                value = title,
                onValueChange = { title = it.replace("\n", "") },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                if (value.text.isEmpty()) {
                    Text(
                        text = "开始写…",
                        style = MaterialTheme.typography.bodyLarge,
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
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    attachments.forEach { attachment ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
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

            QuickBar(
                canUndo = undoCount > 0,
                canRedo = redoCount > 0,
                boldActive = boldActive,
                italicActive = italicActive,
                underlineActive = underlineActive,
                onUndo = { undo() },
                onRedo = { redo() },
                onBold = { toggleFormat(StyleKind.BOLD) },
                onItalic = { toggleFormat(StyleKind.ITALIC) },
                onUnderline = { toggleFormat(StyleKind.UNDERLINE) },
                onBullet = { toggleList(numbered = false) },
                onNumber = { toggleList(numbered = true) },
            ) {
                Box {
                    BarButton("附件", onClick = { attachOpen = true })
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
    canUndo: Boolean,
    canRedo: Boolean,
    boldActive: Boolean,
    italicActive: Boolean,
    underlineActive: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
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
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarButton("上一步", enabled = canUndo, onClick = onUndo)
            BarButton("下一步", enabled = canRedo, onClick = onRedo)
            BarButton("B", weight = FontWeight.Bold, active = boldActive, onClick = onBold)
            BarButton("I", italic = true, active = italicActive, onClick = onItalic)
            BarButton("U", underline = true, active = underlineActive, onClick = onUnderline)
            BarButton("•", onClick = onBullet)
            BarButton("1.", onClick = onNumber)
            attach()
        }
    }
}

@Composable
private fun BarButton(
    label: String,
    enabled: Boolean = true,
    active: Boolean = false,
    weight: FontWeight = FontWeight.Normal,
    italic: Boolean = false,
    underline: Boolean = false,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        ),
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = weight,
                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (underline) TextDecoration.Underline else null,
            ),
        )
    }
}
