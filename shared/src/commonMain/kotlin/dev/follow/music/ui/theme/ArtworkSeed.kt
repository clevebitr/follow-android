package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 一次封面取色的产物。
 *
 * 动态配色与流体背景共用这次解码与调色板分析：种子色交给 M3 生成整套色板，
 * 色相列表留给背景的柔光。色相列表可以少于三个 —— 灰白封面挑不出足够的可用色相，
 * 此时由 [rememberFluidColors] 按槽位逐个回落，而不是让背景借用主题色。
 */
data class ArtworkPalette(
    val seed: Color,
    val swatches: List<Color>,
)

// 取色只做一次，配色与背景共用同一份结果
// agents see: .agents/memories/codes/ui-Theme.md#封面取色只跑一次
/**
 * 从封面取色：一次解码、一次调色板分析，同时产出配色种子与背景色相。
 *
 * 取色需要解码图片，属于平台能力；取不到时种子色回落到品牌色，色相列表为空。
 */
@Composable
expect fun rememberArtworkPalette(url: String?, fallbackSeed: Color = DefaultSeedColor): ArtworkPalette

/**
 * 当前曲目的取色结果。
 *
 * 取色未完成或失败时保持空色相，背景据此回落到主题色，
 * 因此背景不需要知道取色的加载状态。
 */
val LocalArtworkPalette = compositionLocalOf { ArtworkPalette(DefaultSeedColor, emptyList()) }
