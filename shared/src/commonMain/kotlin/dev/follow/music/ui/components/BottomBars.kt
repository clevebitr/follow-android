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

/**
 * 分区内容当前是否真的显示在屏幕上。
 *
 * 分区页面为了保留状态一直留在组合里，被播放页盖住或停在别的分区时仍会参与绘制。
 * 只为“看得见”服务的动画与进度重绘读取这个值，不可见时停掉。
 */
val LocalTabContentVisible = compositionLocalOf { true }
