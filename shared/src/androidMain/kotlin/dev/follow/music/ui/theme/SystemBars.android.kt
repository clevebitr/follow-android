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
 * Android 侧：重设系统栏样式与窗口底色。
 *
 * 只有上下文能追溯到 Activity 时才执行；预览等没有 Activity 的场景直接跳过。
 * 窗口底色只随明暗切换同步：取色板换曲时会轻微变化，跟着改会每次换曲都重设系统栏。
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
