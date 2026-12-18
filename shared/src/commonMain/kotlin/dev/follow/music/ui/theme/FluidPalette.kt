package dev.follow.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs

/** 流体背景使用的三个颜色槽位。 */
enum class FluidSlot { Lead, Accent, Base }

/**
 * 流体背景的一套配色。
 *
 * 与配色方案的角色定义无关，按封面取色的选择顺序分配：
 * 主色占大部分面积，次色用于错开色相，基底色用于限制画面明度。
 */
@Immutable
data class FluidColors(
    val lead: Color,
    val accent: Color,
    val base: Color,
) {
    fun of(slot: FluidSlot): Color = when (slot) {
        FluidSlot.Lead -> lead
        FluidSlot.Accent -> accent
        FluidSlot.Base -> base
    }
}

/**
 * 当前曲目的流体配色。
 *
 * 优先使用封面取到的色相；不足三个时由已有色相派生。
 * 只有封面没有可取颜色时才全部使用主题色，因为主题色可能来自系统壁纸或预设方案，
 * 与当前封面无关。
 */
@Composable
fun rememberFluidColors(palette: ArtworkPalette): FluidColors {
    val scheme = MaterialTheme.colorScheme
    val fallback = remember(scheme) {
        FluidColors(
            lead = scheme.primary,
            accent = scheme.tertiary,
            base = scheme.secondary,
        )
    }

    return remember(palette, fallback) {
        val swatches = palette.swatches
        if (swatches.isEmpty()) {
            fallback
        } else {
            val lead = refineFluidColor(swatches[0])
            FluidColors(
                lead = lead,
                accent = swatches.getOrNull(1)?.let(::refineFluidColor)
                    ?: lerp(lead, Color.White, DerivedAccentLift),
                base = swatches.getOrNull(2)?.let(::refineFluidColor)
                    ?: lerp(lead, Color.Black, DerivedBaseDrop),
            )
        }
    }
}

/** 按槽位逐一插值，使换曲时背景从旧封面的配色过渡到新封面的配色。 */
fun lerpFluidColors(from: FluidColors, to: FluidColors, fraction: Float): FluidColors = FluidColors(
    lead = lerp(from.lead, to.lead, fraction),
    accent = lerp(from.accent, to.accent, fraction),
    base = lerp(from.base, to.base, fraction),
)

// 取色明度跨度过大，直接使用会发白或变灰
// agents see: .agents/memories/codes/ui-Theme.md#流体色场为何要校色
/**
 * 将封面 swatch 校正到适合暗色背景的范围。
 *
 * 封面高光与浅色背景的饱和度偏低，直接使用会发白；此处提高饱和度下限并
 * 限制明度上下限，色相保持不变，使背景仍能对应封面颜色。
 */
fun refineFluidColor(color: Color): Color {
    val hsl = rgbToHsl(color.red, color.green, color.blue)
    return hslToColor(
        hue = hsl[0],
        saturation = hsl[1].coerceAtLeast(FluidMinSaturation),
        lightness = hsl[2].coerceIn(FluidMinLightness, FluidMaxLightness),
    )
}

/** 饱和度下限；低于该值时暗色背景上无法分辨色相。 */
private const val FluidMinSaturation = 0.45f

/** 明度下限；低于该值时柔光会被主题遮罩遮挡而难以看清。 */
private const val FluidMinLightness = 0.32f

/** 明度上限；高于该值时柔光会降低文字可读性。 */
private const val FluidMaxLightness = 0.58f

/** 只取到一种颜色时，次色向白色插值的比例。 */
private const val DerivedAccentLift = 0.22f

/** 只取到一种颜色时，基底色向黑色插值的比例。 */
private const val DerivedBaseDrop = 0.26f

/**
 * sRGB 转 HSL。
 *
 * 各分量与返回值均取 0..1，色相按一周归一化，便于直接参与插值与范围限制。
 * 无彩色（红绿蓝相等）时色相与饱和度都返回 0，由调用方按需调整。
 */
internal fun rgbToHsl(red: Float, green: Float, blue: Float): FloatArray {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val lightness = (max + min) / 2f
    val delta = max - min

    if (delta == 0f) return floatArrayOf(0f, 0f, lightness)

    // 明度偏离中位越远，相同色差对应的饱和度越高。
    val saturation = delta / (1f - abs(2f * lightness - 1f))

    val hue = when (max) {
        red -> ((green - blue) / delta).mod(6f)
        green -> (blue - red) / delta + 2f
        else -> (red - green) / delta + 4f
    } / 6f

    return floatArrayOf(hue, saturation.coerceIn(0f, 1f), lightness)
}

/** 将 HSL 转换为 sRGB，各分量取值 0..1。 */
internal fun hslToColor(hue: Float, saturation: Float, lightness: Float): Color {
    val chroma = (1f - abs(2f * lightness - 1f)) * saturation
    val sector = hue.mod(1f) * 6f
    val second = chroma * (1f - abs(sector.mod(2f) - 1f))
    val (red, green, blue) = when (sector.toInt()) {
        0 -> Triple(chroma, second, 0f)
        1 -> Triple(second, chroma, 0f)
        2 -> Triple(0f, chroma, second)
        3 -> Triple(0f, second, chroma)
        4 -> Triple(second, 0f, chroma)
        else -> Triple(chroma, 0f, second)
    }
    val match = lightness - chroma / 2f
    return Color(
        red = (red + match).coerceIn(0f, 1f),
        green = (green + match).coerceIn(0f, 1f),
        blue = (blue + match).coerceIn(0f, 1f),
    )
}
