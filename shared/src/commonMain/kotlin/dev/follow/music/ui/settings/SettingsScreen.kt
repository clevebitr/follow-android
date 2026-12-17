package dev.follow.music.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.formatRelativeTime
import dev.follow.music.data.WebDavConfig
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.platform.exportLogToDownloads
import dev.follow.music.platform.StorageUsage
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.HelpHint
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionActions
import dev.follow.music.ui.components.ListSectionButton
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.components.TextPromptDialog
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.state.StorageState
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.theme.ThemeMode
import dev.follow.music.ui.state.SyncState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** 设置页的帮助内容：原先散在页面上的说明都收在这里。 */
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
        "WebDAV 上传只写远端，会先并入远端独有的数据；恢复只写本机，与远端按统计取大、歌单取并集的方式合并。",
    ),
)

/**
 * 设置页：外观、播放与数据、存储、同步、文件与日志。
 *
 * 版面按「分组卡片 + 标准条目」组织：每组一张卡片，组内条目同构，
 * 条目之间用缩进分隔线切开，不再是一堆各自带背景的小卡片。
 * 解释性文字不占版面，统一收进顶栏问号按钮弹出的帮助面板；
 * 路径直接给出绝对地址并可一键复制，方便用文件管理器核对。
 */
@Composable
fun SettingsScreen(
    state: FollowAppState,
    storage: StorageState,
    modifier: Modifier = Modifier,
) {
    // 存储统计由根部在切到设置页时统一刷新（App 的 LaunchedEffect(state.screen)），这里不重复触发。

    val clipboard = LocalClipboardManager.current
    var confirmClearLibrary by remember { mutableStateOf(false) }
    var logVisible by remember { mutableStateOf(false) }
    var copiedPath by remember { mutableStateOf<String?>(null) }
    var webDavField by remember { mutableStateOf<WebDavField?>(null) }
    var exportedPath by remember { mutableStateOf<String?>(null) }
    var exportFailed by remember { mutableStateOf(false) }

    val topBar = rememberFollowTopBarState()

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
                bottom = LocalBottomBarsInset.current + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 顺序按「常用 → 破坏性 → 同步 → 诊断 → 说明」排。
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
                        detail = "最近一次运行到最后的关键节点",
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
                            exportedPath = exportLogToDownloads("follow-log.txt", state.readLog())
                            exportFailed = exportedPath == null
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

/**
 * 悬浮歌词分组。
 *
 * 开与不开只做一个开关；没有授权时先去系统授权页，
 * 回来再点一次开关即可生效。细节参数放在「样式与位置」里。
 */
@Composable
private fun FloatingLyricsGroup(state: FollowAppState) {
    // 浮层上点的小锁、通知栏里的开关与解锁都会改写磁盘上的设置，这里必须重读。
    // 分区页面常驻组合，`LaunchedEffect(Unit)` 只会在首次进页时跑一次，
    // 因此键要用当前屏幕：回到设置页才算「重新进入」。
    LaunchedEffect(state.screen) {
        if (state.screen is Screen.Settings) state.refreshFloatingLyrics()
    }

    val enabled = state.floatingLyrics.enabled
    val granted = FloatingLyricsHost.overlayPermissionGranted()

    // 开关与服务的状态不是同步的：点完开关后短暂轮询，把「没起来」的原因显示出来。
    var running by remember { mutableStateOf(FloatingLyricsHost.isRunning()) }
    var failure by remember { mutableStateOf(FloatingLyricsHost.lastError()) }
    LaunchedEffect(enabled) {
        repeat(12) {
            running = FloatingLyricsHost.isRunning()
            failure = FloatingLyricsHost.lastError()
            if (enabled == running) return@LaunchedEffect
            delay(250)
        }
    }

    ListSection("悬浮歌词") {
        ListSectionItem(
            title = "悬浮窗歌词",
            detail = when {
                !granted -> "需要「显示在其他应用上层」权限，点一下去授权"
                enabled && running -> "已开启，跟随本应用的播放显示"
                enabled -> failure ?: "已开启但浮层没在运行，点一下重新拉起，详情见运行日志"
                else -> "在桌面或其他应用上显示当前歌词"
            },
            divider = true,
            trailing = {
                Switch(
                    checked = enabled,
                    onCheckedChange = { value ->
                        if (!value) {
                            state.setFloatingLyricsEnabled(false)
                            FloatingLyricsHost.stop()
                        } else if (FloatingLyricsHost.start()) {
                            state.setFloatingLyricsEnabled(true)
                        } else {
                            FloatingLyricsHost.openOverlayPermissionSettings()
                        }
                    },
                )
            },
            onClick = {
                if (enabled) {
                    state.setFloatingLyricsEnabled(false)
                    FloatingLyricsHost.stop()
                } else if (FloatingLyricsHost.start()) {
                    state.setFloatingLyricsEnabled(true)
                } else {
                    FloatingLyricsHost.openOverlayPermissionSettings()
                }
            },
        )
        ListSectionItem(
            title = "位置锁定",
            detail = if (state.floatingLyrics.locked) {
                "已锁定：浮层不接收触摸，可在通知栏或这里解锁"
            } else {
                "锁住后拖动不会挪动浮层，适合放开手看歌词"
            },
            icon = Icons.Rounded.Lock,
            divider = true,
            trailing = {
                Switch(
                    checked = state.floatingLyrics.locked,
                    onCheckedChange = { value -> state.setFloatingLyricsLocked(value) },
                )
            },
        )
        ListSectionItem(
            title = "样式与位置",
            detail = "字号、颜色、底板与对齐",
            icon = Icons.Rounded.Style,
            trailing = { ListSectionValue("编辑") },
            onClick = { state.openFloatingLyricsStyle() },
        )
    }
}

/**
 * 音频处理分组。
 *
 * 响度均衡与交叉淡化各有一个开关和一条参数滑杆；
 * 滑杆拖动只改内存与运行时，松手才保存到文件，避免逐帧写文件。
 */
@Composable
private fun AudioProcessingGroup(state: FollowAppState) {
    val settings = state.audioSettings

    ListSection("音频处理") {
        ListSectionItem(
            title = "音量均衡",
            detail = if (settings.normalizeEnabled) {
                "实时按目标响度调增益，整首播完后记住这首歌，下次直接按固定增益处理"
            } else {
                "关闭：保持原始音量"
            },
            icon = Icons.Rounded.GraphicEq,
            divider = true,
            trailing = {
                Switch(
                    checked = settings.normalizeEnabled,
                    onCheckedChange = { state.setNormalizeEnabled(it) },
                )
            },
            onClick = { state.setNormalizeEnabled(!settings.normalizeEnabled) },
        )
        ListSectionContent(divider = true) {
            AudioSliderRow(
                label = "目标响度",
                valueText = "${settings.targetLoudness.roundToInt()} LUFS",
                value = settings.targetLoudness,
                range = AudioProcessingSettings.MinTargetLoudness..AudioProcessingSettings.MaxTargetLoudness,
                steps = 7,
                enabled = settings.normalizeEnabled,
                onChange = { value ->
                    state.previewAudioSettings(settings.copy(targetLoudnessLufs = value))
                },
                onChangeFinished = { state.commitAudioSettings() },
            )
        }

        ListSectionItem(
            title = "歌曲交叉淡化",
            detail = "下一首提前淡入并与当前曲目重叠，只在自动切歌时生效",
            icon = Icons.Rounded.SwapHoriz,
            divider = true,
            trailing = {
                Switch(
                    checked = settings.crossfadeEnabled,
                    onCheckedChange = { state.setCrossfadeEnabled(it) },
                )
            },
            onClick = { state.setCrossfadeEnabled(!settings.crossfadeEnabled) },
        )
        ListSectionContent {
            AudioSliderRow(
                label = "过渡时长",
                valueText = if (settings.crossfadeSeconds <= 0f) {
                    "不淡化"
                } else {
                    "${settings.crossfadeSeconds.roundToInt()} 秒"
                },
                value = settings.crossfadeSeconds,
                range = 0f..AudioProcessingSettings.MaxCrossfadeSeconds,
                steps = 11,
                enabled = settings.crossfadeEnabled,
                onChange = { value ->
                    state.previewAudioSettings(settings.copy(crossfadeSeconds = value))
                },
                onChangeFinished = { state.commitAudioSettings() },
            )
        }
    }
}

/** 音频处理参数滑杆：左边标签、右边当前值，下面一条滑杆。 */
@Composable
private fun AudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onChangeFinished: () -> Unit,
) {
    val contentAlpha = if (enabled) 1f else 0.45f
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onChangeFinished,
            valueRange = range,
            steps = steps,
            enabled = enabled,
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
        // 每行的分隔线跟着行自己画：这一组没有图标，线头对齐内边距而不是图标缩进。
        storage.usages.forEach { usage ->
            UsageItem(usage = usage, divider = true)
        }

        storage.message?.let { message ->
            ListSectionContent(divider = true) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        ListSectionActions {
            ListSectionButton(
                text = "清理歌词与封面",
                icon = Icons.Rounded.DeleteSweep,
                onClick = onClearAll,
            )
            ListSectionButton(
                text = "只清封面",
                icon = Icons.Rounded.Image,
                tonal = false,
                onClick = onClearImages,
            )
        }
    }
}

@Composable
private fun UsageItem(usage: StorageUsage, divider: Boolean) {
    ListSectionItem(
        title = usage.label,
        detail = usage.detail.takeIf { it.isNotBlank() },
        divider = divider,
        trailing = { ListSectionValue(formatBytes(usage.bytes)) },
    )
}

/** 路径条目：路径本身用等宽字体，右侧给一个复制入口。 */
@Composable
private fun PathItem(
    title: String,
    path: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    divider: Boolean,
    onCopy: () -> Unit,
) {
    ListSectionItem(
        title = title,
        detail = path.ifBlank { "—" },
        monospaceDetail = true,
        icon = icon,
        divider = divider,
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
 * 明暗模式三选一；配色来源三选一，预制方案各占一条标准条目、色点放图标位；
 * 背景样式两档互斥；最后是控制面板星尘律动背景的开关与强度。
 */
@Composable
private fun AppearanceGroup(
    appearance: AppearanceSettings,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectSource: (ColorSource) -> Unit,
    onSelectPreset: (PresetPalette) -> Unit,
    onSelectBackdrop: (BackdropStyle) -> Unit,
    onSetPanelRhythmEnabled: (Boolean) -> Unit,
    onPreviewAppearance: (AppearanceSettings) -> Unit,
    onCommitAppearance: () -> Unit,
) {
    ListSection("外观") {
        ThemeMode.entries.forEach { mode ->
            ListSectionItem(
                title = mode.label,
                detail = mode.detail,
                icon = when (mode) {
                    ThemeMode.System -> Icons.Rounded.BrightnessAuto
                    ThemeMode.Light -> Icons.Rounded.LightMode
                    ThemeMode.Dark -> Icons.Rounded.DarkMode
                },
                divider = true,
                trailing = { SelectedMark(selected = appearance.themeMode == mode) },
                onClick = { onSelectThemeMode(mode) },
            )
        }

        ColorSource.entries.forEach { source ->
            ListSectionItem(
                title = source.label,
                detail = source.detail,
                icon = when (source) {
                    ColorSource.Artwork -> Icons.Rounded.Palette
                    ColorSource.System -> Icons.Rounded.ColorLens
                    ColorSource.Preset -> Icons.Rounded.Style
                },
                divider = true,
                trailing = { SelectedMark(selected = appearance.colorSource == source) },
                onClick = { onSelectSource(source) },
            )
        }

        PresetPalette.entries.forEach { preset ->
            ListSectionItem(
                title = preset.label,
                detail = preset.detail,
                leading = { PaletteDot(color = Color(preset.seedArgb)) },
                divider = true,
                trailing = {
                    SelectedMark(
                        selected = appearance.colorSource == ColorSource.Preset && appearance.preset == preset,
                    )
                },
                onClick = { onSelectPreset(preset) },
            )
        }

        BackdropStyle.entries.forEach { style ->
            ListSectionItem(
                title = style.label,
                detail = style.detail,
                icon = Icons.Rounded.BlurOn,
                divider = true,
                trailing = { SelectedMark(selected = appearance.backdrop == style) },
                onClick = { onSelectBackdrop(style) },
            )
        }

        ListSectionItem(
            title = "控制面板律动",
            detail = "播放页控制面板的星尘粒子背景跟随音乐律动，颜色取自封面",
            icon = Icons.Rounded.AutoAwesome,
            divider = true,
            trailing = {
                Switch(
                    checked = appearance.panelRhythmEnabled,
                    onCheckedChange = onSetPanelRhythmEnabled,
                )
            },
            onClick = { onSetPanelRhythmEnabled(!appearance.panelRhythmEnabled) },
        )
        ListSectionContent {
            AudioSliderRow(
                label = "律动强度",
                valueText = when {
                    appearance.panelRhythmStrength < 0.35f -> "轻"
                    appearance.panelRhythmStrength < 0.75f -> "标准"
                    else -> "强"
                },
                value = appearance.panelRhythmStrength,
                range = 0f..1f,
                steps = 2,
                enabled = appearance.panelRhythmEnabled,
                onChange = { value ->
                    onPreviewAppearance(appearance.copy(panelRhythmIntensity = value))
                },
                onChangeFinished = onCommitAppearance,
            )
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

/** 预制方案的色点：占条目的图标位，尺寸与图标一致。 */
@Composable
private fun PaletteDot(color: Color) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), CircleShape),
    )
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
 * 只暴露六件事：改地址、改凭据、HTTP 开关、测连接、上传、恢复；
 * 上传与恢复各自单向、互不自动触发：上传只写远端，恢复只写本机。
 */
@Composable
private fun WebDavGroup(
    sync: SyncState,
    onEdit: (WebDavField) -> Unit,
    onSetAllowInsecureHttp: (Boolean) -> Unit,
    onTest: () -> Unit,
    onUpload: () -> Unit,
    onRestore: () -> Unit,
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
            divider = true,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.Server) },
        )
        ListSectionItem(
            title = "用户名",
            detail = config.userName.ifBlank { "匿名访问" },
            icon = Icons.Rounded.Person,
            divider = true,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.User) },
        )
        ListSectionItem(
            title = "密码",
            detail = if (config.password.isBlank()) "未设置" else "已保存",
            icon = Icons.Rounded.Lock,
            divider = true,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.Password) },
        )
        ListSectionItem(
            title = "允许不加密的 HTTP 连接",
            detail = if (config.allowInsecureHttp) {
                "已允许：自建 NAS 的 HTTP 地址可用，流量不加密"
            } else {
                "默认关闭：仅局域网自建 WebDAV 需要时开启"
            },
            icon = Icons.Rounded.CloudSync,
            divider = true,
            trailing = {
                Switch(
                    checked = config.allowInsecureHttp,
                    onCheckedChange = onSetAllowInsecureHttp,
                )
            },
            onClick = { onSetAllowInsecureHttp(!config.allowInsecureHttp) },
        )
        ListSectionItem(
            title = "测试连接",
            detail = "验证地址与凭据是否可用",
            icon = Icons.Rounded.CloudSync,
            divider = true,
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
        ListSectionItem(
            title = "上传到云端",
            detail = "合并远端已有数据后写回，不改动本机曲库",
            icon = Icons.Rounded.CloudUpload,
            divider = true,
            trailing = {
                if (sync.uploading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    ListSectionValue("上传")
                }
            },
            onClick = onUpload,
        )
        ListSectionItem(
            title = "从云端恢复",
            detail = "拉取远端并与本机合并 · 上次同步：$lastSyncedText",
            icon = Icons.Rounded.CloudDownload,
            trailing = {
                if (sync.restoring) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    ListSectionValue("恢复")
                }
            },
            onClick = onRestore,
        )
    }
}
