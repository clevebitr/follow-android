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

// 上沿渐隐的 DstIn 遮罩需离屏合成
// agents see: .agents/memories/codes/ui-Theme.md#整窗环境色场与滚动衔接
/**
 * 滚动区上沿的渐隐效果。
 *
 * 分区页滚动内容不延伸到顶栏与徽章下方，滚到视口顶边时会被直接裁断；
 * 背景改为横贯整页的环境色场后，裁切线会显露出来。这里按遮罩淡出内容层上沿，
 * 让内容平滑过渡到背后的色场。
 *
 * 使用前提：列表的 `contentPadding` 上沿不小于 [fadeHeight]，静止时首项才不会被遮罩淡化。
 */
fun Modifier.topEdgeFade(fadeHeight: Dp = DefaultEdgeFadeHeight): Modifier =
    this
        // DstIn 遮罩仅作用于当前层；启用离屏合成可避免影响后续绘制的内容。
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
