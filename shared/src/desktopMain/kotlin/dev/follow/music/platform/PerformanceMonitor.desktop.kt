package dev.follow.music.platform

import dev.follow.music.core.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.management.ManagementFactory
import java.util.Locale

private const val SAMPLE_INTERVAL_MS = 1_000L
private const val JANK_FRAME_MS = 25f

/**
 * 桌面端性能采样：由界面帧回调累计帧间隔，每秒汇总 FPS、帧耗时、卡顿与内存/CPU。
 *
 * 只有性能日志或应用内叠加层开启时才采样；两个开关都关闭后停止采样线程与帧计数。
 */
actual object PerformanceMonitor {

    private val mutableMetrics = MutableStateFlow(PerformanceMetrics())
    actual val metrics: StateFlow<PerformanceMetrics> = mutableMetrics.asStateFlow()

    private val lock = Any()
    private var loggingEnabled = false
    private var overlayEnabled = false
    @Volatile
    private var sampling = false
    @Volatile
    private var counting = false
    private var sampler: Thread? = null

    private var frameCount = 0
    private var totalFrameNs = 0L
    private var maxFrameNs = 0L
    private var jankFrames = 0
    private var lastFrameNs = 0L
    private var lastSampleAtMs = 0L
    private var lastCpuNs = 0L

    /** 由界面帧回调调用：累计帧间隔；未开启采样时直接返回。 */
    internal fun recordFrame(frameTimeNanos: Long) {
        if (!counting) return
        synchronized(lock) {
            val delta = if (lastFrameNs == 0L) 0L else (frameTimeNanos - lastFrameNs).coerceAtLeast(0L)
            lastFrameNs = frameTimeNanos
            frameCount += 1
            totalFrameNs += delta
            if (delta > maxFrameNs) maxFrameNs = delta
            if (delta / 1_000_000f > JANK_FRAME_MS) jankFrames += 1
        }
    }

    internal fun isSampling(): Boolean = counting

    actual fun setEnabled(loggingEnabled: Boolean, overlayEnabled: Boolean) {
        synchronized(lock) {
            this.loggingEnabled = loggingEnabled
            this.overlayEnabled = overlayEnabled
        }
        if (loggingEnabled || overlayEnabled) startSampling() else stopSampling()
    }

    private fun startSampling() {
        synchronized(lock) {
            if (sampling) return
            sampling = true
            counting = true
            frameCount = 0
            totalFrameNs = 0L
            maxFrameNs = 0L
            jankFrames = 0
            lastFrameNs = 0L
            lastSampleAtMs = System.nanoTime() / 1_000_000L
            lastCpuNs = processCpuNanos()
        }
        sampler = Thread({
            while (sampling) {
                runCatching { Thread.sleep(SAMPLE_INTERVAL_MS) }
                if (!sampling) break
                runCatching { sample() }
            }
        }, "perf-sampler").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopSampling() {
        synchronized(lock) {
            if (!sampling) return
            sampling = false
            counting = false
            sampler?.interrupt()
            sampler = null
            frameCount = 0
            totalFrameNs = 0L
            maxFrameNs = 0L
            jankFrames = 0
            lastFrameNs = 0L
        }
        mutableMetrics.value = PerformanceMetrics()
    }

    private fun sample() {
        val nowMs = System.nanoTime() / 1_000_000L
        val frames: Int
        val avgFrameMs: Float
        val maxFrameMs: Float
        val jank: Int
        val elapsed: Long
        synchronized(lock) {
            elapsed = (nowMs - lastSampleAtMs).coerceAtLeast(1L)
            frames = frameCount
            avgFrameMs = if (frames > 0) totalFrameNs / frames / 1_000_000f else 0f
            maxFrameMs = maxFrameNs / 1_000_000f
            jank = jankFrames
            frameCount = 0
            totalFrameNs = 0L
            maxFrameNs = 0L
            jankFrames = 0
            lastSampleAtMs = nowMs
        }
        val fps = frames * 1000f / elapsed
        val cpuNow = processCpuNanos()
        val previousCpuNs = synchronized(lock) { lastCpuNs.also { lastCpuNs = cpuNow } }
        val cpuPercent = (cpuNow - previousCpuNs).coerceAtLeast(0L) * 100f / (elapsed * 1_000_000f)
        val memoryMb = processMemoryMb()
        mutableMetrics.value = PerformanceMetrics(
            fps = fps,
            avgFrameMs = avgFrameMs,
            maxFrameMs = maxFrameMs,
            jankFrames = jank,
            memoryMb = memoryMb,
            cpuPercent = cpuPercent,
        )
        val writeLog = synchronized(lock) { loggingEnabled }
        if (writeLog) {
            AppLog.info(
                "perf",
                String.format(
                    Locale.US,
                    "fps=%.1f avgFrameMs=%.1f maxFrameMs=%.1f jankFrames=%d memoryMb=%.0f cpuPercent=%.1f",
                    fps,
                    avgFrameMs,
                    maxFrameMs,
                    jank,
                    memoryMb,
                    cpuPercent,
                ),
            )
        }
    }

    private fun processMemoryMb(): Float = runCatching {
        val runtime = Runtime.getRuntime()
        (runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)
    }.getOrDefault(0f)

    private fun processCpuNanos(): Long = runCatching {
        val bean = ManagementFactory.getOperatingSystemMXBean()
        if (bean is com.sun.management.OperatingSystemMXBean) bean.processCpuTime else 0L
    }.getOrDefault(0L)
}
