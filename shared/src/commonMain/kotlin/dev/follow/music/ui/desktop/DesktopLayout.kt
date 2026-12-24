package dev.follow.music.ui.desktop

import androidx.compose.runtime.compositionLocalOf

/** 当前界面是否运行在桌面端外壳中；详情页等宽屏页面据此切换为分栏布局。 */
val LocalDesktopLayout = compositionLocalOf { false }
