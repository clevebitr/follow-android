package dev.follow.music.ui.components

import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 底部悬浮控件占用的高度。
 *
 * 迷你播放条与导航栏覆盖在内容上方，列表需要预留这段高度，
 * 否则最后一条内容会被控件遮挡、无法滚动到可见位置。
 * 列表的绘制区域仍延伸到屏幕底部，使控件两侧和内部的空白显示下方内容。
 * 保存为状态对象，高度变化时只重组读取该值的页面，不重组整个分区壳。
 */
// 底栏高度以状态对象提供，变化只重组读取方
// agents see: .agents/memories/codes/ui-App.md#底栏高度与系统栏的订阅隔离
private val EmptyBottomBarsInset = mutableStateOf(0.dp)
val LocalBottomBarsInset = compositionLocalOf<State<Dp>> { EmptyBottomBarsInset }

/**
 * 分区内容当前是否显示在屏幕上。
 *
 * 分区页面为保留状态一直留在组合中，被播放页覆盖或切换到其他分区时仍会参与绘制。
 * 仅在可见时需要的动画和进度重绘读取该值，不可见时停止。
 */
val LocalTabContentVisible = compositionLocalOf { true }
