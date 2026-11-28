package com.jotnotes.app.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.R
import com.jotnotes.app.data.Attachment
import com.jotnotes.app.data.Note
import com.jotnotes.app.data.NoteBlock
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.ConfirmDialog
import com.jotnotes.app.ui.components.PaletteDialog
import com.jotnotes.app.ui.theme.ThemeMode
import com.jotnotes.app.ui.theme.isDarkTheme
import com.jotnotes.app.ui.theme.noteBackground
import com.jotnotes.app.util.Files
import com.jotnotes.app.util.StyleKind
import com.jotnotes.app.util.highlightColor
import com.jotnotes.app.util.isActive
import com.jotnotes.app.util.isBlankListItem
import com.jotnotes.app.util.nextListMarker
import com.jotnotes.app.util.remapSpans
import com.jotnotes.app.util.splitSpans
import com.jotnotes.app.util.toggleHighlight
import com.jotnotes.app.util.toggleLineMarkers
import com.jotnotes.app.util.toggleStyle
import com.jotnotes.app.util.toAnnotated
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val UNDO_GROUP_MS = 700L
private const val UNDO_LIMIT = 80
private const val SAVE_DELAY_MS = 500L

private val TitleStyle = TextStyle(
    fontSize = 22.sp,
    lineHeight = 32.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.2.sp,
)

private fun bodyStyle(fontScale: Int): TextStyle {
    val size = when (fontScale) {
        0 -> 15.sp
        2 -> 20.sp
        else -> 17.sp
    }
    return TextStyle(
        fontSize = size,
        lineHeight = (size.value * 1.75f).sp,
        letterSpacing = 0.3.sp,
    )
}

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
    var blocks by remember(noteId) {
        val base = loaded.blocks.ifEmpty { listOf(newTextBlock()) }
        // Notes written before inline images kept pictures in the attachment list.
        val referenced = base.mapNotNull { it.imageId }.toSet()
        val orphans = loaded.attachments
            .filterNot { it.id in referenced }
            .map { NoteBlock(id = UUID.randomUUID().toString(), imageId = it.id) }
        mutableStateOf((base + orphans).ifEmpty { listOf(newTextBlock()) })
    }
    var attachments by remember(noteId) { mutableStateOf(loaded.attachments) }
    var palette by remember(noteId) { mutableStateOf(loaded.palette) }
    var fontScale by remember(noteId) { mutableStateOf(loaded.fontScale) }
    var activeBlockId by remember(noteId) { mutableStateOf<String?>(null) }
    var pendingFocus by remember(noteId) { mutableStateOf<String?>(null) }

    val selections = remember(noteId) { mutableStateMapOf<String, TextRange>() }
    val compositions = remember(noteId) { mutableStateMapOf<String, TextRange?>() }
    val focusRequesters = remember(noteId) { mutableMapOf<String, FocusRequester>() }

    val undoStack = remember(noteId) { ArrayDeque<List<NoteBlock>>() }
    val redoStack = remember(noteId) { ArrayDeque<List<NoteBlock>>() }
    var undoCount by remember(noteId) { mutableStateOf(0) }
    var redoCount by remember(noteId) { mutableStateOf(0) }
    var lastSnapshotAt by remember(noteId) { mutableStateOf(0L) }

    var menuOpen by remember { mutableStateOf(false) }
    var paletteOpen by remember { mutableStateOf(false) }
    var fontOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var attachOpen by remember { mutableStateOf(false) }
    var highlightOpen by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<NoteBlock?>(null) }

    fun currentNote(): Note = loaded.copy(
        title = title,
        blocks = blocks,
        attachments = attachments,
        palette = palette,
        fontScale = fontScale,
    )

    /**
     * Snapshots are compared against the last snapshot time, not the last keystroke,
     * otherwise one long typing burst would collapse into a single undo step.
     */
    fun edit(newBlocks: List<NoteBlock>, force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (force || now - lastSnapshotAt > UNDO_GROUP_MS) {
            undoStack.addLast(blocks)
            while (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
            undoCount = undoStack.size
            lastSnapshotAt = now
        }
        if (redoStack.isNotEmpty()) {
            redoStack.clear()
            redoCount = 0
        }
        blocks = newBlocks
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(blocks)
        blocks = previous
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastSnapshotAt = 0L
        activeBlockId = previous.lastOrNull { it.imageId == null }?.id
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(blocks)
        blocks = next
        undoCount = undoStack.size
        redoCount = redoStack.size
        lastSnapshotAt = 0L
        activeBlockId = next.lastOrNull { it.imageId == null }?.id
    }

    fun updateBlock(id: String, transform: (NoteBlock) -> NoteBlock, force: Boolean) {
        edit(blocks.map { if (it.id == id) transform(it) else it }, force)
    }

    fun onBlockTextChange(block: NoteBlock, newValue: TextFieldValue) {
        val oldText = block.text
        var text = newValue.text
        var selection = newValue.selection
        val composition = newValue.composition

        // Enter inside a list continues it with the next marker.
        if (text.length == oldText.length + 1 && selection.collapsed) {
            val cursor = selection.start
            if (cursor in 1..text.length && text[cursor - 1] == '\n') {
                val lineStart = text.lastIndexOf('\n', cursor - 2) + 1
                val line = text.substring(lineStart, cursor - 1)
                if (isBlankListItem(line)) {
                    val firstContent = lineStart + line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                    text = text.removeRange(firstContent, cursor - 1)
                    selection = TextRange(firstContent)
                } else {
                    val marker = nextListMarker(line)
                    if (marker != null) {
                        text = text.substring(0, cursor) + marker + text.substring(cursor)
                        selection = TextRange(cursor + marker.length)
                    }
                }
            }
        }

        val spans = remapSpans(block.spans, oldText, text)
        updateBlock(block.id, { it.copy(text = text, spans = spans) }, force = false)
        selections[block.id] = selection
        compositions[block.id] = composition
    }

    fun selectionOf(id: String): TextRange? = selections[id]?.takeIf { !it.collapsed }

    fun toggleFormat(kind: StyleKind) {
        val target = activeBlockId ?: return
        val block = blocks.firstOrNull { it.id == target } ?: return
        val selection = selectionOf(target) ?: return
        val updated = toggleStyle(block.spans, selection.min, selection.max, kind)
        updateBlock(target, { it.copy(spans = updated) }, force = true)
    }

    fun applyHighlight(index: Int) {
        val target = activeBlockId ?: return
        val block = blocks.firstOrNull { it.id == target } ?: return
        val selection = selectionOf(target) ?: return
        val updated = toggleHighlight(block.spans, selection.min, selection.max, index)
        updateBlock(target, { it.copy(spans = updated) }, force = true)
    }

    fun toggleList(numbered: Boolean) {
        val target = activeBlockId ?: return
        val block = blocks.firstOrNull { it.id == target } ?: return
        val selection = selections[target] ?: TextRange(block.text.length)
        val result = toggleLineMarkers(block.text, selection.min, selection.max, numbered)
        val updated = remapSpans(block.spans, block.text, result.text)
        updateBlock(target, { it.copy(text = result.text, spans = updated) }, force = true)
        selections[target] = TextRange(result.selectionStart, result.selectionEnd)
    }

    fun attach(attachment: Attachment) {
        val target = blocks.firstOrNull { it.id == activeBlockId } ?: blocks.lastOrNull { it.imageId == null }
        val marker = NoteBlock(id = UUID.randomUUID().toString(), imageId = attachment.id)
        val newBlocks = if (target == null) {
            listOf(NoteBlock(id = UUID.randomUUID().toString()), marker, newTextBlock())
        } else {
            val caret = (selections[target.id] ?: TextRange(target.text.length)).min
                .coerceIn(0, target.text.length)
            val (leftSpans, rightSpans) = splitSpans(target.spans, caret)
            buildList {
                blocks.forEach { block ->
                    if (block.id != target.id) {
                        add(block)
                    } else {
                        add(block.copy(text = block.text.substring(0, caret), spans = leftSpans))
                        add(marker)
                        add(NoteBlock(id = UUID.randomUUID().toString(), text = block.text.substring(caret), spans = rightSpans))
                    }
                }
            }
        }
        attachments = attachments + attachment
        edit(newBlocks, force = true)
        pendingFocus = newBlocks.lastOrNull { it.imageId == null && it.text.isEmpty() }?.id
    }

    fun removeImageBlock(block: NoteBlock) {
        val attachment = attachments.firstOrNull { it.id == block.imageId }
        val remaining = blocks.filterNot { it.id == block.id }.ifEmpty { listOf(newTextBlock()) }
        attachments = attachments.filterNot { it.id == block.imageId }
        if (attachment != null) viewModel.deleteAttachmentFile(noteId, attachment)
        edit(remaining, force = true)
    }

    fun addFromUri(uri: Uri) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty().ifEmpty { "图片-${System.currentTimeMillis()}" }
        val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null) {
            viewModel.notify("读取图片失败")
            return
        }
        viewModel.addAttachment(noteId, name, mime, bytes) { attachment -> attach(attachment) }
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

    LaunchedEffect(title, blocks, attachments, palette, fontScale) {
        if (title == loaded.title && blocks == loaded.blocks && attachments == loaded.attachments &&
            palette == loaded.palette && fontScale == loaded.fontScale
        ) {
            return@LaunchedEffect
        }
        delay(SAVE_DELAY_MS)
        viewModel.persist(currentNote().copy(updatedAt = System.currentTimeMillis()))
    }

    LaunchedEffect(pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        delay(120)
        runCatching { focusRequesters[target]?.requestFocus() }
        pendingFocus = null
    }

    DisposableEffect(noteId) {
        onDispose {
            val latest = viewModel.note(noteId)
            if (latest != null && !latest.trashed) {
                viewModel.persist(currentNote().copy(updatedAt = System.currentTimeMillis()))
            }
        }
    }

    val activeBlock = blocks.firstOrNull { it.id == activeBlockId && it.imageId == null }
    val activeSelection = activeBlockId?.let { selectionOf(it) }
    val selectedRange = activeSelection
    val boldActive = activeBlock != null && selectedRange != null &&
        isActive(activeBlock.spans, selectedRange.min, selectedRange.max, StyleKind.BOLD)
    val italicActive = activeBlock != null && selectedRange != null &&
        isActive(activeBlock.spans, selectedRange.min, selectedRange.max, StyleKind.ITALIC)
    val underlineActive = activeBlock != null && selectedRange != null &&
        isActive(activeBlock.spans, selectedRange.min, selectedRange.max, StyleKind.UNDERLINE)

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
                        Icon(painterResource(R.drawable.ic_undo), "上一步", Modifier.size(22.dp))
                    }
                    IconButton(onClick = { redo() }, enabled = redoCount > 0) {
                        Icon(painterResource(R.drawable.ic_redo), "下一步", Modifier.size(22.dp))
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("字号") },
                            onClick = {
                                menuOpen = false
                                fontOpen = true
                            },
                        )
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
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    FormatChip("B", active = boldActive, weight = FontWeight.Bold) { toggleFormat(StyleKind.BOLD) }
                    FormatChip("I", active = italicActive, weight = FontWeight.Medium, italic = true) {
                        toggleFormat(StyleKind.ITALIC)
                    }
                    FormatChip("U", active = underlineActive, weight = FontWeight.Medium, underline = true) {
                        toggleFormat(StyleKind.UNDERLINE)
                    }
                    Box {
                        ToolIcon(R.drawable.ic_highlight, "荧光标记") { highlightOpen = true }
                        DropdownMenu(expanded = highlightOpen, onDismissRequest = { highlightOpen = false }) {
                            (1..4).forEach { index ->
                                DropdownMenuItem(
                                    text = { Text(colorLabel(index)) },
                                    leadingIcon = {
                                        Box(
                                            Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(highlightColor(index)),
                                        )
                                    },
                                    onClick = {
                                        highlightOpen = false
                                        applyHighlight(index)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("清除标记") },
                                onClick = {
                                    highlightOpen = false
                                    applyHighlight(0)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    ToolIcon(R.drawable.ic_bullet, "分点") { toggleList(false) }
                    ToolIcon(R.drawable.ic_number, "编号") { toggleList(true) }
                    Spacer(Modifier.weight(1f))
                    Box {
                        ToolIcon(R.drawable.ic_attach, "插入图片") { attachOpen = true }
                        DropdownMenu(expanded = attachOpen, onDismissRequest = { attachOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("从相册插入图片") },
                                onClick = {
                                    attachOpen = false
                                    imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("插入文件") },
                                onClick = {
                                    attachOpen = false
                                    filePicker.launch(arrayOf("*/*"))
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(noteBackground(palette, dark))
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            BasicTextField(
                value = title,
                onValueChange = { title = it.replace("\n", "") },
                singleLine = true,
                textStyle = TitleStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )

            blocks.forEach { block ->
                if (block.imageId != null) {
                    val attachment = attachments.firstOrNull { it.id == block.imageId }
                    if (attachment != null) {
                        val file = viewModel.attachmentFile(noteId, attachment)
                        ImageBlock(
                            file = file,
                            onOpen = { Files.open(context, file, attachment.mime) },
                            onRemove = { pendingRemove = block },
                        )
                    }
                } else {
                    val selection = selections[block.id]
                        ?.let { TextRange(it.min.coerceIn(0, block.text.length), it.max.coerceIn(0, block.text.length)) }
                        ?: TextRange(block.text.length)
                    val value = TextFieldValue(
                        annotatedString = toAnnotated(block.text, block.spans),
                        selection = selection,
                        composition = compositions[block.id],
                    )
                    BasicTextField(
                        value = value,
                        onValueChange = { updated -> onBlockTextChange(block, updated) },
                        textStyle = bodyStyle(fontScale).copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 30.dp)
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                            .focusRequester(focusRequesters.getOrPut(block.id) { FocusRequester() })
                            .onFocusChanged { state ->
                                if (state.isFocused) activeBlockId = block.id
                            },
                    )
                }
            }
        }
    }

    if (fontOpen) {
        AlertDialog(
            onDismissRequest = { fontOpen = false },
            title = { Text("字号") },
            text = {
                Column {
                    listOf(0 to "小", 1 to "标准", 2 to "大").forEach { (value, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    fontScale = value
                                    fontOpen = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = bodyStyle(value),
                                color = if (fontScale == value) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { fontOpen = false }) { Text("关闭") } },
        )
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

    val removing = pendingRemove
    if (removing != null) {
        ConfirmDialog(
            title = "移除这张图片？",
            text = "图片会从笔记和存储中删除。",
            confirmText = "移除",
            destructive = true,
            onConfirm = {
                pendingRemove = null
                removeImageBlock(removing)
            },
            onDismiss = { pendingRemove = null },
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

private fun colorLabel(index: Int): String = when (index) {
    1 -> "黄色"
    2 -> "绿色"
    3 -> "蓝色"
    else -> "粉色"
}

private fun newTextBlock() = NoteBlock(id = UUID.randomUUID().toString())

@Composable
private fun ImageBlock(
    file: File,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = file.absolutePath) {
        value = withContext(Dispatchers.IO) { decodeImage(file) }
    }
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpen),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(28.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        ) {
            Icon(Icons.Filled.Close, contentDescription = "移除图片", modifier = Modifier.size(14.dp))
        }
    }
}

private fun decodeImage(file: File): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 1600) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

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
