package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 桌面端没有系统栏；窗口标题栏与边框颜色由窗口实现负责。 */
@Composable
actual fun systemBars(isDark: Boolean, background: Color) = Unit
