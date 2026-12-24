package dev.follow.music.platform

import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

/** 一次性能采样的结果，供性能日志与应用内叠加层使用。 */
data class PerformanceMetrics(
    val fps: Float = 0f,
    val avgFrameMs: Float = 0f,
    val maxFrameMs: Float = 0f,
    val jankFrames: Int = 0,
    val memoryMb: Float = 0f,
    val cpuPercent: Float = 0f,
) {
    /** 叠加层显示的两行紧凑文本。 */
    val overlayText: String
        get() = "FPS ${fps.oneDecimal()} · 帧 ${avgFrameMs.oneDecimal()}/${maxFrameMs.oneDecimal()}ms\n" +
            "卡顿 $jankFrames · 内存 ${memoryMb.roundToInt()}MB · CPU ${cpuPercent.oneDecimal()}%"
}

private fun Float.oneDecimal(): String {
    val scaled = (this * 10f).roundToInt()
    return "${scaled / 10}.${abs(scaled % 10)}"
}

// 采样仅在性能开关开启时运行
// agents see: .agents/memories/codes/ui-DebugPanel.md#性能采样与叠加层
/**
 * 性能指标采样入口。
 *
 * 只有调试面板的性能日志或应用内叠加层打开时才启动采样；两个开关都关闭后停止监听，
 * 不影响发布包运行。Android 侧的帧数据来自 Window 的 FrameMetrics。
 */
expect object PerformanceMonitor {
    val metrics: StateFlow<PerformanceMetrics>

    fun setEnabled(loggingEnabled: Boolean, overlayEnabled: Boolean)
}
