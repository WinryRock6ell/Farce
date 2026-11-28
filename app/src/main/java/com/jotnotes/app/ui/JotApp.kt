package com.jotnotes.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.jotnotes.app.ui.editor.EditorScreen
import com.jotnotes.app.ui.history.HistoryScreen
import com.jotnotes.app.ui.list.NotesScreen
import com.jotnotes.app.ui.search.SearchScreen
import com.jotnotes.app.ui.settings.SettingsScreen
import com.jotnotes.app.ui.theme.JotTheme
import com.jotnotes.app.ui.theme.ThemeMode
import com.jotnotes.app.ui.todos.TodosScreen
import com.jotnotes.app.ui.trash.TrashScreen

@Composable
fun JotApp(viewModel: AppViewModel) {
    val settings = viewModel.settings
    val mode = ThemeMode.fromInt(settings.themeMode)

    JotTheme(mode = mode, dynamicColor = settings.dynamicColor) {
        val snackbar = remember { SnackbarHostState() }

        LaunchedEffect(viewModel) {
            viewModel.messages.collect { message ->
                val result = snackbar.showSnackbar(
                    message = message.text,
                    actionLabel = message.actionLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    message.onAction?.invoke()
                }
            }
        }

        BackHandler(enabled = viewModel.screen != Screen.Notes) {
            viewModel.goBack()
        }

        when (val screen = viewModel.screen) {
            Screen.Notes -> NotesScreen(viewModel, snackbar)
            Screen.Search -> SearchScreen(viewModel, snackbar)
            Screen.Todos -> TodosScreen(viewModel, snackbar)
            Screen.Settings -> SettingsScreen(viewModel, snackbar)
            Screen.Trash -> TrashScreen(viewModel, snackbar)
            is Screen.Editor -> EditorScreen(viewModel, screen.noteId, snackbar)
            is Screen.History -> HistoryScreen(viewModel, screen.noteId, snackbar)
        }
    }
}
