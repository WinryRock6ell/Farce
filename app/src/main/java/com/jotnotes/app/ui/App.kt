package com.jotnotes.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.jotnotes.app.ui.editor.EditorScreen
import com.jotnotes.app.ui.home.HomeScreen
import com.jotnotes.app.ui.notebook.NotebookScreen
import com.jotnotes.app.ui.search.SearchScreen
import com.jotnotes.app.ui.settings.SettingsScreen
import com.jotnotes.app.ui.theme.JotTheme
import com.jotnotes.app.ui.theme.ThemeMode
import com.jotnotes.app.ui.trash.TrashScreen

@Composable
fun FarceApp(viewModel: AppViewModel) {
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

        BackHandler(enabled = viewModel.screen != Screen.Home) {
            viewModel.goBack()
        }

        when (val screen = viewModel.screen) {
            Screen.Home -> HomeScreen(viewModel, snackbar)
            is Screen.Notebook -> NotebookScreen(viewModel, screen.id, snackbar)
            is Screen.Editor -> EditorScreen(viewModel, screen.noteId, snackbar)
            Screen.Search -> SearchScreen(viewModel, snackbar)
            Screen.Trash -> TrashScreen(viewModel, snackbar)
            Screen.Settings -> SettingsScreen(viewModel, snackbar)
        }
    }
}
