package dev.follow.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

/**
 * 应用未取到封面时的种子色。取自 Follow 桌面版的紫灰色调，保证首屏与后续封面配色同族。
 */
val DefaultSeedColor = Color(0xFF9C8CD8)

/**
 * 深色优先的主题外壳。
 *
 * 配色由封面主色经 HCT 生成（Material Color Utilities 的 TonalSpot 调色板），
 * 动效统一使用 M3 Expressive 的弹簧方案（见 [FollowMotion]），不叠加缓动曲线。
 * Compose Multiplatform 的 material3 尚未公开 MotionScheme，弹簧值自行持有。
 */
@Composable
fun FollowTheme(
    seedColor: Color = DefaultSeedColor,
    content: @Composable () -> Unit,
) {
    val colorScheme = rememberDynamicColorScheme(
        seedColor = seedColor,
        isDark = true,
        isAmoled = false,
        style = PaletteStyle.TonalSpot,
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FollowTypography,
        shapes = FollowShapes,
        content = content,
    )
}

/** 便捷读取当前配色，避免每个文件重复 import MaterialTheme。 */
val currentColorScheme: ColorScheme
    @Composable get() = MaterialTheme.colorScheme
