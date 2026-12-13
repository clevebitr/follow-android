package dev.follow.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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

// 动态配色在后台线程生成，避免换曲时卡住入场动画
// agents see: .agents/memories/codes/ui-Theme.md#动态配色不要在组合期生成
/**
 * 深色优先的主题外壳。
 *
 * 配色由封面主色经 HCT 生成（Material Color Utilities 的 TonalSpot 调色板），
 * 动效统一使用 M3 Expressive 的弹簧方案（见 [FollowMotion]），不叠加缓动曲线。
 *
 * 调色板生成放到后台线程：一次换曲就要重算四十来个颜色，
 * 在主线程算会让播放页的入场动画掉帧，而配色差半帧到达没人看得出来。
 */
@Composable
fun FollowTheme(
    seedColor: Color = DefaultSeedColor,
    content: @Composable () -> Unit,
) {
    val fallback = rememberDynamicColorScheme(
        seedColor = DefaultSeedColor,
        isDark = true,
        isAmoled = false,
        style = PaletteStyle.TonalSpot,
    )

    val colorScheme by produceState(initialValue = fallback, key1 = seedColor) {
        value = if (seedColor == DefaultSeedColor) {
            fallback
        } else {
            withContext(Dispatchers.Default) {
                dynamicColorScheme(
                    seedColor = seedColor,
                    isDark = true,
                    isAmoled = false,
                    style = PaletteStyle.TonalSpot,
                )
            }
        }
    }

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
