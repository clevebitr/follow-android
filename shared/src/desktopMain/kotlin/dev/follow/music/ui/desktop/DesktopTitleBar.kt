package dev.follow.music.ui.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import dev.follow.music.ui.theme.currentIsDarkTheme
import java.awt.Point
import java.awt.Window
import kotlin.math.roundToInt

/** 标题栏高度。 */
val DesktopTitleBarHeight: Dp = 40.dp

/**
 * 应用样式的自定义标题栏。
 *
 * 窗口设为无边框后由本组件提供标题、拖拽区域与最小化、最大化、关闭按钮；
 * 背景与文字颜色取自当前主题，双击标题区域切换最大化状态。
 */
@Composable
fun DesktopTitleBar(
    window: Window,
    windowState: WindowState,
    onCloseRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val maximized = windowState.placement == WindowPlacement.Maximized
    val dark = currentIsDarkTheme
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)

    // 窗口显示后再设置系统圆角与边框明暗，此时原生窗口句柄已创建。
    LaunchedEffect(window, dark) {
        withFrameNanos { }
        withContext(Dispatchers.IO) { WindowsWindowChrome.applySystemFrame(window, dark) }
    }
    val toggleMaximize = {
        windowState.placement = if (maximized) {
            WindowPlacement.Floating
        } else {
            WindowPlacement.Maximized
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(DesktopTitleBarHeight)
            .background(MaterialTheme.colorScheme.surface)
            .drawBehind {
                val y = size.height - 1f
                drawLine(dividerColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            // 拖动与双击共用同一手势循环：分开两个检测器时点击检测会消费按下事件，拖拽无法启动。
            .pointerInput(maximized) {
                var lastTapAt = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slopChange = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                    }
                    if (slopChange != null) {
                        if (!maximized) {
                            if (WindowsWindowChrome.supportsNativeDrag) {
                                WindowsWindowChrome.beginDragLoop(window)
                            }
                        }
                        // Windows 用原生拖拽循环；其它平台按指针位移直接移动窗口。
                        drag(slopChange.id) { change ->
                            if (!maximized && !WindowsWindowChrome.supportsNativeDrag) {
                                val delta = change.positionChange()
                                window.location = Point(
                                    window.x + delta.x.roundToInt(),
                                    window.y + delta.y.roundToInt(),
                                )
                            }
                            change.consume()
                        }
                    } else {
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapAt <= 400L) {
                                toggleMaximize()
                                lastTapAt = 0L
                            } else {
                                lastTapAt = now
                            }
                        }
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Follow",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.End) {
            WindowControlButton(
                contentDescription = "最小化",
                onClick = { windowState.isMinimized = true },
                glyph = { color -> MinimizeGlyph(color) },
            )
            WindowControlButton(
                contentDescription = if (maximized) "还原" else "最大化",
                onClick = toggleMaximize,
                glyph = { color -> MaximizeGlyph(color = color, restored = maximized) },
            )
            WindowControlButton(
                contentDescription = "关闭",
                onClick = onCloseRequest,
                danger = true,
                glyph = { color -> CloseGlyph(color) },
            )
        }
    }
}

/** 窗口控制按钮：悬停显示浅色底，关闭按钮悬停显示红色底。 */
@Composable
private fun WindowControlButton(
    contentDescription: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    glyph: @Composable (Color) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val container = when {
        hovered && danger -> CloseHoverColor
        hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val glyphColor = if (hovered && danger) Color.White else MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .width(46.dp)
            .height(DesktopTitleBarHeight)
            .background(container)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        glyph(glyphColor)
    }
}

@Composable
private fun MinimizeGlyph(color: Color) {
    Canvas(Modifier.size(10.dp)) {
        val y = size.height / 2f
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
    }
}

@Composable
private fun MaximizeGlyph(color: Color, restored: Boolean) {
    Canvas(Modifier.size(10.dp)) {
        val stroke = Stroke(width = 1.dp.toPx())
        if (restored) {
            // 还原：两个错开的方框。
            val offset = 2.dp.toPx()
            drawRect(
                color = color,
                topLeft = Offset(0f, offset),
                size = Size(size.width - offset, size.height - offset),
                style = stroke,
            )
            drawRect(
                color = color,
                topLeft = Offset(offset, 0f),
                size = Size(size.width - offset, size.height - offset),
                style = stroke,
            )
        } else {
            drawRect(color = color, style = stroke)
        }
    }
}

@Composable
private fun CloseGlyph(color: Color) {
    Canvas(Modifier.size(10.dp)) {
        val stroke = 1.dp.toPx()
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width, 0f),
            end = Offset(0f, size.height),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** 关闭按钮悬停时的系统红色。 */
private val CloseHoverColor = Color(0xFFC42B1C)
