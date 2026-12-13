package dev.follow.music.ui.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * 把播放器每 120 毫秒一次的位置回调插值成逐帧时间。
 *
 * 逐字点亮依赖连续的时间轴，直接使用播放器位置会让高亮一格格跳；
 * 这里以最近一次位置为锚点，按屏幕刷新率外推，位置跳动过大时重新锚定。
 *
 * 位置以函数传入而不是值：外推循环每帧自己取一次最新位置，
 * 否则外层每刷新一次位置就要重组合一遍整棵歌词树。
 */
@Composable
fun rememberSmoothPosition(position: () -> Long, isPlaying: Boolean): State<Long> {
    val state = remember { mutableLongStateOf(position()) }
    val latest = rememberUpdatedState(position)

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            // 暂停时也要跟随拖动跳转，因此轮询而不是只读一次。
            while (true) {
                state.longValue = latest.value()
                delay(PAUSED_POLL_MS)
            }
        }

        var anchorMs = latest.value()
        var anchorNanos = 0L
        var firstFrame = true

        while (true) {
            withFrameNanos { frameNanos ->
                if (firstFrame) {
                    anchorNanos = frameNanos
                    firstFrame = false
                }

                val actual = latest.value()
                val predicted = anchorMs + (frameNanos - anchorNanos) / 1_000_000L

                // 与真实位置偏离超过 250ms 说明发生了拖动或缓冲，立即重新对齐。
                state.longValue = if (abs(predicted - actual) > MAX_DRIFT_MS) {
                    anchorMs = actual
                    anchorNanos = frameNanos
                    actual
                } else {
                    predicted
                }
            }
        }
    }

    return state
}

private const val MAX_DRIFT_MS = 250L

/** 暂停时的位置轮询间隔；人眼对停着的歌词不敏感，取 200 毫秒。 */
private const val PAUSED_POLL_MS = 200L
