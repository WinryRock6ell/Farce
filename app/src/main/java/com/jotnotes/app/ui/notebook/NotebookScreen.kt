package com.jotnotes.app.ui.notebook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.ConfirmDialog
import com.jotnotes.app.ui.components.EmptyState
import com.jotnotes.app.ui.components.NoteCard
import com.jotnotes.app.ui.components.PromptDialog
import com.jotnotes.app.ui.theme.ThemeMode
import com.jotnotes.app.ui.theme.isDarkTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookScreen(viewModel: AppViewModel, notebookId: String, snackbar: SnackbarHostState) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val notebooks by viewModel.notebooks.collectAsStateWithLifecycle()
    val notebook = notebooks.firstOrNull { it.id == notebookId }
    val dark = isDarkTheme(ThemeMode.fromInt(viewModel.settings.themeMode))

    val items = remember(notes, notebookId) {
        notes.filter { it.notebookId == notebookId && !it.trashed }.sortedByDescending { it.updatedAt }
    }

    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(notebook?.name ?: "笔记本") },
                navigationIcon = {
                    IconButton(onClick = viewModel::goBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("重命名") },
                            onClick = {
                                menuOpen = false
                                renaming = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除笔记本") },
                            onClick = {
                                menuOpen = false
                                confirmingDelete = true
                            },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.openEditor(viewModel.newNote(notebookId)) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("新建笔记") },
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            EmptyState(
                title = "这个笔记本还是空的",
                subtitle = "点右下角写第一条",
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.id }) { note ->
                    NoteCard(
                        note = note,
                        darkTheme = dark,
                        onClick = { viewModel.openEditor(note.id) },
                    )
                }
            }
        }
    }

    if (renaming) {
        PromptDialog(
            title = "重命名笔记本",
            initial = notebook?.name.orEmpty(),
            confirmText = "保存",
            onConfirm = { name ->
                viewModel.renameNotebook(notebookId, name)
                renaming = false
            },
            onDismiss = { renaming = false },
        )
    }

    if (confirmingDelete) {
        ConfirmDialog(
            title = "删除笔记本？",
            text = "其中的 ${items.size} 条笔记会一起删除，无法恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                confirmingDelete = false
                viewModel.deleteNotebook(notebookId)
            },
            onDismiss = { confirmingDelete = false },
        )
    }
}
