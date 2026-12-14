package dev.follow.music.ui.lyrics

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import dev.follow.music.core.LyricLine
import kotlin.math.max

/**
 * 歌词的静态排版结果。
 *
 * 宽度与歌词内容不变时只测量一次；滚动、缩放、透明度都由绘制阶段处理，
 * 因此播放过程中不会触发重新排版。
 */
class LyricLayout private constructor(
    val lines: List<LyricLine>,
    val specs: List<LineSpec>,
    val contentHeightPx: Float,
    val widthPx: Int,
) {

    class LineSpec(
        val layout: TextLayoutResult,
        val translation: TextLayoutResult?,
        val heightPx: Float,
        val topPx: Float,
    ) {
        val textHeightPx: Float get() = layout.size.height.toFloat()
    }

    /** 当前时间对应的行下标；早于首行时停在 0。 */
    fun indexAtTime(timeMs: Long): Int {
        if (specs.isEmpty()) return 0

        var low = 0
        var high = lines.lastIndex
        var result = 0
        while (low <= high) {
            val mid = (low + high) / 2
            if (lines[mid].startMs <= timeMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    /** 画布纵坐标（已含滚动偏移）落在哪一行。 */
    fun indexAtY(yPx: Float): Int? {
        if (specs.isEmpty()) return null

        var low = 0
        var high = specs.lastIndex
        while (low <= high) {
            val mid = (low + high) / 2
            val spec = specs[mid]
            when {
                yPx < spec.topPx -> high = mid - 1
                yPx > spec.topPx + spec.heightPx -> low = mid + 1
                else -> return mid
            }
        }
        return null
    }

    /**
     * 当前行的加粗变体。
     *
     * 加粗后字形变宽，折行数可能与基线不同；一旦不同就放弃加粗，
     * 以保证行高与位置不因高亮状态而跳动。
     */
    fun activeVariant(
        measurer: TextMeasurer,
        index: Int,
        style: LyricStyle,
    ): TextLayoutResult? {
        val line = lines.getOrNull(index) ?: return null
        val spec = specs.getOrNull(index) ?: return null

        val bold = measurer.measure(
            text = line.text,
            style = baseStyle(style, style.activeWeight),
            constraints = Constraints(maxWidth = widthPx.coerceAtLeast(1)),
        )

        return bold.takeIf { it.lineCount == spec.layout.lineCount }
    }

    /** 让指定行停在视口内 [alignFraction] 位置所需的滚动量。 */
    fun targetScrollPx(index: Int, viewportPx: Float, alignFraction: Float): Float {
        val spec = specs.getOrNull(index) ?: return 0f
        val anchor = viewportPx * alignFraction
        val desired = spec.topPx + spec.textHeightPx / 2f - anchor
        val maxScroll = max(0f, contentHeightPx - viewportPx)
        return desired.coerceIn(0f, maxScroll)
    }

    companion object {
        /** 主歌词的文本样式：只有字重随状态变化，字号与行高恒定。 */
        private fun baseStyle(style: LyricStyle, weight: FontWeight) = TextStyle(
            fontFamily = style.fontFamily,
            fontSize = style.fontSize,
            lineHeight = style.lineHeight,
            fontWeight = weight,
        )

        fun measure(
            measurer: TextMeasurer,
            lines: List<LyricLine>,
            widthPx: Int,
            density: Density,
            style: LyricStyle,
            weights: Pair<FontWeight, FontWeight> = style.inactiveWeight to style.activeWeight,
        ): LyricLayout {
            val baseStyle = baseStyle(style, weights.first)
            val translationStyle = TextStyle(
                fontFamily = style.fontFamily,
                fontSize = style.translationFontSize,
                lineHeight = style.translationLineHeight,
                fontWeight = FontWeight.Normal,
            )

            val constraints = Constraints(maxWidth = widthPx.coerceAtLeast(1))
            val gapPx = with(density) { style.lineGap.toPx() }
            val translationGapPx = with(density) { style.translationGap.toPx() }

            val specs = mutableListOf<LineSpec>()
            var cursor = 0f

            for (line in lines) {
                val layout = measurer.measure(text = line.text, style = baseStyle, constraints = constraints)
                val translation = line.translation?.takeIf { it.isNotBlank() }?.let { text ->
                    measurer.measure(text = text, style = translationStyle, constraints = constraints)
                }

                var height = layout.size.height.toFloat()
                if (translation != null) {
                    height += translationGapPx + translation.size.height
                }

                specs += LineSpec(
                    layout = layout,
                    translation = translation,
                    heightPx = height + gapPx,
                    topPx = cursor,
                )
                cursor += height + gapPx
            }

            return LyricLayout(
                lines = lines,
                specs = specs,
                contentHeightPx = cursor,
                widthPx = widthPx,
            )
        }
    }
}
