package com.jotnotes.app.ui.trash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.data.Note
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.ConfirmDialog
import com.jotnotes.app.ui.components.EmptyState
import com.jotnotes.app.util.daysLeftInTrash
import com.jotnotes.app.util.formatRelative

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(viewModel: AppViewModel, snackbar: SnackbarHostState) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val trashed = remember(notes) { notes.filter { it.trashed }.sortedByDescending { it.trashedAt } }

    var showEmptyConfirm by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Note?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("回收站") },
                navigationIcon = {
                    IconButton(onClick = viewModel::goBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (trashed.isNotEmpty()) {
                        TextButton(onClick = { showEmptyConfirm = true }) { Text("清空") }
                    }
                },
            )
        },
    ) { padding ->
        if (trashed.isEmpty()) {
            EmptyState(
                title = "回收站是空的",
                subtitle = "删除的笔记会在这里保留 30 天",
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        text = "超过 30 天会自动清理",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                    )
                }
                items(trashed, key = { it.id }) { note ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = note.displayTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "删除于 ${formatRelative(note.trashedAt)} · 还剩 ${daysLeftInTrash(note.trashedAt)} 天",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { viewModel.restore(listOf(note.id)) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "恢复")
                            }
                            IconButton(onClick = { pendingDelete = note }) {
                                Icon(Icons.Filled.Delete, contentDescription = "彻底删除")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        ConfirmDialog(
            title = "清空回收站？",
            text = "其中 ${trashed.size} 条笔记将被永久删除，无法恢复。",
            confirmText = "清空",
            destructive = true,
            onConfirm = {
                showEmptyConfirm = false
                viewModel.emptyTrash()
            },
            onDismiss = { showEmptyConfirm = false },
        )
    }

    val toDelete = pendingDelete
    if (toDelete != null) {
        ConfirmDialog(
            title = "彻底删除？",
            text = "「${toDelete.displayTitle}」将被永久删除，无法恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                pendingDelete = null
                viewModel.deleteForever(toDelete.id)
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
