package dev.follow.music.ui.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.follow.music.platform.PerformanceMetrics
import dev.follow.music.platform.PerformanceMonitor
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import kotlin.math.roundToInt

private val OverlayMargin = 8.dp

/**
 * 应用内性能叠加层。
 *
 * 只在调试面板打开开关时显示；通过 StateFlow 订阅每秒采样结果，
 * 指标更新只重组叠加层自身。可拖动改变位置，点按折叠成小圆点。
 */
@Composable
fun PerformanceOverlay(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    if (!state.debugPerformance.overlayEnabled) return
    val metrics by PerformanceMonitor.metrics.collectAsState()
    OverlayHost(metrics = metrics, modifier = modifier)
}

@Composable
private fun OverlayHost(
    metrics: PerformanceMetrics,
    modifier: Modifier = Modifier,
) {
    var collapsed by remember { mutableStateOf(false) }
    var userOffset by remember { mutableStateOf<IntOffset?>(null) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val density = LocalDensity.current
        val marginPx = with(density) { OverlayMargin.roundToPx() }
        val containerWidth = constraints.maxWidth
        val containerHeight = constraints.maxHeight
        val maxX = (containerWidth - cardSize.width - marginPx).coerceAtLeast(marginPx)
        val maxY = (containerHeight - cardSize.height - marginPx).coerceAtLeast(marginPx)
        val defaultOffset = IntOffset(maxX, marginPx)
        fun clamp(position: IntOffset): IntOffset = IntOffset(
            position.x.coerceIn(marginPx, maxX),
            position.y.coerceIn(marginPx, maxY),
        )
        val currentOffset = clamp(userOffset ?: defaultOffset)

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { currentOffset }
                .onSizeChanged { if (it != cardSize) cardSize = it }
                .pointerInput(containerWidth, containerHeight, cardSize) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var total = Offset.Zero
                        var last = down.position
                        var dragged = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val delta = change.position - last
                            last = change.position
                            total += delta
                            if (!dragged && total.getDistance() > viewConfiguration.touchSlop) {
                                dragged = true
                            }
                            if (dragged) {
                                change.consume()
                                val base = clamp(userOffset ?: defaultOffset)
                                userOffset = clamp(
                                    IntOffset(
                                        (base.x + delta.x).roundToInt(),
                                        (base.y + delta.y).roundToInt(),
                                    ),
                                )
                            }
                        }
                        if (!dragged) collapsed = !collapsed
                    }
                },
        ) {
            if (collapsed) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = metrics.fps.roundToInt().toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                    )
                }
            } else {
                PerformanceOverlayCard(metrics = metrics)
            }
        }
    }
}

/** 叠加层显示的半透明圆角摘要条。 */
@Composable
private fun PerformanceOverlayCard(
    metrics: PerformanceMetrics,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(FollowRadius.medium))
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = metrics.overlayText,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}
