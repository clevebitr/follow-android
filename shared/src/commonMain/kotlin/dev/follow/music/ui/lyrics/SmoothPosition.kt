package dev.follow.music.ui.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos

/**
 * 把播放器两三百毫秒一次的位置回调插值成逐帧时间。
 *
 * 逐字点亮依赖连续的时间轴，直接使用播放器位置会让高亮一格格跳；
 * 这里以最近一次位置为锚点，按屏幕刷新率外推，位置跳动过大时重新锚定。
 */
@Composable
fun rememberSmoothPosition(positionMs: Long, isPlaying: Boolean): State<Long> {
    val state = remember { mutableLongStateOf(positionMs) }

    LaunchedEffect(positionMs, isPlaying) {
        if (!isPlaying) {
            state.longValue = positionMs
            return@LaunchedEffect
        }

        var anchorMs = positionMs
        var anchorNanos = 0L
        var firstFrame = true

        while (true) {
            withFrameNanos { frameNanos ->
                if (firstFrame) {
                    anchorNanos = frameNanos
                    firstFrame = false
                }

                val elapsedMs = (frameNanos - anchorNanos) / 1_000_000L
                val predicted = anchorMs + elapsedMs

                // 与真实位置偏离超过 250ms 说明发生了拖动或缓冲，立即重新对齐。
                state.longValue = if (kotlin.math.abs(predicted - positionMs) > 250L) {
                    anchorMs = positionMs
                    anchorNanos = frameNanos
                    positionMs
                } else {
                    predicted
                }
            }
        }
    }

    return state
}
