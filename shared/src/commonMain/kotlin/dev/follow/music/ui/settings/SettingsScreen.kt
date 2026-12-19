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
import dev.follow.music.platform.exportLogToDownloads
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.HelpHint
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.TextPromptDialog
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.saveWebDavConfig
import dev.follow.music.ui.state.setWebDavAllowInsecureHttp
import dev.follow.music.ui.state.testWebDavConnection
import dev.follow.music.ui.state.uploadWebDav
import dev.follow.music.ui.state.restoreWebDav
import dev.follow.music.ui.state.StorageState
import dev.follow.music.ui.state.reopenOnboarding
import dev.follow.music.ui.state.previewAppearance
import dev.follow.music.ui.state.commitAppearance
import dev.follow.music.ui.state.setPanelRhythmEnabled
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

/** 设置页的帮助内容，在顶栏问号面板中展示。 */
private val SettingsHelp = HelpContent(
    title = "关于这些设置",
    paragraphs = listOf(
        "缓存、日志与播放数据都存放在应用私有目录，卸载应用会一并清除。",
        "「清理歌词与封面」只删缓存文件，歌词与封面之后会重新取；「只清封面」保留歌词缓存。",
        "「清空曲库与歌单」只删应用内的数据，不影响哔哩哔哩上的内容。",
        "音量均衡实时按目标响度调整，整首播完后记住响度，下次直接按固定增益处理。",
        "歌曲交叉淡化只在自然播完自动切歌时生效，手动切歌与拖动跳转立即生效。",
        "控制面板律动背景的粒子颜色取自封面，亮度与扩散随播放音频的响度与低频变化；关闭后不再绘制也不再分析。",
        "WebDAV 密码以明文存在应用私有目录，只有本应用可读；设备被 root 时可能被读取。",
        "运行日志默认关闭，开启后才写入本机；关闭时已有的日志仍可查看与导出。",
        "WebDAV 上传只写远端，会先并入远端独有的数据；恢复只写本机，与远端按统计取大、歌单取并集的方式合并。",
    ),
)

/**
 * 设置页，包含外观、悬浮歌词、音频处理、播放与数据、存储、同步、文件与日志等分组。
 *
 * 每组使用一张卡片，组内条目结构一致并用分隔线区分。
 * 说明文字集中在顶栏问号按钮打开的帮助面板中；路径显示绝对地址并可复制。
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
            actions = { HelpHint(help = SettingsHelp) },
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
                ListSection("播放与数据") {
                    ListSectionItem(
                        title = "清空续播位置",
                        detail = "清掉所有曲目「继续上次」的暂停点",
                        icon = Icons.Rounded.RestartAlt,
                        divider = true,
                        onClick = { state.clearPlaybackProgress() },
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
                ListSection("文件与日志") {
                    ListSectionItem(
                        title = "记录运行日志",
                        detail = if (state.logEnabled) {
                            "正在记录导入、解析、播放与网络请求的关键节点"
                        } else {
                            "默认关闭；开启后记录关键节点，便于排查问题"
                        },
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
                        divider = true,
                        onCopy = {
                            clipboard.setText(AnnotatedString(storage.logPath))
                            copiedPath = storage.logPath
                        },
                    )
                    ListSectionItem(
                        title = "查看日志",
                        detail = "搜索、筛选、复制、分享或导出运行日志",
                        icon = Icons.Rounded.Description,
                        divider = true,
                        onClick = { logVisible = true },
                    )
                    ListSectionItem(
                        title = "导出日志到下载目录",
                        detail = "导出成 follow-log.txt，文件管理器和电脑都能读",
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
            }

            item {
                ListSection("关于") {
                    ListSectionItem(
                        title = "新手引导",
                        detail = "重新查看导入、播放、队列与设置的使用说明",
                        icon = Icons.Rounded.AutoStories,
                        divider = true,
                        onClick = { state.reopenOnboarding() },
                    )
                    ListSectionItem(
                        title = "Follow ${buildInfo.versionName}",
                        titleMaxLines = 2,
                        warning = if (buildInfo.isDebug) "调试版本，仅供测试，不要用于日常使用" else null,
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
