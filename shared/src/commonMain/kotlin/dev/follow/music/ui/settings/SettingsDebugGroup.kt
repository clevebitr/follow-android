package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.platform.AppBuildInfo
import dev.follow.music.platform.deviceDiagnostics
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionSubgroup
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.debugDiagnosticsText
import dev.follow.music.ui.state.debugLibrarySummary
import dev.follow.music.ui.state.debugPlaybackText
import dev.follow.music.ui.state.debugSessionSummary
import dev.follow.music.ui.state.setLogEnabled
import dev.follow.music.ui.state.setPerformanceLoggingEnabled
import dev.follow.music.ui.state.setPerformanceOverlayEnabled
import dev.follow.music.ui.state.writeDebugTestLog

/** 调试分组的帮助内容。 */
private val DebugHelp = HelpContent(
    title = "调试面板说明",
    paragraphs = listOf(
        "调试面板只在 debug 与 profile 性能构建中显示，正式发布包不会出现；构建与设备信息、当前播放、曲库队列和会话缓存都用于快速确认运行状态。",
        "调试包首次安装默认开启运行日志；关闭后日志文件与平台日志都不再输出。",
        "平台日志：Android 端以固定标签 Follow 写入 logcat（adb logcat -s Follow 查看）；桌面端输出到标准错误流。",
        "复制调试信息会复制构建、设备、日志开关、当前播放、曲库队列与会话缓存摘要，可直接粘贴到问题记录里。",
        "性能日志每秒写入一行 perf 标签，走运行日志文件与平台日志；首次开启性能日志时会同时打开运行日志，之后关闭运行日志也会停写性能日志。应用内叠加层显示在屏幕上，可拖动位置、点一下折叠成小圆点再点恢复，两个开关只在当前进程有效，重启应用后恢复关闭。",
        "性能指标中，FPS 是本窗口每秒渲染帧数，帧耗时为平均/最大值，卡顿帧是单帧耗时超过当前刷新率一帧预算的次数，内存为进程 PSS，CPU 是采样区间内本进程 CPU 时间占单核的百分比。静止页面没有新帧时 FPS 与帧耗时接近 0 属于正常。",
    ),
)

// 调试面板只在 debug 构建挂载
// agents see: .agents/memories/codes/ui-DebugPanel.md#调试面板
/**
 * 仅调试构建显示的调试面板。
 *
 * 包含构建与设备信息、运行状态与调试操作；日志开关与设置页中的开关使用同一份状态。
 */
@Composable
internal fun DebugGroup(
    state: FollowAppState,
    buildInfo: AppBuildInfo,
    onOpenLog: () -> Unit,
    onCopyDiagnostics: (String) -> Unit,
) {
    val device = remember { deviceDiagnostics() }
    val playback by state.playback.collectAsState()
    val diagnostics = state.debugDiagnosticsText(buildInfo, device, playback)

    ListSection(
        title = "调试",
        help = DebugHelp,
        contentPadding = PaddingValues(8.dp),
    ) {
        ListSectionSubgroup(title = "构建与设备") {
            ListSectionItem(
                title = "构建版本",
                detail = "${buildInfo.versionName} (${buildInfo.versionCode}) · " +
                    if (buildInfo.isDebug) "debug" else "profile",
                icon = Icons.Rounded.Info,
                divider = true,
            )
            ListSectionItem(
                title = "设备信息",
                detail = if (device.platformName == "Android") {
                    "${device.manufacturer} ${device.model} · Android ${device.androidVersion} " +
                        "(API ${device.sdkInt}) · ${device.abis}"
                } else {
                    "${device.model} · ${device.platformName} ${device.androidVersion} · ${device.abis}"
                },
                icon = Icons.Rounded.Build,
            )
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "运行状态") {
            ListSectionItem(
                title = "记录运行日志",
                detail = if (state.logEnabled) {
                    "已开启：写入日志文件并镜像到平台日志（标签 Follow）"
                } else {
                    "已关闭：不写文件也不输出平台日志"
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
            ListSectionItem(
                title = "当前播放",
                detail = state.debugPlaybackText(playback),
                icon = Icons.Rounded.PlayArrow,
                divider = true,
            )
            ListSectionItem(
                title = "曲库与队列",
                detail = state.debugLibrarySummary(),
                icon = Icons.Rounded.Description,
                divider = true,
            )
            ListSectionItem(
                title = "会话缓存",
                detail = state.debugSessionSummary(),
                icon = Icons.Rounded.Description,
            )
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "性能调试") {
            ListSectionItem(
                title = "性能日志",
                detail = if (state.debugPerformance.loggingEnabled) {
                    "每秒写入运行日志与平台日志（标签 perf）"
                } else {
                    "关闭"
                },
                icon = Icons.Rounded.BugReport,
                divider = true,
                trailing = {
                    Switch(
                        checked = state.debugPerformance.loggingEnabled,
                        onCheckedChange = { state.setPerformanceLoggingEnabled(it) },
                    )
                },
                onClick = { state.setPerformanceLoggingEnabled(!state.debugPerformance.loggingEnabled) },
            )
            ListSectionItem(
                title = "应用内叠加层",
                detail = if (state.debugPerformance.overlayEnabled) {
                    "显示 FPS、帧耗时、卡顿、内存与 CPU，可拖动与折叠"
                } else {
                    "关闭"
                },
                icon = Icons.Rounded.PlayArrow,
                trailing = {
                    Switch(
                        checked = state.debugPerformance.overlayEnabled,
                        onCheckedChange = { state.setPerformanceOverlayEnabled(it) },
                    )
                },
                onClick = { state.setPerformanceOverlayEnabled(!state.debugPerformance.overlayEnabled) },
            )
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "调试操作") {
            ListSectionItem(
                title = "查看运行日志",
                icon = Icons.Rounded.Description,
                divider = true,
                trailing = { ListSectionValue("打开") },
                onClick = onOpenLog,
            )
            ListSectionItem(
                title = "写入测试日志",
                icon = Icons.Rounded.SaveAlt,
                divider = true,
                trailing = { ListSectionValue("写入") },
                onClick = { state.writeDebugTestLog() },
            )
            ListSectionItem(
                title = "复制调试信息",
                icon = Icons.Rounded.ContentCopy,
                trailing = { ListSectionValue("复制") },
                onClick = { onCopyDiagnostics(diagnostics) },
            )
        }
    }
}
