package dev.follow.music.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * 底部悬浮条占用的高度。
 *
 * 迷你播放条与导航栏是叠在内容之上的，列表必须自己让出这段空间，
 * 否则最后一条会被压在控件下面滚不出来。
 * 反过来，列表的绘制区域仍然延伸到屏幕底部，控件两侧与内部的空白才会透出后面的内容。
 */
val LocalBottomBarsInset = compositionLocalOf { 0.dp }
