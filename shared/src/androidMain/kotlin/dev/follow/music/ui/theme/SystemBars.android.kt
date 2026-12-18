package dev.follow.music.ui.theme

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

/**
 * Android 侧实现：更新系统栏样式与窗口底色。
 *
 * 仅当上下文能追溯到 Activity 时执行；预览等没有 Activity 的场景直接跳过。
 * 窗口底色只在明暗切换时更新：换曲时取色板会有轻微变化，若每次都更新会反复重设系统栏。
 */
@Composable
actual fun systemBars(isDark: Boolean, background: Color) {
    val activity = LocalContext.current.findComponentActivity() ?: return
    LaunchedEffect(isDark) {
        val scrim = AndroidColor.TRANSPARENT
        val style = if (isDark) {
            SystemBarStyle.dark(scrim)
        } else {
            SystemBarStyle.light(scrim, scrim)
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        activity.window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
