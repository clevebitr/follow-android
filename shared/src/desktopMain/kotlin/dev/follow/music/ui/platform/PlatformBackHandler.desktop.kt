package dev.follow.music.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import dev.follow.music.ui.desktop.DesktopKeyDispatcher

/**
 * 桌面端返回处理：把回调注册到窗口级按键分发的返回栈。
 *
 * 桌面没有系统返回键，由 Esc 触发最近注册的回调；组合离开时自动注销，
 * 语义与 Android 的 BackHandler 一致。
 */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val latestOnBack = rememberUpdatedState(onBack)
    DisposableEffect(enabled) {
        if (!enabled) {
            onDispose {}
        } else {
            val entry: () -> Unit = { latestOnBack.value() }
            DesktopKeyDispatcher.pushBackHandler(entry)
            onDispose { DesktopKeyDispatcher.removeBackHandler(entry) }
        }
    }
}
