package dev.follow.music.ui.platform

import androidx.compose.runtime.Composable

/**
 * 系统返回操作的拦截入口。
 *
 * Android 侧接入系统返回事件，避免在播放页或歌曲墙按返回时直接退出应用；
 * 目前只有 Android 平台提供实现。
 */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
