package dev.follow.music.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.rememberDynamicColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 应用未取到封面时的种子色。取自 Follow 桌面版的紫灰色调，保证首屏与后续封面配色同族。
 */
val DefaultSeedColor = Color(0xFF9C8CD8)

/** 当前主题是否深色；背景遮罩这类不读配色令牌的地方按它分档。 */
val LocalIsDarkTheme = staticCompositionLocalOf { true }

/** 便捷读取当前明暗，避免每个文件重复读 CompositionLocal。 */
val currentIsDarkTheme: Boolean
    @Composable get() = LocalIsDarkTheme.current

// 动态配色须在后台线程生成
// agents see: .agents/memories/codes/ui-Theme.md#动态配色不要在组合期生成
/**
 * 主题外壳。
 *
 * 明暗由 [AppearanceSettings.themeMode] 解析：跟随系统时读系统的深色开关，
 * 显式指定浅色或深色时不再受系统影响。三套配色来源（见 [ColorSource]）都在
 * 解析出的明暗档上取色，因此同一套种子色在浅色与深色下各有一套 Material 配色。
 * 动效统一使用 M3 Expressive 的弹簧方案（见 [FollowMotion]），不叠加缓动曲线。
 *
 * 调色板生成放到后台线程：一次换曲就要重算四十来个颜色，
 * 在主线程算会让播放页的入场动画掉帧，而配色差半帧到达没人看得出来。
 * 系统取色与预制方案都只有四十来个颜色的常量替换，不需要额外线程。
 */
@Composable
fun FollowTheme(
    appearance: AppearanceSettings = AppearanceSettings(),
    artworkSeed: Color = DefaultSeedColor,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance.themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val fallback = rememberDynamicColorScheme(
        seedColor = DefaultSeedColor,
        isDark = dark,
        isAmoled = false,
        style = PaletteStyle.TonalSpot,
    )

    // 系统配色一次构造即可：它只随壁纸与明暗变化，不必跟着每次组合重建四十来个颜色。
    val systemScheme = if (appearance.colorSource == ColorSource.System) {
        val provided = systemColorScheme(dark)
        remember(provided, dark) { provided }
    } else {
        null
    }
    val seed = when (appearance.colorSource) {
        ColorSource.Artwork -> artworkSeed
        ColorSource.Preset -> appearance.presetSeed
        ColorSource.System -> artworkSeed
    }

    val colorScheme by produceState(
        initialValue = systemScheme ?: fallback,
        key1 = appearance.colorSource,
        key2 = seed,
        key3 = dark,
    ) {
        value = when {
            appearance.colorSource == ColorSource.System && systemScheme != null -> systemScheme
            seed == DefaultSeedColor -> fallback
            else -> withContext(Dispatchers.Default) {
                dynamicColorScheme(
                    seedColor = seed,
                    isDark = dark,
                    isAmoled = false,
                    style = PaletteStyle.TonalSpot,
                )
            }
        }
    }

    CompositionLocalProvider(LocalIsDarkTheme provides dark) {
        // 系统栏与窗口底色跟着应用内解析出的明暗走，不跟系统深色开关走。
        systemBars(isDark = dark, background = colorScheme.surface)
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FollowTypography,
            shapes = FollowShapes,
            content = content,
        )
    }
}

/** 便捷读取当前配色，避免每个文件重复 import MaterialTheme。 */
val currentColorScheme: ColorScheme
    @Composable get() = MaterialTheme.colorScheme
