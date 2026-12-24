package dev.follow.music.platform

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import dev.follow.music.core.AppLog
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val SAMPLE_INTERVAL_MS = 1_000L

/**
 * 把当前 Activity 的窗口交给性能采样器。
 *
 * 由 MainActivity 在 onCreate/onDestroy 中调用；只在真正开启采样时才注册帧回调。
 */
object PerformanceWindowMonitor {
    fun attach(window: Window) = PerformanceMonitor.attachWindow(window)

    fun detach(window: Window) = PerformanceMonitor.detachWindow(window)
}

actual object PerformanceMonitor {

    private val mutableMetrics = MutableStateFlow(PerformanceMetrics())
    actual val metrics: StateFlow<PerformanceMetrics> = mutableMetrics.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var window: Window? = null
    private var listenerInstalled = false
    private var loggingEnabled = false
    private var overlayEnabled = false
    private var sampling = false

    private var targetFrameMs = 16.67f
    private var frameCount = 0
    private var totalFrameNs = 0L
    private var maxFrameNs = 0L
    private var jankFrames = 0
    private var lastSampleAtMs = 0L
    private var lastCpuMs = 0L

    private val frameListener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        if (!sampling) return@OnFrameMetricsAvailableListener
        val durationNs = metrics.getMetric(FrameMetrics.TOTAL_DURATION).coerceAtLeast(0L)
        val durationMs = durationNs / 1_000_000f
        frameCount += 1
        totalFrameNs += durationNs
        if (durationNs > maxFrameNs) maxFrameNs = durationNs
        if (durationMs > targetFrameMs) jankFrames += 1
    }

    private val sampleTask = object : Runnable {
        override fun run() {
            if (!sampling) return
            sample()
            handler.postDelayed(this, SAMPLE_INTERVAL_MS)
        }
    }

    actual fun setEnabled(loggingEnabled: Boolean, overlayEnabled: Boolean) {
        handler.post {
            this.loggingEnabled = loggingEnabled
            this.overlayEnabled = overlayEnabled
            if (loggingEnabled || overlayEnabled) {
                startSampling()
            } else {
                stopSampling()
            }
        }
    }

    internal fun attachWindow(window: Window) {
        handler.post {
            if (this.window === window) return@post
            removeFrameListener()
            this.window = window
            targetFrameMs = frameTargetMs(window)
            if (sampling) installFrameListener()
        }
    }

    internal fun detachWindow(window: Window) {
        handler.post {
            if (this.window !== window) return@post
            removeFrameListener()
            this.window = null
        }
    }

    private fun startSampling() {
        if (sampling) return
        sampling = true
        resetCounters()
        lastSampleAtMs = SystemClock.elapsedRealtime()
        lastCpuMs = Process.getElapsedCpuTime()
        installFrameListener()
        handler.removeCallbacks(sampleTask)
        handler.postDelayed(sampleTask, SAMPLE_INTERVAL_MS)
    }

    private fun stopSampling() {
        if (!sampling) return
        sampling = false
        handler.removeCallbacks(sampleTask)
        removeFrameListener()
        resetCounters()
    }

    private fun resetCounters() {
        frameCount = 0
        totalFrameNs = 0L
        maxFrameNs = 0L
        jankFrames = 0
    }

    private fun installFrameListener() {
        val current = window ?: return
        if (listenerInstalled) return
        current.addOnFrameMetricsAvailableListener(frameListener, handler)
        listenerInstalled = true
    }

    private fun removeFrameListener() {
        if (!listenerInstalled) return
        val current = window
        runCatching { current?.removeOnFrameMetricsAvailableListener(frameListener) }
        listenerInstalled = false
    }

    private fun sample() {
        val now = SystemClock.elapsedRealtime()
        val elapsed = (now - lastSampleAtMs).coerceAtLeast(1L)
        val frames = frameCount
        val avgFrameMs = if (frames > 0) totalFrameNs / frames / 1_000_000f else 0f
        val maxFrameMs = maxFrameNs / 1_000_000f
        val fps = frames * 1000f / elapsed
        val cpuNow = Process.getElapsedCpuTime()
        val cpuPercent = (cpuNow - lastCpuMs).coerceAtLeast(0L) * 100f / elapsed
        val memoryMb = processMemoryMb()
        val metrics = PerformanceMetrics(
            fps = fps,
            avgFrameMs = avgFrameMs,
            maxFrameMs = maxFrameMs,
            jankFrames = jankFrames,
            memoryMb = memoryMb,
            cpuPercent = cpuPercent,
        )
        mutableMetrics.value = metrics
        if (loggingEnabled) {
            AppLog.info(
                "perf",
                String.format(
                    Locale.US,
                    "fps=%.1f avgFrameMs=%.1f maxFrameMs=%.1f jankFrames=%d memoryMb=%.0f cpuPercent=%.1f",
                    fps,
                    avgFrameMs,
                    maxFrameMs,
                    jankFrames,
                    memoryMb,
                    cpuPercent,
                ),
            )
        }
        resetCounters()
        lastSampleAtMs = now
        lastCpuMs = cpuNow
    }

    @Suppress("DEPRECATION")
    private fun frameTargetMs(window: Window): Float {
        val refreshRate = runCatching { window.windowManager.defaultDisplay.refreshRate }
            .getOrNull()
            ?: 60f
        return 1000f / refreshRate.coerceIn(30f, 240f)
    }

    private fun processMemoryMb(): Float = runCatching {
        val context = AppContextHolder.context
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return 0f
        val infos = activityManager.getProcessMemoryInfo(intArrayOf(Process.myPid()))
        val pssKb = infos.firstOrNull()?.totalPss ?: 0
        pssKb / 1024f
    }.getOrDefault(0f)
}
