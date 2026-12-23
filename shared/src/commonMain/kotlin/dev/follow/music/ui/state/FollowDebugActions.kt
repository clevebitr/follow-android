package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.platform.AppBuildInfo
import dev.follow.music.platform.DeviceDiagnostics
import dev.follow.music.platform.PerformanceMonitor
import dev.follow.music.player.PlaybackState

/** 调试面板使用的播放状态文本。 */
private fun debugPlaybackLabel(snapshot: PlaybackState): String = when {
    snapshot.trackId == null -> "空闲"
    snapshot.error != null -> "播放错误"
    snapshot.isBuffering -> "缓冲中"
    snapshot.isPlaying -> "播放中"
    snapshot.playWhenReady -> "准备中"
    else -> "已暂停"
}

/** 当前播放状态与曲目摘要。 */
internal fun FollowAppState.debugPlaybackText(snapshot: PlaybackState): String {
    val status = debugPlaybackLabel(snapshot)
    val track = displayedTrack(snapshot)
    return when {
        snapshot.error != null -> "$status · ${snapshot.error}"
        track != null -> "$status · ${track.title} · ${track.id}"
        snapshot.trackId != null -> "$status · ${snapshot.trackId}"
        else -> status
    }
}

/** 曲库、播放记录与队列长度摘要。 */
internal fun FollowAppState.debugLibrarySummary(): String =
    "曲目 ${library.tracks.size} · 歌单 ${library.playlists.size} · 播放记录 ${library.history.size} · 队列 ${playback.value.queueIds.size}"

/** 当前会话内的解析缓存摘要。 */
internal fun FollowAppState.debugSessionSummary(): String =
    "解析缓存 ${resolved.size} · 预排 ${prepared.size} · 字幕地址 ${subtitleUrls.size}"

/**
 * 复制给问题记录的调试摘要：构建、设备、日志开关、播放、曲库与会话缓存。
 */
fun FollowAppState.debugDiagnosticsText(
    buildInfo: AppBuildInfo,
    device: DeviceDiagnostics,
    snapshot: PlaybackState = playback.value,
): String = buildString {
    val buildKind = when {
        buildInfo.isDebug -> "debug"
        buildInfo.debugToolsEnabled -> "profile"
        else -> ""
    }
    appendLine("Follow ${buildInfo.versionName} (${buildInfo.versionCode})${if (buildKind.isNotEmpty()) " · $buildKind" else ""}")
    if (device.platformName == "Android") {
        appendLine("设备：${device.manufacturer} ${device.model} · Android ${device.androidVersion} (API ${device.sdkInt}) · ${device.abis}")
    } else {
        appendLine("设备：${device.model} · ${device.platformName} ${device.androidVersion} · ${device.abis}")
    }
    appendLine("日志：${if (logEnabled) "开启" else "关闭"}")
    appendLine("播放：${debugPlaybackText(snapshot)}")
    appendLine("曲库：${debugLibrarySummary()}")
    appendLine("会话：${debugSessionSummary()}")
}

/** 写入一条测试日志，用于确认日志文件与平台日志镜像是否工作。 */
fun FollowAppState.writeDebugTestLog() {
    AppLog.info("debug", "测试日志：${nowMs()} · ${debugPlaybackText(playback.value)}")
    if (logEnabled) {
        notify("已写入测试日志，可在运行日志中查看")
    } else {
        notify("运行日志当前关闭，请先开启后再试")
    }
}

/** 开关性能日志；首次开启时同时打开运行日志，保证 perf 标签能写入文件与 logcat。 */
fun FollowAppState.setPerformanceLoggingEnabled(enabled: Boolean) {
    if (debugPerformance.loggingEnabled == enabled) return
    if (enabled && !logEnabled) setLogEnabled(true)
    debugPerformance = debugPerformance.copy(loggingEnabled = enabled)
    PerformanceMonitor.setEnabled(
        loggingEnabled = enabled,
        overlayEnabled = debugPerformance.overlayEnabled,
    )
    notify(if (enabled) "性能日志已开启：每秒写入 perf 标签" else "性能日志已关闭")
}

/** 开关应用内性能叠加层；叠加层只在当前进程内显示。 */
fun FollowAppState.setPerformanceOverlayEnabled(enabled: Boolean) {
    if (debugPerformance.overlayEnabled == enabled) return
    debugPerformance = debugPerformance.copy(overlayEnabled = enabled)
    PerformanceMonitor.setEnabled(
        loggingEnabled = debugPerformance.loggingEnabled,
        overlayEnabled = enabled,
    )
}
