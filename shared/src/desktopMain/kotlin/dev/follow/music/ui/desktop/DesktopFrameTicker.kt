package dev.follow.music.ui.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import dev.follow.music.platform.PerformanceMonitor
import kotlinx.coroutines.delay

/** 桌面端帧回调：性能采样开启时每帧上报时间戳，关闭时空闲等待，不持续请求帧。 */
@Composable
fun DesktopFrameTicker() {
    LaunchedEffect(Unit) {
        while (true) {
            if (PerformanceMonitor.isSampling()) {
                withFrameNanos { frameTime -> PerformanceMonitor.recordFrame(frameTime) }
            } else {
                delay(250L)
            }
        }
    }
}
