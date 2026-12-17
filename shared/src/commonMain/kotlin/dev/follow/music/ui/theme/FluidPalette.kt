package dev.follow.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs

/** 流体背景的三个色相槽位。 */
enum class FluidSlot { Lead, Accent, Base }

/**
 * 流体背景的一套配色。
 *
 * 与配色方案的角色无关，只按封面取色的挑选顺序到位：
 * 主色承担大半面积，次色错开色相，基底色限制画面的明度。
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
 * 有封面色相就按封面来，色相不足三个时用已有色相派生，
 * 主题色只在封面一色都挑不出来时整组顶替 —— 主题可能来自系统壁纸或预制方案，
 * 混进色场会让背景和当前封面失去关系。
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

/** 按槽位逐一插值：换曲时色场从旧封面色过渡到新封面色。 */
fun lerpFluidColors(from: FluidColors, to: FluidColors, fraction: Float): FluidColors = FluidColors(
    lead = lerp(from.lead, to.lead, fraction),
    accent = lerp(from.accent, to.accent, fraction),
    base = lerp(from.base, to.base, fraction),
)

// 封面上取到的 swatch 明度跨度太大，直接铺会发白或变灰
// agents see: .agents/memories/codes/ui-Theme.md#流体色场为何要校色
/**
 * 把封面 swatch 校正到适合暗色背景的区间。
 *
 * 封面上的高光与浅色背景饱和度偏低，直接铺开会发白；
 * 这里统一抬高饱和度下限、夹住明度上限，色相保持不变，
 * 因此背景仍然认得出取自哪张封面，而不是变成一块装饰色。
 */
fun refineFluidColor(color: Color): Color {
    val hsl = rgbToHsl(color.red, color.green, color.blue)
    return hslToColor(
        hue = hsl[0],
        saturation = hsl[1].coerceAtLeast(FluidMinSaturation),
        lightness = hsl[2].coerceIn(FluidMinLightness, FluidMaxLightness),
    )
}

/** 饱和度下限：再低于此值，色场在暗色背景上就看不出色相。 */
private const val FluidMinSaturation = 0.45f

/** 明度窗口的下沿：低于它柔光会被主题遮罩盖住后看不清。 */
private const val FluidMinLightness = 0.32f

/** 明度窗口的上沿：高于它柔光会把文字压得看不清。 */
private const val FluidMaxLightness = 0.58f

/** 只取到一色时，次色向白色抬升的幅度。 */
private const val DerivedAccentLift = 0.22f

/** 只取到一色时，基底色向黑色压低的幅度。 */
private const val DerivedBaseDrop = 0.26f

/**
 * sRGB 转 HSL。
 *
 * 三个分量与返回值都取 0..1：色相按一圈归一，便于直接参与插值与夹取。
 * 无彩色（红绿蓝相等）时色相返回 0，饱和度返回 0，由调用方按需抬高。
 */
internal fun rgbToHsl(red: Float, green: Float, blue: Float): FloatArray {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val lightness = (max + min) / 2f
    val delta = max - min

    if (delta == 0f) return floatArrayOf(0f, 0f, lightness)

    // 明度偏离中位越远，同样的色差对应的饱和度越高，分母随之收窄。
    val saturation = delta / (1f - abs(2f * lightness - 1f))

    val hue = when (max) {
        red -> ((green - blue) / delta).mod(6f)
        green -> (blue - red) / delta + 2f
        else -> (red - green) / delta + 4f
    } / 6f

    return floatArrayOf(hue, saturation.coerceIn(0f, 1f), lightness)
}

/** HSL 转回 sRGB，分量同样取 0..1。 */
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
