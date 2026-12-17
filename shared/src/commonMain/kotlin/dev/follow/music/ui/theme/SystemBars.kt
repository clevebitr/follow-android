package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 把应用内确定的明暗状态同步给系统栏与窗口底色。
 *
 * 主题模式可能与系统深色开关不一致：浅色界面搭配浅色状态栏图标会无法辨认，
 * 因此必须由主题层传入实际状态，不能依赖系统默认判断。
 */
@Composable
expect fun systemBars(isDark: Boolean, background: Color)
