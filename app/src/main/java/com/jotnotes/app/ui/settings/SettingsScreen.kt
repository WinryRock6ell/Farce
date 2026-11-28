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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotnotes.app.BuildConfig
import com.jotnotes.app.data.SettingsStore
import com.jotnotes.app.ui.AppViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: AppViewModel, snackbar: SnackbarHostState) {
    val settings = viewModel.settings
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val trashCount = notes.count { it.trashed }

    var themeOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }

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
            SettingRow(
                title = "外观",
                subtitle = when (settings.themeMode) {
                    SettingsStore.THEME_LIGHT -> "浅色"
                    SettingsStore.THEME_DARK -> "深色"
                    else -> "跟随系统"
                },
                onClick = { themeOpen = true },
            )
            SettingRow(
                title = "动态取色",
                subtitle = "Android 12 及以上跟随壁纸",
                trailing = {
                    Switch(
                        checked = settings.dynamicColor,
                        onCheckedChange = { settings.updateDynamicColor(it) },
                    )
                },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            SettingRow(
                title = "回收站",
                subtitle = if (trashCount > 0) "$trashCount 条，30 天后自动清理" else "空",
                onClick = { viewModel.openTrash() },
            )
            SettingRow(
                title = "关于",
                subtitle = "Farce ${BuildConfig.VERSION_NAME}",
                onClick = { aboutOpen = true },
            )
        }
    }

    if (themeOpen) {
        val options = listOf(
            SettingsStore.THEME_SYSTEM to "跟随系统",
            SettingsStore.THEME_LIGHT to "浅色",
            SettingsStore.THEME_DARK to "深色",
        )
        AlertDialog(
            onDismissRequest = { themeOpen = false },
            title = { Text("外观") },
            text = {
                Column {
                    options.forEach { (value, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    settings.updateThemeMode(value)
                                    themeOpen = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.themeMode == value,
                                onClick = {
                                    settings.updateThemeMode(value)
                                    themeOpen = false
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { themeOpen = false }) { Text("关闭") } },
        )
    }

    if (aboutOpen) {
        AlertDialog(
            onDismissRequest = { aboutOpen = false },
            title = { Text("Farce") },
            text = {
                Text(
                    text = "本地笔记，像 OneNote 一样排版，但不联网。\n\n" +
                        "· 笔记本 + 宫格笔记\n" +
                        "· 选中即可加粗 / 斜体 / 下划线\n" +
                        "· 附件与 PDF 导出\n" +
                        "· 数据保存在本机，可随时带走\n\n" +
                        "不申请网络权限。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton(onClick = { aboutOpen = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}
