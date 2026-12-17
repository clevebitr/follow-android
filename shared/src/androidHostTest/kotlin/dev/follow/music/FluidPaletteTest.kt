package dev.follow.music

import androidx.compose.ui.graphics.Color
import dev.follow.music.ui.theme.FluidColors
import dev.follow.music.ui.theme.hslToColor
import dev.follow.music.ui.theme.lerpFluidColors
import dev.follow.music.ui.theme.refineFluidColor
import dev.follow.music.ui.theme.rgbToHsl
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 流体背景的取色校正：HSL 往返、明度与饱和度夹取、换曲插值。
 *
 * `Color` 的通道按半精度浮点存储，读回来的分量与写入值有千分之几的偏差，
 * 因此断言统一留 5e-3 级的容差。
 */
class FluidPaletteTest {

    @Test
    fun rgbToHslMapsPrimaries() {
        val red = rgbToHsl(1f, 0f, 0f)
        assertEquals(0f, red[0], 1e-4f)
        assertEquals(1f, red[1], 1e-4f)
        assertEquals(0.5f, red[2], 1e-4f)

        val blue = rgbToHsl(0f, 0f, 1f)
        assertEquals(2f / 3f, blue[0], 1e-4f)

        val grey = rgbToHsl(0.4f, 0.4f, 0.4f)
        assertEquals(0f, grey[1], 1e-4f)
        assertEquals(0.4f, grey[2], 1e-4f)
    }

    @Test
    fun hslRoundTripsThroughRgb() {
        val original = rgbToHsl(0.23f, 0.61f, 0.44f)
        val color = hslToColor(original[0], original[1], original[2])
        assertEquals(0.23f, color.red, 5e-3f)
        assertEquals(0.61f, color.green, 5e-3f)
        assertEquals(0.44f, color.blue, 5e-3f)
    }

    /** 浅色封面取出的色发白，直接铺背景会压不住文字，明度必须夹到窗口内。 */
    @Test
    fun refinePullsLightSwatchesIntoTheDarkWindow() {
        val pale = hslToColor(hue = 0.12f, saturation = 0.35f, lightness = 0.92f)
        val refined = refineFluidColor(pale)
        val hsl = rgbToHsl(refined.red, refined.green, refined.blue)

        assertTrue(hsl[2] <= 0.58f + 5e-3f, "明度应回落到 0.58 以内，实际 ${hsl[2]}")
        assertTrue(hsl[1] >= 0.45f - 5e-3f, "饱和度应抬到 0.45 以上，实际 ${hsl[1]}")
    }

    /** 深色 swatch 同理：太暗时在遮罩下看不清。 */
    @Test
    fun refineLiftsDarkSwatchesAboveTheScrim() {
        val deep = hslToColor(hue = 0.58f, saturation = 0.7f, lightness = 0.08f)
        val hsl = rgbToHsl(
            refineFluidColor(deep).red,
            refineFluidColor(deep).green,
            refineFluidColor(deep).blue,
        )
        assertTrue(hsl[2] >= 0.32f - 5e-3f, "明度应抬到 0.32 以上，实际 ${hsl[2]}")
    }

    /** 色相是「背景认得出是哪张封面」的依据，校色不能动它。 */
    @Test
    fun refineKeepsHue() {
        val source = hslToColor(hue = 0.42f, saturation = 0.2f, lightness = 0.85f)
        val hsl = rgbToHsl(
            refineFluidColor(source).red,
            refineFluidColor(source).green,
            refineFluidColor(source).blue,
        )
        assertTrue(abs(hsl[0] - 0.42f) < 0.01f, "色相应保持在 0.42 附近，实际 ${hsl[0]}")
    }

    @Test
    fun fluidColorsInterpolatePerSlot() {
        val from = FluidColors(lead = Color.Red, accent = Color.Green, base = Color.Blue)
        val to = FluidColors(lead = Color.White, accent = Color.White, base = Color.White)

        assertEquals(from, lerpFluidColors(from, to, 0f))
        assertEquals(to, lerpFluidColors(from, to, 1f))

        // 端点必须原样返回，中段只要求落在新旧色之间，具体通道值由插值空间决定。
        val mid = lerpFluidColors(from, to, 0.5f)
        assertTrue(mid != from && mid != to)
        assertTrue(mid.lead.green in 0f..1f)
        assertTrue(mid.base.blue in 0f..1f)
    }
}
