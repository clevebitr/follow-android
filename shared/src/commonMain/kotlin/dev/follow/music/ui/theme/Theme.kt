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
 * 应用未取到封面时使用的种子色，沿用 Follow 桌面版的紫灰色调，使首屏配色与后续封面配色接近。
 */
val DefaultSeedColor = Color(0xFF9C8CD8)

/** 当前主题是否为深色，供背景遮罩等不读取配色方案的地方判断明暗。 */
val LocalIsDarkTheme = staticCompositionLocalOf { true }

/** 便捷读取当前明暗状态，避免每个文件重复读取 CompositionLocal。 */
val currentIsDarkTheme: Boolean
    @Composable get() = LocalIsDarkTheme.current

// 动态配色需要在后台线程生成
// agents see: .agents/memories/codes/ui-Theme.md#动态配色不要在组合期生成
/**
 * 主题外壳。
 *
 * 明暗由 [AppearanceSettings.themeMode] 解析：跟随系统时读取系统的深色开关，
 * 显式指定浅色或深色时不受系统影响。三种配色来源（见 [ColorSource]）都基于
 * 解析出的明暗状态取色，因此同一套种子色在浅色和深色下各生成一套 Material 配色。
 * 动效统一使用 M3 Expressive 的弹簧方案（见 [FollowMotion]），不叠加缓动曲线。
 *
 * 调色板在后台线程生成：一次换曲需要重算约 40 个颜色，
 * 在主线程计算会导致播放页的入场动画掉帧，而配色延迟半帧到达对显示没有明显影响。
 * 系统取色与预制方案只替换约 40 个颜色常量，不需要额外线程。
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

    // 系统配色只需构造一次：它只随壁纸与明暗变化，不必在每次组合时重建约 40 个颜色。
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
        // 系统栏与窗口底色跟随应用内解析出的明暗状态，而非系统的深色开关。
        systemBars(isDark = dark, background = colorScheme.surface)
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FollowTypography,
            shapes = FollowShapes,
            content = content,
        )
    }
}

/** 便捷读取当前配色方案，避免每个文件重复导入 MaterialTheme。 */
val currentColorScheme: ColorScheme
    @Composable get() = MaterialTheme.colorScheme
