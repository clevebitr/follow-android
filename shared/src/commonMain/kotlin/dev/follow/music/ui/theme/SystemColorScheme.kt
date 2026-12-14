package dev.follow.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

/**
 * 系统取色引擎（Material You）。
 *
 * 只有 Android 12 起才有；取不到时返回 null，由主题回落到封面取色。
 */
@Composable
expect fun systemColorScheme(): ColorScheme?
