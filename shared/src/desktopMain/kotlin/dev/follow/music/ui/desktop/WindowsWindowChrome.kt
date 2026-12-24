package dev.follow.music.ui.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import dev.follow.music.core.AppLog
import java.awt.MouseInfo
import java.awt.Window

/**
 * Windows 窗口外观与拖拽的原生调用封装。
 *
 * 圆角只在 Windows 11 上请求系统绘制，Windows 10 保持直角；
 * 标题栏拖拽在独立线程轮询光标位置并直接移动原生窗口，不经过 AWT 事件队列与重组，
 * 拖动时窗口能紧跟鼠标。
 * 非 Windows 平台或原生调用失败时全部保持无操作。
 */
internal object WindowsWindowChrome {

    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    /** 是否支持原生拖拽循环；其它平台由标题栏用指针位移移动窗口。 */
    internal val supportsNativeDrag: Boolean get() = isWindows

    private val isWindows11: Boolean by lazy {
        if (!isWindows) {
            false
        } else {
            val name = System.getProperty("os.name").orEmpty()
            if (name.contains("Windows 11", ignoreCase = true)) {
                true
            } else {
                (readWindowsBuild() ?: 0) >= Windows11FirstBuild
            }
        }
    }

    private interface User32 : Library {
        fun GetAsyncKeyState(vKey: Int): Short
        fun SetWindowPos(hwnd: Pointer, after: Pointer?, x: Int, y: Int, cx: Int, cy: Int, flags: Int): Boolean
    }

    private interface DwmApi : Library {
        fun DwmSetWindowAttribute(hwnd: Pointer, attribute: Int, value: IntByReference, size: Int): Int
    }

    private val user32: User32? by lazy {
        if (isWindows) runCatching { Native.load("user32", User32::class.java) }.getOrNull() else null
    }
    private val dwmapi: DwmApi? by lazy {
        if (isWindows) runCatching { Native.load("dwmapi", DwmApi::class.java) }.getOrNull() else null
    }

    /**
     * 在 Windows 11 上请求系统为无边框窗口绘制圆角并同步边框明暗；Windows 10 保持直角。
     *
     * 不修改窗口样式：加上可调整边框样式会让 DWM 多算一圈不可见边框，圆角与内容之间露出空隙。
     */
    fun applySystemFrame(window: Window, dark: Boolean) {
        if (!isWindows11) return
        val hwnd = hwndOf(window) ?: return
        val dwm = dwmapi ?: return
        runCatching {
            // DWMWA_WINDOW_CORNER_PREFERENCE = 33，DWMWCP_ROUND = 2
            dwm.DwmSetWindowAttribute(hwnd, 33, IntByReference(2), 4)
        }
        runCatching {
            // DWMWA_USE_IMMERSIVE_DARK_MODE = 20
            dwm.DwmSetWindowAttribute(hwnd, 20, IntByReference(if (dark) 1 else 0), 4)
        }
    }

    /**
     * 开始一次标题栏拖拽：在独立线程轮询光标位置，用 SetWindowPos 直接移动原生窗口。
     *
     * 松开鼠标左键或窗口被销毁时结束；拖动期间不更新 Compose 状态，避免重组拖慢移动。
     */
    fun beginDragLoop(window: Window) {
        val hwnd = hwndOf(window) ?: return
        val api = user32 ?: return
        val startCursor = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return
        val startX = window.x
        val startY = window.y
        Thread({
            runCatching {
                while (isLeftButtonDown(api) && window.isDisplayable) {
                    val cursor = MouseInfo.getPointerInfo()?.location
                    if (cursor == null) {
                        Thread.sleep(DragPollIntervalMs)
                        continue
                    }
                    val dx = cursor.x - startCursor.x
                    val dy = cursor.y - startCursor.y
                    api.SetWindowPos(
                        hwnd,
                        null,
                        startX + dx,
                        startY + dy,
                        0,
                        0,
                        // SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE
                        0x0001 or 0x0004 or 0x0010,
                    )
                    Thread.sleep(DragPollIntervalMs)
                }
            }.onFailure { error ->
                AppLog.warn("window", "标题栏拖拽失败：${error.message}")
            }
        }, "window-drag").start()
    }

    private fun isLeftButtonDown(api: User32): Boolean {
        // GetAsyncKeyState 最高位为 1 表示按键当前处于按下状态。
        val state = runCatching { api.GetAsyncKeyState(LeftButtonVirtualKey) }.getOrDefault(0)
        return (state.toInt() and 0x8000) != 0
    }

    private fun hwndOf(window: Window): Pointer? =
        runCatching { Native.getWindowPointer(window) }.getOrNull()

    /** 读取注册表中的系统构建号；读取失败时返回 null，按 Windows 10 处理。 */
    private fun readWindowsBuild(): Int? {
        val process = runCatching {
            ProcessBuilder(
                "reg",
                "query",
                "HKLM\\SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion",
                "/v",
                "CurrentBuildNumber",
            ).redirectErrorStream(true).start()
        }.getOrNull() ?: return null
        val output = runCatching {
            process.inputStream.bufferedReader().use { it.readText() }
        }.getOrDefault("")
        runCatching { process.waitFor() }
        val match = Regex("""CurrentBuildNumber\s+REG_SZ\s+(\d+)""").find(output) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    private const val Windows11FirstBuild = 22000
    private const val LeftButtonVirtualKey = 0x01
    private const val DragPollIntervalMs = 8L
}
