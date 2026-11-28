package com.jotnotes.app.ui.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.data.Note
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.AddTagDialog
import com.jotnotes.app.ui.components.EmptyState
import com.jotnotes.app.ui.components.NoteCard
import com.jotnotes.app.ui.components.SectionHeader

private enum class ListFilter(val key: String, val label: String) {
    ALL("all", "全部"),
    PINNED("pinned", "置顶"),
    FAVORITE("favorite", "收藏"),
    ARCHIVED("archived", "归档"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(viewModel: AppViewModel, snackbar: SnackbarHostState) {
    val allNotes by viewModel.notes.collectAsStateWithLifecycle()

    var filterKey by rememberSaveable { mutableStateOf(ListFilter.ALL.key) }
    var selectedTag by rememberSaveable { mutableStateOf("") }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showTagDialog by remember { mutableStateOf(false) }

    val filter = ListFilter.entries.firstOrNull { it.key == filterKey } ?: ListFilter.ALL
    val active = remember(allNotes) { allNotes.filterNot { it.trashed } }
    val tags = remember(active) {
        active.filterNot { it.archived }.flatMap { it.tags }.distinct().sorted()
    }

    val visible = remember(active, filter, selectedTag) {
        active.filter { note ->
            val matchesFilter = when (filter) {
                ListFilter.ALL -> !note.archived
                ListFilter.ARCHIVED -> note.archived
                ListFilter.PINNED -> !note.archived && note.pinned
                ListFilter.FAVORITE -> !note.archived && note.favorite
            }
            matchesFilter && (selectedTag.isEmpty() || note.tags.contains(selectedTag))
        }
    }
    val pinned = visible.filter { it.pinned }
    val others = visible.filterNot { it.pinned }

    val selecting = selection.isNotEmpty()
    val selectedIds = selection.toList()
    val allArchived = selecting && selectedIds.all { id ->
        active.firstOrNull { it.id == id }?.archived == true
    }

    BackHandler(enabled = selecting) { selection = emptySet() }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    val noteRow: @Composable (Note) -> Unit = { note ->
        NoteCard(
            note = note,
            selected = note.id in selection,
            selecting = selecting,
            onClick = {
                if (selecting) {
                    selection = if (note.id in selection) selection - note.id else selection + note.id
                } else {
                    viewModel.openNote(note.id)
                }
            },
            onLongClick = {
                selection = if (selection.isEmpty()) setOf(note.id) else selection + note.id
            },
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("已选 ${selection.size} 项") },
                    navigationIcon = {
                        IconButton(onClick = { selection = emptySet() }) {
                            Icon(Icons.Filled.Close, contentDescription = "取消选择")
                        }
                    },
                    actions = {
                        TextButton(onClick = { showTagDialog = true }) { Text("标签") }
                        TextButton(
                            onClick = {
                                viewModel.setArchived(selectedIds, !allArchived)
                                selection = emptySet()
                            },
                        ) { Text(if (allArchived) "取消归档" else "归档") }
                        IconButton(
                            onClick = {
                                viewModel.trash(selectedIds)
                                selection = emptySet()
                            },
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除")
                        }
                    },
                )
            } else {
                LargeTopAppBar(
                    title = { Text("简记") },
                    actions = {
                        IconButton(onClick = viewModel::openTodos) {
                            Icon(Icons.AutoMirrored.Filled.List, contentDescription = "待办")
                        }
                        IconButton(onClick = viewModel::openSearch) {
                            Icon(Icons.Filled.Search, contentDescription = "搜索")
                        }
                        IconButton(onClick = viewModel::openSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = "设置")
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        floatingActionButton = {
            if (!selecting) {
                ExtendedFloatingActionButton(
                    onClick = viewModel::newNote,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("新建") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(ListFilter.entries) { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filterKey = item.key },
                        label = { Text(item.label) },
                    )
                }
                items(tags) { tag ->
                    FilterChip(
                        selected = selectedTag == tag,
                        onClick = { selectedTag = if (selectedTag == tag) "" else tag },
                        label = { Text("#$tag") },
                    )
                }
                item {
                    Text(
                        text = "${visible.size} 条",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }

            if (visible.isEmpty()) {
                EmptyState(
                    title = when {
                        active.isEmpty() -> "还没有笔记"
                        filter == ListFilter.ARCHIVED -> "没有归档的笔记"
                        else -> "没有符合条件的笔记"
                    },
                    subtitle = when {
                        active.isEmpty() -> "点右下角「新建」开始记录"
                        filter == ListFilter.ARCHIVED -> "长按笔记可以批量归档"
                        else -> "换个筛选条件试试"
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (filter == ListFilter.ALL) {
                        if (pinned.isNotEmpty()) {
                            item { SectionHeader("置顶") }
                            items(pinned, key = { it.id }) { note -> noteRow(note) }
                            if (others.isNotEmpty()) {
                                item { SectionHeader("全部") }
                            }
                        }
                        items(others, key = { it.id }) { note -> noteRow(note) }
                    } else {
                        items(visible, key = { it.id }) { note -> noteRow(note) }
                    }
                }
            }
        }
    }

    if (showTagDialog) {
        AddTagDialog(
            suggestions = tags,
            onDismiss = { showTagDialog = false },
            onConfirm = { tag ->
                viewModel.addTag(selectedIds, tag)
                showTagDialog = false
                selection = emptySet()
            },
        )
    }
}
