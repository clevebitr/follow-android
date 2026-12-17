package dev.follow.music.ui.platform

import androidx.compose.runtime.Composable

/**
 * 系统返回手势的拦截入口。
 *
 * 安卓侧改用返回键，避免在播放页或歌曲墙按返回直接退出应用；
 * 其他平台目前没有等价概念，实现为空。
 */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
