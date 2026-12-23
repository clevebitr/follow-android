package dev.follow.music.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 桌面端的悬浮歌词入口。
 *
 * 桌面端没有系统授权概念，权限恒为已授予；浮层窗口由入口组合观察 [running] 创建与销毁。
 * 样式与位置变化直接由状态驱动重绘，不需要额外的刷新调用。
 */
actual object FloatingLyricsHost {

    /** 浮层窗口是否应当显示；入口界面读取这份状态决定是否创建窗口。 */
    var running by mutableStateOf(false)
        private set

    private var error by mutableStateOf<String?>(null)

    actual fun overlayPermissionGranted(): Boolean = true

    actual fun openOverlayPermissionSettings() = Unit

    actual fun start(): Boolean {
        error = null
        running = true
        return true
    }

    actual fun stop() {
        running = false
    }

    actual fun refresh() = Unit

    actual fun isRunning(): Boolean = running

    actual fun lastError(): String? = error
}
