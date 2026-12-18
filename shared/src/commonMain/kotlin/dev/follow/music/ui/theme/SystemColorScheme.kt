package dev.follow.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

/**
 * 系统动态取色（Material You）。
 *
 * 仅 Android 12 及以上可用；不可用时返回 null，由主题改用封面取色或预设方案。
 * [isDark] 决定取浅色还是深色调色板，由主题外层传入。
 */
@Composable
expect fun systemColorScheme(isDark: Boolean): ColorScheme?
