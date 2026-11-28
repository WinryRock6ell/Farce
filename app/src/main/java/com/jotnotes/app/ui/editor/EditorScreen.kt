package com.jotnotes.app.ui.editor

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.MarkdownPreview
import com.jotnotes.app.ui.components.TagEditorDialog
import com.jotnotes.app.util.Export
import com.jotnotes.app.util.toggleTodoLine
import kotlinx.coroutines.delay

private const val UNDO_GROUP_MS = 800L
private const val UNDO_LIMIT = 60

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(viewModel: AppViewModel, noteId: String, snackbar: SnackbarHostState) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val note = notes.firstOrNull { it.id == noteId }
    val context = LocalContext.current

    var title by rememberSaveable(noteId) { mutableStateOf(note?.title.orEmpty()) }
    var body by rememberSaveable(noteId, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(note?.content.orEmpty()))
    }
    var initialized by rememberSaveable(noteId) { mutableStateOf(note != null) }
    var preview by rememberSaveable(noteId) { mutableStateOf(false) }
    var showTags by rememberSaveable(noteId) { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    val undoStack = remember(noteId) { ArrayDeque<TextFieldValue>() }
    val redoStack = remember(noteId) { ArrayDeque<TextFieldValue>() }
    var undoCount by remember(noteId) { mutableStateOf(0) }
    var redoCount by remember(noteId) { mutableStateOf(0) }
    var lastEditAt by remember(noteId) { mutableStateOf(0L) }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(note) {
        val loaded = note
        if (!initialized && loaded != null) {
            title = loaded.title
            body = TextFieldValue(loaded.content)
            initialized = true
        }
    }

    // A brand new note should be ready to type in, without an extra tap.
    val isNewNote = note != null && note.createdAt == note.updatedAt
    LaunchedEffect(isNewNote) {
        if (isNewNote) {
            delay(180)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }

    val latestTitle by rememberUpdatedState(title)
    val latestBody by rememberUpdatedState(body.text)
    LaunchedEffect(title, body.text) {
        if (!initialized || note == null) return@LaunchedEffect
        if (title == note.title && body.text == note.content) return@LaunchedEffect
        delay(450)
        viewModel.saveNote(noteId, title, body.text)
    }
    DisposableEffect(noteId) {
        onDispose {
            val current = viewModel.note(noteId)
            if (current != null && !current.trashed) {
                if (latestTitle.isBlank() && latestBody.isBlank()) {
                    viewModel.deleteIfEmpty(noteId)
                } else {
                    viewModel.saveNote(noteId, latestTitle, latestBody)
                }
            }
        }
    }

    fun applyEdit(newBody: TextFieldValue, forceSnapshot: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (forceSnapshot || now - lastEditAt > UNDO_GROUP_MS) {
            undoStack.addLast(body)
            while (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
            redoStack.clear()
            undoCount = undoStack.size
            redoCount = 0
            lastEditAt = now
        } else {
            lastEditAt = now
        }
        body = newBody
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(body)
        body = previous
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastEditAt = 0L
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(body)
        body = next
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastEditAt = 0L
    }

    fun replaceSelection(prefix: String, suffix: String) {
        val value = body
        val start = value.selection.min
        val end = value.selection.max
        val selected = value.text.substring(start, end)
        val newText = value.text.substring(0, start) + prefix + selected + suffix + value.text.substring(end)
        val cursor = (start + prefix.length + selected.length + suffix.length).coerceAtMost(newText.length)
        applyEdit(TextFieldValue(newText, TextRange(cursor)), forceSnapshot = true)
    }

    /** Prefixes every line touched by the selection. */
    fun prefixLines(marker: String) {
        val value = body
        val text = value.text
        val selectionStart = value.selection.min
        val selectionEnd = value.selection.max
        val firstLineStart = text.lastIndexOf('\n', selectionStart - 1) + 1
        val lastLineEnd = text.indexOf('\n', selectionEnd).let { if (it < 0) text.length else it }
        val block = text.substring(firstLineStart, lastLineEnd)
        val prefixed = block.split("\n").joinToString("\n") { line -> marker + line }
        val newText = text.substring(0, firstLineStart) + prefixed + text.substring(lastLineEnd)
        val delta = prefixed.length - block.length
        val newStart = firstLineStart + marker.length
        val newEnd = selectionEnd + delta
        applyEdit(
            TextFieldValue(newText, TextRange(newStart, newEnd.coerceIn(newStart, newText.length))),
            forceSnapshot = true,
        )
    }

    fun toggleTodoAt(line: Int) {
        val lines = body.text.split("\n").toMutableList()
        if (line !in lines.indices) return
        lines[line] = toggleTodoLine(lines[line]) ?: return
        val newText = lines.joinToString("\n")
        applyEdit(TextFieldValue(newText, body.selection), forceSnapshot = true)
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        val extension = when {
            mime.contains("png") -> "png"
            mime.contains("webp") -> "webp"
            mime.contains("gif") -> "gif"
            else -> "jpg"
        }
        val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null) {
            viewModel.notify("图片读取失败")
            return@rememberLauncherForActivityResult
        }
        viewModel.addImage(noteId, bytes, extension) { name ->
            val value = body
            val insertion = "![]($name)\n"
            val start = value.selection.min
            val newText = value.text.substring(0, start) + insertion + value.text.substring(start)
            applyEdit(
                TextFieldValue(newText, TextRange((start + insertion.length).coerceAtMost(newText.length))),
                forceSnapshot = true,
            )
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) {
            val draft = note?.copy(title = title, content = body.text)
            if (draft != null) {
                val ok = Export.writeMarkdown(context, uri, draft)
                viewModel.notify(if (ok) "已导出" else "导出失败")
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(if (preview) "预览" else "编辑") },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.saveNote(noteId, title, body.text)
                            viewModel.goBack()
                        },
                    ) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = { preview = !preview }) {
                        Text(if (preview) "编辑" else "预览")
                    }
                    IconButton(onClick = { viewModel.toggleFavorite(noteId) }) {
                        val favorite = note?.favorite == true
                        Icon(
                            imageVector = if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = "收藏",
                            tint = if (favorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (note?.pinned == true) "取消置顶" else "置顶") },
                            onClick = {
                                showMenu = false
                                viewModel.togglePin(noteId)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("标签") },
                            onClick = {
                                showMenu = false
                                showTags = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("历史版本") },
                            onClick = {
                                showMenu = false
                                viewModel.openHistory(noteId)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("分享") },
                            onClick = {
                                showMenu = false
                                note?.copy(title = title, content = body.text)
                                    ?.let { Export.shareMarkdown(context, it) }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("导出为 Markdown") },
                            onClick = {
                                showMenu = false
                                viewModel.saveNote(noteId, title, body.text)
                                val name = note?.copy(title = title, content = body.text)?.displayTitle ?: "笔记"
                                exportLauncher.launch("$name.md")
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("删除") },
                            onClick = {
                                showMenu = false
                                viewModel.trash(listOf(noteId))
                                viewModel.goBack()
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding(),
        ) {
            if (preview) {
                MarkdownPreview(
                    markdown = body.text,
                    resolveImage = { name -> viewModel.imageFile(noteId, name).takeIf { it.isFile } },
                    modifier = Modifier.weight(1f),
                    onToggleTodo = { line -> toggleTodoAt(line) },
                )
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        if (title.isEmpty()) {
                            Text(
                                text = "标题",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it.replace("\n", "") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        if (body.text.isEmpty()) {
                            Text(
                                text = "开始写点什么…\n支持 # 标题、- 列表、- [ ] 待办、**加粗**",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                        BasicTextField(
                            value = body,
                            onValueChange = { applyEdit(it, forceSnapshot = false) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRequester(focusRequester),
                        )
                    }
                }
                EditorToolbar(
                    tagCount = note?.tags?.size ?: 0,
                    canUndo = undoCount > 0,
                    canRedo = redoCount > 0,
                    onUndo = { undo() },
                    onRedo = { redo() },
                    onHeading = { prefixLines("## ") },
                    onBold = { replaceSelection("**", "**") },
                    onItalic = { replaceSelection("*", "*") },
                    onBullet = { prefixLines("- ") },
                    onTodo = { prefixLines("- [ ] ") },
                    onQuote = { prefixLines("> ") },
                    onCode = { replaceSelection("`", "`") },
                    onImage = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onTags = { showTags = true },
                )
            }
        }
    }

    if (showTags) {
        TagEditorDialog(
            initial = note?.tags.orEmpty(),
            suggestions = notes.filterNot { it.trashed }.flatMap { it.tags }.distinct().sorted(),
            onDismiss = { showTags = false },
            onConfirm = { tags ->
                viewModel.updateTags(noteId, tags)
                showTags = false
            },
        )
    }
}

@Composable
private fun EditorToolbar(
    tagCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onHeading: () -> Unit,
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onBullet: () -> Unit,
    onTodo: () -> Unit,
    onQuote: () -> Unit,
    onCode: () -> Unit,
    onImage: () -> Unit,
    onTags: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolbarItem("撤销", FontWeight.Normal, onUndo, enabled = canUndo)
            ToolbarItem("重做", FontWeight.Normal, onRedo, enabled = canRedo)
            ToolbarItem("H", FontWeight.Bold, onHeading)
            ToolbarItem("B", FontWeight.Bold, onBold)
            ToolbarItem("I", FontWeight.Medium, onItalic, italic = true)
            ToolbarItem("•", FontWeight.Bold, onBullet)
            ToolbarItem("☑", FontWeight.Normal, onTodo)
            ToolbarItem("❝", FontWeight.Bold, onQuote)
            ToolbarItem("` `", FontWeight.Normal, onCode, monospace = true)
            ToolbarItem("图片", FontWeight.Normal, onImage)
            ToolbarItem(if (tagCount > 0) "标签 $tagCount" else "标签", FontWeight.Normal, onTags)
        }
    }
}

@Composable
private fun ToolbarItem(
    label: String,
    weight: FontWeight,
    onClick: () -> Unit,
    enabled: Boolean = true,
    italic: Boolean = false,
    monospace: Boolean = false,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = weight,
                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            ),
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            },
        )
    }
}
