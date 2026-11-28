package com.jotnotes.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.EmptyState
import com.jotnotes.app.ui.components.NoteCard
import com.jotnotes.app.ui.components.NotebookCard
import com.jotnotes.app.ui.components.PromptDialog
import com.jotnotes.app.ui.components.SectionTitle
import com.jotnotes.app.ui.theme.ThemeMode
import com.jotnotes.app.ui.theme.isDarkTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: AppViewModel, snackbar: SnackbarHostState) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val notebooks by viewModel.notebooks.collectAsStateWithLifecycle()
    val dark = isDarkTheme(ThemeMode.fromInt(viewModel.settings.themeMode))

    var showNewNotebook by remember { mutableStateOf(false) }

    val recents = remember(notes) {
        notes.filterNot { it.trashed }.sortedByDescending { it.updatedAt }.take(8)
    }
    val counts = remember(notes) {
        notes.filterNot { it.trashed }.groupingBy { it.notebookId }.eachCount()
    }
    val rows = remember(notebooks) { notebooks.chunked(2) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 24.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Farce",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = viewModel::openSearch) {
                    Icon(Icons.Filled.Search, contentDescription = "搜索")
                }
                IconButton(onClick = viewModel::openSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "设置")
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.openEditor(viewModel.newNote(null)) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("新建笔记") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (recents.isNotEmpty()) {
                item {
                    Column {
                        SectionTitle("最近访问")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(recents, key = { it.id }) { note ->
                                NoteCard(
                                    note = note,
                                    darkTheme = dark,
                                    onClick = { viewModel.openEditor(note.id) },
                                    modifier = Modifier.width(184.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("笔记本", modifier = Modifier.weight(1f))
                    TextButton(onClick = { showNewNotebook = true }) { Text("新建") }
                }
            }

            if (rows.isEmpty()) {
                item {
                    EmptyState(
                        title = "还没有笔记本",
                        subtitle = "点「新建」创建第一个",
                    )
                }
            } else {
                items(rows.size) { index ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rows[index].forEach { notebook ->
                            NotebookCard(
                                notebook = notebook,
                                count = counts[notebook.id] ?: 0,
                                darkTheme = dark,
                                onClick = { viewModel.openNotebook(notebook.id) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rows[index].size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (showNewNotebook) {
        PromptDialog(
            title = "新建笔记本",
            placeholder = "名称，例如 工作",
            confirmText = "创建",
            onConfirm = { name ->
                viewModel.newNotebook(name)
                showNewNotebook = false
            },
            onDismiss = { showNewNotebook = false },
        )
    }
}
