package dev.follow.music.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Android 侧：12 起用系统的深色取色板，更低的版本返回 null，由调用方回落。
 */
@Composable
actual fun systemColorScheme(): ColorScheme? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return dynamicDarkColorScheme(LocalContext.current)
}
