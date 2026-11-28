package com.jotnotes.app.ui.history

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.data.NoteVersion
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.ConfirmDialog
import com.jotnotes.app.ui.components.EmptyState
import com.jotnotes.app.ui.components.MarkdownPreview
import com.jotnotes.app.util.formatDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: AppViewModel, noteId: String, snackbar: SnackbarHostState) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val note = notes.firstOrNull { it.id == noteId }

    var versions by remember(noteId) { mutableStateOf<List<NoteVersion>>(emptyList()) }
    var loading by remember(noteId) { mutableStateOf(true) }
    var preview by remember { mutableStateOf<NoteVersion?>(null) }
    var pendingRestore by remember { mutableStateOf<NoteVersion?>(null) }

    LaunchedEffect(noteId) {
        loading = true
        versions = viewModel.versions(noteId)
        loading = false
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("历史版本") },
                navigationIcon = {
                    IconButton(onClick = viewModel::goBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        when {
            loading -> Box(modifier = Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            versions.isEmpty() -> EmptyState(
                title = "还没有历史版本",
                subtitle = "笔记内容变化后，会自动保留旧版本（最多 15 份）",
                modifier = Modifier.padding(padding),
            )

            else -> LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    Text(
                        text = "点按条目预览，恢复前会先备份当前内容",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(versions, key = { it.savedAt }) { version ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { preview = version }
                            .padding(vertical = 12.dp),
                    ) {
                        Text(
                            text = formatDateTime(version.savedAt),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = version.note.snippet.ifEmpty { version.note.displayTitle },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }

    val previewing = preview
    if (previewing != null) {
        Dialog(onDismissRequest = { preview = null }) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = formatDateTime(previewing.savedAt),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Box(modifier = Modifier.weight(1f)) {
                        MarkdownPreview(
                            markdown = previewing.note.content.ifEmpty { "（空白）" },
                            resolveImage = { name -> viewModel.imageFile(noteId, name).takeIf { it.isFile } },
                        )
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { preview = null }) { Text("关闭") }
                        TextButton(
                            onClick = {
                                pendingRestore = previewing
                                preview = null
                            },
                        ) { Text("恢复到该版本") }
                    }
                }
            }
        }
    }

    val restoring = pendingRestore
    if (restoring != null) {
        ConfirmDialog(
            title = "恢复这个版本？",
            text = "「${note?.displayTitle ?: "当前笔记"}」的内容会变成 ${formatDateTime(restoring.savedAt)} 的版本，当前内容会先存成一个历史版本。",
            confirmText = "恢复",
            onConfirm = {
                pendingRestore = null
                viewModel.restoreVersion(noteId, restoring)
            },
            onDismiss = { pendingRestore = null },
        )
    }
}
