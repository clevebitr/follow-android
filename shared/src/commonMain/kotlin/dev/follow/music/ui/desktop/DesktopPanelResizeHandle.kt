package dev.follow.music.ui.desktop

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 播放面板左侧拖拽手柄的宽度。 */
internal val DesktopPanelHandleWidth: Dp = 10.dp

/**
 * 播放面板左侧的宽度拖拽手柄与边界线。
 *
 * 向左拖动加宽面板、向右拖动收窄；悬停与拖动时边界线高亮加粗，提示可调整。
 * 松手后通过 [onWidthChangeFinished] 保存宽度。
 */
@Composable
internal fun DesktopPanelResizeHandle(
    width: Dp,
    minWidth: Dp,
    maxWidth: Dp,
    onWidthChange: (Dp) -> Unit,
    onWidthChangeFinished: (Dp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    val latestWidth = rememberUpdatedState(width)
    val latestMin = rememberUpdatedState(minWidth)
    val latestMax = rememberUpdatedState(maxWidth)
    val latestChange = rememberUpdatedState(onWidthChange)
    val latestFinished = rememberUpdatedState(onWidthChangeFinished)
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val activeColor = MaterialTheme.colorScheme.primary
    val active = hovered || dragging

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(DesktopPanelHandleWidth)
            .pointerHoverIcon(horizontalResizePointerIcon())
            .hoverable(interactionSource)
            .pointerInput(Unit) {
                var current = latestWidth.value
                detectDragGestures(
                    onDragStart = {
                        current = latestWidth.value
                        dragging = true
                    },
                    onDragEnd = {
                        dragging = false
                        latestFinished.value(current)
                    },
                    onDragCancel = { dragging = false },
                ) { change, dragAmount ->
                    change.consume()
                    val deltaDp = with(density) { dragAmount.x.toDp() }
                    // 手柄在面板左侧：向左拖动（负位移）使面板变宽。
                    current = (current - deltaDp).coerceIn(latestMin.value, latestMax.value)
                    latestChange.value(current)
                }
            }
            .drawBehind {
                val lineWidth = if (active) 2.dp.toPx() else 1.dp.toPx()
                val x = size.width - lineWidth / 2f
                drawLine(
                    color = if (active) activeColor else lineColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = lineWidth,
                )
            },
    )
}
