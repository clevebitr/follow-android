package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.follow.music.platform.appBuildInfo
import dev.follow.music.core.formatDateTime
import dev.follow.music.platform.exportLogToDownloads
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionSubgroup
import dev.follow.music.ui.components.TextPromptDialog
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.link.LanLinkTopBarAction
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.saveWebDavConfig
import dev.follow.music.ui.state.setWebDavAllowInsecureHttp
import dev.follow.music.ui.state.testWebDavConnection
import dev.follow.music.ui.state.uploadWebDav
import dev.follow.music.ui.state.restoreWebDav
import dev.follow.music.ui.state.StorageState
import dev.follow.music.ui.state.PendingBackupRestore
import dev.follow.music.ui.state.createLocalBackup
import dev.follow.music.ui.state.pickLocalBackupRestore
import dev.follow.music.ui.state.confirmPendingBackupRestore
import dev.follow.music.ui.state.cancelPendingBackupRestore
import dev.follow.music.ui.state.reopenOnboarding
import dev.follow.music.ui.state.previewAppearance
import dev.follow.music.ui.state.commitAppearance
import dev.follow.music.ui.state.setPanelRhythmEnabled
import dev.follow.music.ui.state.setBackdropRhythmEnabled
import dev.follow.music.ui.state.selectColorSource
import dev.follow.music.ui.state.selectPreset
import dev.follow.music.ui.state.selectBackdrop
import dev.follow.music.ui.state.clearMediaCaches
import dev.follow.music.ui.state.clearImageCache
import dev.follow.music.ui.state.clearLogs
import dev.follow.music.ui.state.setLogEnabled
import dev.follow.music.ui.state.readLog
import dev.follow.music.ui.state.clearPlaybackProgress
import dev.follow.music.ui.state.clearLibrary
import dev.follow.music.ui.state.selectThemeMode

/** 播放与数据分组的帮助内容。 */
private val PlaybackDataHelp = HelpContent(
    title = "播放与数据说明",
    paragraphs = listOf(
        "清空续播位置：清除所有曲目「继续上次」的暂停点，曲目与歌单数据保留。",
        "清空曲库与歌单：只删除应用内的曲目、歌单与收听记录，不影响哔哩哔哩上的内容；操作不可撤销。",
        "缓存、日志与播放数据都存放在应用私有目录，应用卸载时会一并清除。",
    ),
)

/** 文件与日志分组的帮助内容。 */
private val FilesLogsHelp = HelpContent(
    title = "文件与日志说明",
    paragraphs = listOf(
        "记录运行日志：默认关闭，开启后才写入导入、解析、播放与网络请求的关键节点；关闭时已有日志仍可查看、复制与清空。",
        "应用数据目录与运行日志条目显示绝对地址，右侧按钮可复制路径。",
        "查看日志：搜索、筛选、复制、分享或导出运行日志，支持多选。",
        "导出日志到下载目录：导出为 follow-log.txt，文件管理器与电脑均可读取。",
        "清空日志：只清除运行日志文件，不影响曲库、设置与缓存。",
    ),
)

/** 关于分组的帮助内容。 */
private val AboutHelp = HelpContent(
    title = "关于说明",
    paragraphs = listOf(
        "新手引导：重新查看导入、播放、队列与设置的使用说明，不改变引导完成状态。",
        "仅供学习与技术研究使用。应用不提供、不托管、不分发任何音视频内容，播放内容由使用者自行指定，版权归各自权利人所有。",
    ),
)

/**
 * 设置页，包含外观、悬浮歌词、音频处理、播放与数据、存储、同步、备份、文件与日志等分组。
 *
 * 每组使用一张卡片，组内条目结构一致并用分隔线区分。
 * 说明文字按分组收在标题旁的帮助面板中；条目下只保留数值、路径与当前状态。
 */
@Composable
fun SettingsScreen(
    state: FollowAppState,
    storage: StorageState,
    modifier: Modifier = Modifier,
) {
    // 存储统计在切到设置页时由 `App` 统一刷新，这里不再重复触发。

    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var confirmClearLibrary by remember { mutableStateOf(false) }
    var logVisible by remember { mutableStateOf(false) }
    var copiedPath by remember { mutableStateOf<String?>(null) }
    var webDavField by remember { mutableStateOf<WebDavField?>(null) }
    var exportedPath by remember { mutableStateOf<String?>(null) }
    var exportFailed by remember { mutableStateOf(false) }

    val topBar = rememberFollowTopBarState()
    val buildInfo = remember { appBuildInfo() }

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "设置",
            state = topBar,
            actions = { LanLinkTopBarAction(state = state) },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBar.nestedScrollConnection)
                .topEdgeFade(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = LocalBottomBarsInset.current.value + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 分组顺序按常用设置、播放与数据、存储、同步、文件日志与说明排列。
            item {
                AppearanceGroup(
                    appearance = state.appearance,
                    onSelectThemeMode = { state.selectThemeMode(it) },
                    onSelectSource = { state.selectColorSource(it) },
                    onSelectPreset = { state.selectPreset(it) },
                    onSelectBackdrop = { state.selectBackdrop(it) },
                    onSetPanelRhythmEnabled = { state.setPanelRhythmEnabled(it) },
                    onSetBackdropRhythmEnabled = { state.setBackdropRhythmEnabled(it) },
                    onPreviewAppearance = { state.previewAppearance(it) },
                    onCommitAppearance = { state.commitAppearance() },
                )
            }

            item {
                FloatingLyricsGroup(state = state)
            }

            item {
                AudioProcessingGroup(state = state)
            }

            item {
                BilibiliGroup(state = state)
            }

            item {
                SettingsLanGroup(state = state)
            }

            item {
                ListSection("播放与数据", help = PlaybackDataHelp) {
                    ListSectionItem(
                        title = "清空续播位置",
                        icon = Icons.Rounded.RestartAlt,
                        divider = true,
                        onClick = { state.clearPlaybackProgress() },
                    )
                    ListSectionItem(
                        title = "清空曲库与歌单",
                        icon = Icons.Rounded.DeleteSweep,
                        destructive = true,
                        onClick = { confirmClearLibrary = true },
                    )
                }
            }

            item {
                StorageGroup(
                    storage = storage,
                    onClearAll = { state.clearMediaCaches() },
                    onClearImages = { state.clearImageCache() },
                )
            }

            item {
                WebDavGroup(
                    sync = state.sync,
                    onEdit = { target -> webDavField = target },
                    onSetAllowInsecureHttp = { state.setWebDavAllowInsecureHttp(it) },
                    onTest = { state.testWebDavConnection() },
                    onUpload = { state.uploadWebDav() },
                    onRestore = { state.restoreWebDav() },
                )
            }

            item {
                BackupGroup(
                    backup = state.backup,
                    onBackup = { state.createLocalBackup() },
                    onRestore = { state.pickLocalBackupRestore() },
                )
            }

            item {
                ListSection(
                    title = "文件与日志",
                    help = FilesLogsHelp,
                    contentPadding = PaddingValues(8.dp),
                ) {
                    ListSectionSubgroup(title = "日志记录") {
                        ListSectionItem(
                            title = "记录运行日志",
                            detail = if (state.logEnabled) "正在记录导入、解析、播放与网络请求的关键节点" else null,
                            icon = Icons.Rounded.BugReport,
                            divider = true,
                            trailing = {
                                Switch(
                                    checked = state.logEnabled,
                                    onCheckedChange = { state.setLogEnabled(it) },
                                )
                            },
                            onClick = { state.setLogEnabled(!state.logEnabled) },
                        )
                        ListSectionItem(
                            title = "查看日志",
                            icon = Icons.Rounded.Description,
                            divider = true,
                            onClick = { logVisible = true },
                        )
                        ListSectionItem(
                            title = "导出日志到下载目录",
                            icon = Icons.Rounded.SaveAlt,
                            divider = true,
                            onClick = {
                                scope.launch {
                                    val path = withContext(Dispatchers.Default) {
                                        exportLogToDownloads("follow-log.txt", state.readLog())
                                    }
                                    exportedPath = path
                                    exportFailed = path == null
                                }
                            },
                        )
                        ListSectionItem(
                            title = "清空日志",
                            icon = Icons.Rounded.Build,
                            onClick = { state.clearLogs() },
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    ListSectionSubgroup(title = "存储位置") {
                        PathItem(
                            title = "应用数据目录",
                            path = storage.rootPath,
                            icon = Icons.Rounded.Folder,
                            divider = true,
                            onCopy = {
                                clipboard.setText(AnnotatedString(storage.rootPath))
                                copiedPath = storage.rootPath
                            },
                        )
                        PathItem(
                            title = "运行日志",
                            path = storage.logPath,
                            icon = Icons.Rounded.Description,
                            divider = false,
                            onCopy = {
                                clipboard.setText(AnnotatedString(storage.logPath))
                                copiedPath = storage.logPath
                            },
                        )
                    }
                }
            }

            if (buildInfo.debugToolsEnabled) {
                item {
                    DebugGroup(
                        state = state,
                        buildInfo = buildInfo,
                        onOpenLog = { logVisible = true },
                        onCopyDiagnostics = { text ->
                            clipboard.setText(AnnotatedString(text))
                            state.showNotice("调试信息已复制")
                        },
                    )
                }
            }

            item {
                ListSection("关于", help = AboutHelp) {
                    ListSectionItem(
                        title = "新手引导",
                        icon = Icons.Rounded.AutoStories,
                        divider = true,
                        onClick = { state.reopenOnboarding() },
                    )
                    ListSectionItem(
                        title = "Follow ${buildInfo.versionName}",
                        titleMaxLines = 2,
                        warning = if (buildInfo.isDebug) "调试版本，仅供测试，不要用于日常使用" else null,
                        icon = Icons.Rounded.Info,
                    )
                }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    state.backup.pendingRestore?.let { pending ->
        AlertDialog(
            onDismissRequest = { state.cancelPendingBackupRestore() },
            title = { Text("恢复备份？") },
            text = { Text(restoreConfirmText(pending)) },
            confirmButton = {
                TextButton(onClick = { state.confirmPendingBackupRestore() }) { Text("覆盖并恢复") }
            },
            dismissButton = {
                TextButton(onClick = { state.cancelPendingBackupRestore() }) { Text("取消") }
            },
        )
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
        LogViewerSheet(
            state = state,
            onDismiss = { logVisible = false },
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

/** 恢复确认面板的摘要：备份时间、内容数量与覆盖影响。 */
private fun restoreConfirmText(pending: PendingBackupRestore): String = buildString {
    append("备份时间：")
    append(if (pending.createdAtMs > 0L) formatDateTime(pending.createdAtMs) else "未知")
    append("\n包含 ${pending.trackCount} 首曲目、${pending.playlistCount} 张歌单")
    if (pending.coverCount > 0) append("、${pending.coverCount} 个本地封面")
    append("。")
    append("\n恢复会覆盖当前曲库、设置与本地封面，并停止正在播放的曲目，操作不可撤销。")
}
