package dev.follow.music.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.platform.exportLogToDownloads
import dev.follow.music.core.formatRelativeTime
import dev.follow.music.data.WebDavConfig
import dev.follow.music.platform.StorageUsage
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionDivider
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.components.TextPromptDialog
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.StorageState
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.state.SyncState

/**
 * 设置页：缓存、文件位置、日志与播放数据。
 *
 * 版面按「分组卡片 + 标准条目」组织：每组一张卡片，组内条目同构，
 * 条目之间用缩进分隔线切开，不再是一堆各自带背景的小卡片。
 * 只暴露能被用户理解的三个动作——看占用、清缓存、看日志；
 * 路径直接给出绝对地址并可一键复制，方便用文件管理器核对。
 */
@Composable
fun SettingsScreen(
    state: FollowAppState,
    storage: StorageState,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { state.refreshStorage() }

    val clipboard = LocalClipboardManager.current
    var confirmClearLibrary by remember { mutableStateOf(false) }
    var logVisible by remember { mutableStateOf(false) }
    var copiedPath by remember { mutableStateOf<String?>(null) }
    var webDavField by remember { mutableStateOf<WebDavField?>(null) }

    val topBar = rememberFollowTopBarState()

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "设置",
            state = topBar,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
    var exportedPath by remember { mutableStateOf<String?>(null) }
    var exportFailed by remember { mutableStateOf(false) }
                .nestedScroll(topBar.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = LocalBottomBarsInset.current + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                FollowSectionCaption(
                    text = "缓存、日志与播放数据都在应用私有目录里",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item { StorageGroup(storage = storage, onClearAll = { state.clearMediaCaches() }, onClearImages = { state.clearImageCache() }) }

            item {
                ListSection("文件位置") {
                    PathItem(
                        title = "应用数据目录",
                        path = storage.rootPath,
                        icon = Icons.Rounded.Folder,
                        onCopy = {
                            clipboard.setText(AnnotatedString(storage.rootPath))
                            copiedPath = storage.rootPath
                        },
                    )
                    ListSectionDivider()
                    PathItem(
                        title = "运行日志",
                        path = storage.logPath,
                        icon = Icons.Rounded.Description,
                        onCopy = {
                            clipboard.setText(AnnotatedString(storage.logPath))
                            copiedPath = storage.logPath
                        },
                    )
                }
            }

            item {
                ListSection("运行日志") {
                    ListSectionItem(
                        title = "查看日志",
                        detail = "最近一次运行到最后的关键节点",
                        icon = Icons.Rounded.Description,
                        onClick = { logVisible = true },
                    )
                    ListSectionDivider()
                    ListSectionItem(
                        title = "清空日志",
                        icon = Icons.Rounded.Build,
                        onClick = { state.clearLogs() },
                    )
                }
            }

            item {
                ListSection("播放与数据") {
                    ListSectionItem(
                        title = "清空续播位置",
                        detail = "下次播放每首歌都从头开始",
                        icon = Icons.Rounded.RestartAlt,
                        onClick = { state.clearPlaybackProgress() },
                    )
                    ListSectionItem(
                        title = "导出日志到下载目录",
                        detail = "导出成 follow-log.txt，文件管理器和电脑都能读",
                        icon = Icons.Rounded.SaveAlt,
                        divider = true,
                        onClick = {
                            exportedPath = exportLogToDownloads("follow-log.txt", state.readLog())
                            exportFailed = exportedPath == null
                        },
                    )
                    ListSectionItem(
                        title = "清空曲库与歌单",
                        detail = "只删应用内的数据，不影响哔哩哔哩上的内容",
                        icon = Icons.Rounded.DeleteSweep,
                        destructive = true,
                        onClick = { confirmClearLibrary = true },
                    )
                }
            }

            item {
                AppearanceGroup(
                    appearance = state.appearance,
                    onSelectSource = { state.selectColorSource(it) },
                    onSelectPreset = { state.selectPreset(it) },
                    onSelectBackdrop = { state.selectBackdrop(it) },
                )
            }

            item {
                WebDavGroup(
                    sync = state.sync,
                    onEdit = { target -> webDavField = target },
                    onTest = { state.testWebDavConnection() },
                    onSync = { state.syncWebDav() },
                )
            }

            item {
                ListSection("关于") {
                    ListSectionItem(
                        title = "Follow 1.1.0",
                        detail = "仅供学习与技术研究使用。应用不提供、不托管、不分发任何音视频内容，" +
                            "播放内容由使用者自行指定，版权归各自权利人所有。",
                        icon = Icons.Rounded.Info,
                    )
                }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    if (confirmClearLibrary) {
        AlertDialog(
            onDismissRequest = { confirmClearLibrary = false },
            title = { Text("清空曲库？") },
            text = { Text("曲目、歌单、续播位置与歌词缓存都会被清除，操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearLibrary = false
                        state.clearLibrary()
                    },
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearLibrary = false }) { Text("取消") }
            },
        )
    }

    if (logVisible) {
        AlertDialog(
            onDismissRequest = { logVisible = false },
            title = { Text("运行日志") },
            text = {
                val content = state.readLog()
                Text(
                    text = content.ifBlank { "暂无日志" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = { logVisible = false }) { Text("关闭") }
            },
        )
    }

    webDavField?.let { target ->
        val config = state.sync.config
        TextPromptDialog(
            title = target.title,
            initialValue = target.read(config),
            label = target.title,
            placeholder = target.placeholder,
            keyboardType = if (target == WebDavField.Server) KeyboardType.Uri else KeyboardType.Text,
            obscure = target == WebDavField.Password,
            onConfirm = { value ->
                state.saveWebDavConfig(target.write(config, value))
            dismissButton = {
                TextButton(
                    onClick = {
                        // 日志要能拿出来：反馈问题时光靠肉眼看屏不方便。
                        clipboard.setText(AnnotatedString(state.readLog().ifBlank { "暂无日志" }))
                    },
                ) { Text("复制") }
            },
        )
    }

    exportedPath?.let { path ->
        AlertDialog(
            onDismissRequest = { exportedPath = null },
            title = { Text("日志已导出") },
            text = { Text("位置：$path\n在该目录里打开 follow-log.txt 即可查看或转发。") },
            confirmButton = {
                TextButton(onClick = { exportedPath = null }) { Text("好") }
            },
        )
    }

    if (exportFailed) {
        AlertDialog(
            onDismissRequest = { exportFailed = false },
            title = { Text("导出失败") },
            text = { Text("系统不允许写入下载目录，改用「查看日志」里的「复制」把内容贴出来。") },
            confirmButton = {
                TextButton(onClick = { exportFailed = false }) { Text("好") }
            },
                webDavField = null
            },
            onDismiss = { webDavField = null },
        )
    }

    copiedPath?.let { path ->
        AlertDialog(
            onDismissRequest = { copiedPath = null },
            title = { Text("路径已复制") },
            text = {
                Text(
                    text = path,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = { copiedPath = null }) { Text("好") }
            },
        )
    }
}

/** 存储占用分组：四条数字 + 一行清理动作。 */
@Composable
private fun StorageGroup(
    storage: StorageState,
    onClearAll: () -> Unit,
    onClearImages: () -> Unit,
) {
    ListSection("存储占用") {
        storage.usages.forEachIndexed { index, usage ->
            if (index > 0) ListSectionDivider()
            UsageItem(usage = usage)
        }

        storage.message?.let { message ->
            ListSectionDivider()
            ListSectionContent {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        ListSectionDivider()
        ListSectionContent {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(onClick = onClearAll, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("清理歌词与封面", maxLines = 1)
                }
                OutlinedButton(onClick = onClearImages, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("只清封面", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun UsageItem(usage: StorageUsage) {
    ListSectionItem(
        title = usage.label,
        detail = usage.detail.takeIf { it.isNotBlank() },
        trailing = { ListSectionValue(formatBytes(usage.bytes)) },
    )
}

/** 路径条目：路径本身用等宽字体，右侧给一个复制入口。 */
@Composable
private fun PathItem(
    title: String,
    path: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onCopy: () -> Unit,
) {
    ListSectionItem(
        title = title,
        detail = path.ifBlank { "—" },
        monospaceDetail = true,
        icon = icon,
        trailing = {
            IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "复制路径",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/**
 * 外观分组。
 *
 * 配色来源三选一，预制方案只在选了「预制」时才需要点；
 * 背景样式留了动态流体的口子，现在两档都用同一套静态模糊。
 */
@Composable
private fun AppearanceGroup(
    appearance: AppearanceSettings,
    onSelectSource: (ColorSource) -> Unit,
    onSelectPreset: (PresetPalette) -> Unit,
    onSelectBackdrop: (BackdropStyle) -> Unit,
) {
    ListSection("外观") {
        ColorSource.entries.forEachIndexed { index, source ->
            ListSectionItem(
                title = source.label,
                detail = source.detail,
                icon = when (source) {
                    ColorSource.Artwork -> Icons.Rounded.Palette
                    ColorSource.System -> Icons.Rounded.ColorLens
                    ColorSource.Preset -> Icons.Rounded.Style
                },
                trailing = { SelectedMark(selected = appearance.colorSource == source) },
                onClick = { onSelectSource(source) },
            )
            if (index < ColorSource.entries.lastIndex) {
                ListSectionDivider()
            }
        }

        ListSectionDivider()

        ListSectionContent {
            Text(
                text = "预制调色板",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PresetPalette.entries.forEach { preset ->
                    PaletteSwatch(
                        preset = preset,
                        selected = appearance.colorSource == ColorSource.Preset && appearance.preset == preset,
                        onClick = { onSelectPreset(preset) },
                    )
                }
            }
        }

        ListSectionDivider()

        BackdropStyle.entries.forEachIndexed { index, style ->
            ListSectionItem(
                title = style.label,
                detail = style.detail,
                icon = Icons.Rounded.BlurOn,
                trailing = { SelectedMark(selected = appearance.backdrop == style) },
                onClick = { onSelectBackdrop(style) },
            )
            if (index < BackdropStyle.entries.lastIndex) {
                ListSectionDivider()
            }
        }
    }
}

/** 选中标记：单选组里统一的勾。 */
@Composable
private fun SelectedMark(selected: Boolean) {
    Icon(
        imageVector = Icons.Rounded.Check,
        contentDescription = null,
        tint = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        modifier = Modifier.size(18.dp),
    )
}

/** 一套预制方案的色点，选中时外面加一圈描边。 */
@Composable
private fun PaletteSwatch(preset: PresetPalette, selected: Boolean, onClick: () -> Unit) {
    val color = Color(preset.seedArgb)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (selected) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

/** WebDAV 配置里可以就地编辑的字段。 */
private enum class WebDavField(val title: String, val placeholder: String) {
    Server("服务器地址", "https://dav.example.com/dav"),
    User("用户名", "留空表示匿名访问"),
    Password("密码", "留空表示匿名访问"),
    ;

    fun read(config: WebDavConfig): String = when (this) {
        Server -> config.baseUrl
        User -> config.userName
        Password -> config.password
    }

    fun write(config: WebDavConfig, value: String): WebDavConfig = when (this) {
        Server -> config.copy(baseUrl = value)
        User -> config.copy(userName = value)
        Password -> config.copy(password = value)
    }
}

/**
 * WebDAV 同步分组。
 *
 * 只暴露四件事：改地址、改凭据、测连接、立即同步；
 * 同步方向固定为「拉取 → 合并 → 写回」，不提供单向上传，避免出现两套行为。
 */
@Composable
private fun WebDavGroup(
    sync: SyncState,
    onEdit: (WebDavField) -> Unit,
    onTest: () -> Unit,
    onSync: () -> Unit,
) {
    val config = sync.config
    val lastSynced = config.lastSyncedAtMs
    val lastSyncedText = if (lastSynced > 0L) {
        formatRelativeTime(lastSynced, kotlin.time.Clock.System.now().toEpochMilliseconds())
    } else {
        "从未同步"
    }

    ListSection("WebDAV 同步") {
        ListSectionItem(
            title = "服务器地址",
            detail = config.normalizedUrl.ifBlank { "未设置" },
            monospaceDetail = true,
            icon = Icons.Rounded.Dns,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.Server) },
        )
        ListSectionDivider()
        ListSectionItem(
            title = "用户名",
            detail = config.userName.ifBlank { "匿名访问" },
            icon = Icons.Rounded.Person,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.User) },
        )
        ListSectionDivider()
        ListSectionItem(
            title = "密码",
            detail = if (config.password.isBlank()) "未设置" else "已保存",
            icon = Icons.Rounded.Lock,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.Password) },
        )
        ListSectionDivider()
        ListSectionItem(
            title = "测试连接",
            detail = "验证地址与凭据是否可用",
            icon = Icons.Rounded.CloudSync,
            trailing = {
                if (sync.testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    ListSectionValue("测试")
                }
            },
            onClick = onTest,
        )
        ListSectionDivider()
        ListSectionContent {
            Text(
                text = "密码以明文存在应用私有目录，只有本应用可读；设备被 root 时可能被读取。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ListSectionDivider()
        ListSectionItem(
            title = "立即同步",
            detail = "歌单与收听统计双向合并，合并结果写回远端",
            icon = Icons.Rounded.Sync,
            trailing = {
                ListSectionValue(if (sync.syncing) "同步中…" else lastSyncedText)
            },
            onClick = onSync,
        )
    }
}
