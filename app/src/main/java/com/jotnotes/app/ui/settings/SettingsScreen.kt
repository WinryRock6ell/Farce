package com.jotnotes.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.data.SettingsStore
import com.jotnotes.app.ui.AppViewModel
import com.jotnotes.app.ui.components.SettingsRow
import com.jotnotes.app.util.Export

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: AppViewModel, snackbar: SnackbarHostState) {
    val settings = viewModel.settings
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val trashCount = notes.count { it.trashed }
    val context = LocalContext.current

    var showTheme by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    fun exportAll() {
        if (exporting) return
        exporting = true
        viewModel.createBackup { file ->
            exporting = false
            Export.shareFile(context, file, "application/zip")
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = viewModel::goBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            SettingsRow(
                title = "外观",
                subtitle = when (settings.themeMode) {
                    SettingsStore.THEME_LIGHT -> "浅色"
                    SettingsStore.THEME_DARK -> "深色"
                    else -> "跟随系统"
                },
                onClick = { showTheme = true },
            )
            SettingsRow(
                title = "动态取色",
                subtitle = "使用系统壁纸配色（Android 12 及以上）",
                trailing = {
                    Switch(
                        checked = settings.dynamicColor,
                        onCheckedChange = { settings.updateDynamicColor(it) },
                    )
                },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            SettingsRow(
                title = "回收站",
                subtitle = if (trashCount > 0) "$trashCount 条笔记，30 天后自动清理" else "空",
                onClick = { viewModel.openTrash() },
            )
            SettingsRow(
                title = "导出全部笔记",
                subtitle = if (exporting) "正在打包…" else "导出为 ZIP（含 Markdown 与图片）",
                onClick = { exportAll() },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            SettingsRow(
                title = "数据保存在本机",
                subtitle = "不联网、不上传，可随时导出带走",
            )
            SettingsRow(
                title = "关于",
                subtitle = "版本 1.0",
                onClick = { showAbout = true },
            )
        }
    }

    if (showTheme) {
        val options = listOf(
            SettingsStore.THEME_SYSTEM to "跟随系统",
            SettingsStore.THEME_LIGHT to "浅色",
            SettingsStore.THEME_DARK to "深色",
        )
        AlertDialog(
            onDismissRequest = { showTheme = false },
            title = { Text("外观") },
            text = {
                Column {
                    options.forEach { (value, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    settings.updateThemeMode(value)
                                    showTheme = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.themeMode == value,
                                onClick = {
                                    settings.updateThemeMode(value)
                                    showTheme = false
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(text = label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTheme = false }) { Text("关闭") }
            },
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("简记") },
            text = {
                Text(
                    text = "一个很轻的本地笔记应用。\n\n" +
                        "· 自动保存，无需手动存盘\n" +
                        "· Markdown 编辑与预览\n" +
                        "· 全文搜索、标签、置顶与收藏\n" +
                        "· 回收站与历史版本，误删可恢复\n" +
                        "· 单篇 / 全部导出，数据随时带走\n\n" +
                        "不申请网络权限，笔记只存在这台设备上。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text("关闭") }
            },
        )
    }
}
