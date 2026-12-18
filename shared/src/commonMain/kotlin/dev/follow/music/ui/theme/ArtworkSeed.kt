package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 一次封面取色的结果。
 *
 * 动态配色与流体背景共用同一次解码和调色板分析：种子色供 Material 3 生成整套色板，
 * 色相列表供背景生成渐变。色相列表可能少于三个，缺少的槽位由 [rememberFluidColors]
 * 从已有色相派生，完全没有色相时才使用主题色。
 */
data class ArtworkPalette(
    val seed: Color,
    val swatches: List<Color>,
)

// 取色只做一次，配色与背景共用同一份结果
// agents see: .agents/memories/codes/ui-Theme.md#封面取色只跑一次
/**
 * 从封面取色，一次解码与调色板分析同时得到配色种子和背景色相。
 *
 * 取色依赖平台的图片解码能力；取不到颜色时种子色使用 [fallbackSeed]，色相列表为空。
 */
@Composable
expect fun rememberArtworkPalette(url: String?, fallbackSeed: Color = DefaultSeedColor): ArtworkPalette

/**
 * 当前曲目的取色结果。
 *
 * 取色未完成或失败时色相列表为空，背景会使用主题色，
 * 因此背景不需要读取取色的加载状态。
 */
val LocalArtworkPalette = compositionLocalOf { ArtworkPalette(DefaultSeedColor, emptyList()) }
