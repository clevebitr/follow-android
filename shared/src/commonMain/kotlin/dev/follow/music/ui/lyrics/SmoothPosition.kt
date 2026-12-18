package dev.follow.music.ui.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 把播放器每 120 毫秒一次的位置回调插值成逐帧时间。
 *
 * 逐字点亮依赖连续的时间轴，直接使用播放器位置会让高亮逐格跳动。这里以最近一次真实位置为锚点
 * 按帧外推，并在三类情况下重新锚定：真实位置向前超过阈值、明确往回跳、[anchorKey] 变化
 * （歌词偏移调整、换曲）。
 *
 * 播放中的输出保持单调：真实位置小幅落后于外推值时保持不变，等它追上，
 * 否则播放器抖动会让已点亮的字回退。
 *
 * 位置以函数传入而不是值：外推循环每帧自行读取最新位置，
 * 否则外层每刷新一次位置就要重组整棵歌词树。
 *
 * 状态写入限制在 60fps：120Hz 屏幕逐帧写入会让重绘次数翻倍。
 */
// 播放中的位置外推必须单调，不得回退
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#平滑位置不回退
@Composable
fun rememberSmoothPosition(
    position: () -> Long,
    isPlaying: Boolean,
    anchorKey: Any? = null,
    /** 页面是否可见：不可见时暂停外推与轮询，避免后台持续驱动歌词重组与重绘。 */
    active: () -> Boolean = { true },
): State<Long> {
    val state = remember { mutableLongStateOf(position()) }
    val latest = rememberUpdatedState(position)
    val latestActive = rememberUpdatedState(active)

    LaunchedEffect(isPlaying, anchorKey) {
        // 可见性在副作用中通过快照流监听，不在组合阶段读取页面状态；
        // 切换页面只停止本层的外推，不重组整棵歌词树。
        snapshotFlow { latestActive.value() }
            .distinctUntilChanged()
            .collectLatest { activeNow ->
                if (!activeNow) return@collectLatest
                if (!isPlaying) {
                    // 暂停与拖动期间位置由用户决定，逐次跟随即可，不做外推。
                    while (true) {
                        state.longValue = latest.value()
                        delay(PAUSED_POLL_MS)
                    }
                }

                var anchorMs = latest.value()
                var anchorNanos = 0L
                var emitted = anchorMs
                var firstFrame = true
                var lastEmitNanos = Long.MIN_VALUE
                state.longValue = anchorMs

                while (true) {
                    withFrameNanos { frameNanos ->
                        if (firstFrame) {
                            anchorNanos = frameNanos
                            firstFrame = false
                        }

                        val actual = latest.value()
                        val predicted = anchorMs + (frameNanos - anchorNanos) / 1_000_000L
                        val ahead = actual - anchorMs

                        when {
                            // 播放器明显往回跳：拖动进度条或歌词偏移变更，如实跟随。
                            ahead < -REWIND_JUMP_MS -> {
                                anchorMs = actual
                                anchorNanos = frameNanos
                                emitted = actual
                            }

                            // 外推落后于真实位置：向前对齐，不产生回退。
                            ahead > MAX_DRIFT_MS -> {
                                anchorMs = actual
                                anchorNanos = frameNanos
                                if (actual > emitted) emitted = actual
                            }

                            else -> if (predicted > emitted) emitted = predicted
                        }

                        // 按帧时钟限制写入频率：高刷新率屏幕隔一帧写一次，60Hz 屏幕逐帧写入。
                        if (lastEmitNanos == Long.MIN_VALUE ||
                            frameNanos - lastEmitNanos >= MIN_EMIT_INTERVAL_NANOS
                        ) {
                            state.longValue = emitted
                            lastEmitNanos = frameNanos
                        }
                    }
                }
            }
    }

    return state
}

/** 外推与真实位置允许的最大偏差；超过则视为播放器跳变并重新锚定。 */
private const val MAX_DRIFT_MS = 250L

/** 判定为「明确往回跳」的最小幅度，小于它的回退都按抖动处理。 */
private const val REWIND_JUMP_MS = 1_000L

/** 暂停时的位置轮询间隔；拖动进度条时位置由外部连续写入，间隔过大会让歌词逐格追赶。 */
private const val PAUSED_POLL_MS = 16L

/** 状态写入的最小间隔：120Hz 屏幕两帧写入一次，限制在 60fps。 */
private const val MIN_EMIT_INTERVAL_NANOS = 15_000_000L
