package dev.follow.music.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 滚动区上沿渐隐的默认高度。 */
private val DefaultEdgeFadeHeight = 16.dp

// 上沿渐隐用 DstIn 遮罩，必须离屏合成
// agents see: .agents/memories/codes/ui-Theme.md#整窗环境色场与滚动衔接
/**
 * 滚动区上沿的渐隐。
 *
 * 分区页的滚动内容不铺到顶栏与徽章下面，滑到视口顶边时会被直接裁断；
 * 背景换成横贯整页的环境色场之后，这道裁切线会在色场上显出来。
 * 这里把内容层的上沿按遮罩淡出，让内容融进背后的色场，不再出现硬切。
 *
 * 使用前提：列表的 `contentPadding` 上沿不小于 [fadeHeight]，静止时首项才不会被压暗。
 */
fun Modifier.topEdgeFade(fadeHeight: Dp = DefaultEdgeFadeHeight): Modifier =
    this
        // DstIn 遮罩只作用于这层内容，否则会把同页之后的界面也当成遮罩对象。
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0f),
                    1f to Color.Black,
                    startY = 0f,
                    endY = fadeHeight.toPx(),
                ),
                blendMode = BlendMode.DstIn,
            )
        }
