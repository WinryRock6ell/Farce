package com.jotnotes.app.ui.search

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.data.Note
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.EmptyState
import com.jotnotes.app.ui.components.SectionHeader
import com.jotnotes.app.util.formatRelative
import com.jotnotes.app.util.highlightMatches
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(viewModel: AppViewModel, snackbar: SnackbarHostState) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(200)
        runCatching { focusRequester.requestFocus() }
    }

    // Filtering plus highlight spans run on the main thread; keep them off the
    // keystroke path when the list is large.
    LaunchedEffect(query) {
        delay(150)
        debouncedQuery = query
    }

    val active = remember(notes) { notes.filterNot { it.trashed } }
    val trimmed = debouncedQuery.trim()
    val results = remember(active, trimmed) {
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            active.filter { note ->
                note.title.contains(trimmed, ignoreCase = true) ||
                    note.content.contains(trimmed, ignoreCase = true) ||
                    note.tags.any { tag -> tag.contains(trimmed, ignoreCase = true) }
            }
        }
    }
    val recent = remember(active) { active.take(8) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = viewModel::goBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索标题、正文、标签") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                },
            )
        },
    ) { padding ->
        when {
            trimmed.isEmpty() && recent.isEmpty() -> EmptyState(
                title = "还没有笔记",
                subtitle = "回到列表新建一条吧",
                modifier = Modifier.padding(padding),
            )

            trimmed.isEmpty() -> LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            ) {
                item { SectionHeader("最近编辑") }
                items(recent, key = { it.id }) { note ->
                    ResultRow(note, query = "", onClick = { viewModel.openNote(note.id) })
                }
            }

            results.isEmpty() -> EmptyState(
                title = "没有找到结果",
                subtitle = "换一个更短的关键词试试",
                modifier = Modifier.padding(padding),
            )

            else -> LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            ) {
                item {
                    Text(
                        text = "${results.size} 条结果",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(results, key = { it.id }) { note ->
                    ResultRow(note, query = trimmed, onClick = { viewModel.openNote(note.id) })
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultRow(note: Note, query: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val highlight = SpanStyle(
        background = colors.primaryContainer,
        color = colors.onPrimaryContainer,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        Text(
            text = highlightMatches(note.displayTitle, query, highlight),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val snippet = note.snippet
        if (snippet.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = highlightMatches(snippet, query, highlight),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row {
            Text(
                text = formatRelative(note.updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            if (note.pinned) {
                Text(
                    text = " · 置顶",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary,
                )
            }
        }
    }
}
