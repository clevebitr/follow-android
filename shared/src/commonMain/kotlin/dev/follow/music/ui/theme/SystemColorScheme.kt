package dev.follow.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

/**
 * 系统取色引擎（Material You）。
 *
 * 只有 Android 12 起才有；取不到时返回 null，由主题回落到封面取色或预制方案。
 * [isDark] 决定取浅色还是深色调色板，由主题壳解析后传入。
 */
@Composable
expect fun systemColorScheme(isDark: Boolean): ColorScheme?
