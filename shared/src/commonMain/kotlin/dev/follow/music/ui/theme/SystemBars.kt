package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 把应用内解析出的明暗同步给系统栏与窗口底色。
 *
 * 主题模式可能与系统深色开关不一致：浅色界面配浅色状态栏图标会看不见，
 * 因此必须由主题壳告知平台，不能交给系统默认判断。
 */
@Composable
expect fun systemBars(isDark: Boolean, background: Color)
