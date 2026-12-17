package dev.follow.music.ui.lyrics

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.follow.music.core.LyricLine
import kotlin.math.max

/** 单行歌词的排版结果与关键纵向位置，供完整布局与胶囊预览共用。 */
internal class LyricRowParts(
    val layout: TextLayoutResult,
    val translation: TextLayoutResult?,
    val speakerLayout: TextLayoutResult?,
    val textTopPx: Float,
    val contentHeightPx: Float,
    val backingLayout: TextLayoutResult?,
    val backingLeftPx: Float,
    val backingOpenHeightPx: Float,
)

/** 主歌词的文本样式：字重与对齐随行状态变化，字号与行高恒定。 */
internal fun lyricBaseStyle(style: LyricStyle, weight: FontWeight, textAlign: TextAlign) = TextStyle(
    fontFamily = style.fontFamily,
    fontSize = style.fontSize,
    lineHeight = style.lineHeight,
    fontWeight = weight,
    textAlign = textAlign,
)

/** 和声/对唱副行的文本样式。 */
internal fun lyricBackingStyle(style: LyricStyle) = TextStyle(
    fontFamily = style.fontFamily,
    fontSize = style.backingFontSize,
    lineHeight = style.backingLineHeight,
    fontWeight = style.inactiveWeight,
    textAlign = TextAlign.End,
)

/** 右对齐行必须把布宽约束死，否则文本布局宽度只包内容，TextAlign.End 看不出效果。 */
internal fun lyricLineConstraints(widthPx: Int, alignRight: Boolean): Constraints {
    val width = widthPx.coerceAtLeast(1)
    return if (alignRight) {
        Constraints(minWidth = width, maxWidth = width)
    } else {
        Constraints(maxWidth = width)
    }
}

/**
 * 单行歌词测量器：完整歌词布局与胶囊预览都通过它测量当前行，
 * 保证折行宽度、字重回退、标签与副行间距只有一套规则。
 */
// 视口与胶囊预览共用单行排版规则，禁止按缩放字号重排
// agents see: .agents/memories/codes/ui-PlayerScreen.md#胶囊上的歌词预览
internal class LyricRowMeasurer(
    private val measurer: TextMeasurer,
    private val style: LyricStyle,
    private val widthPx: Int,
    density: Density,
    weights: Pair<FontWeight, FontWeight> = style.inactiveWeight to style.activeWeight,
) {
    val gapPx = with(density) { style.lineGap.toPx() }
    val lineHeightPx = with(density) { style.lineHeight.toPx() }
    val translationGapPx = with(density) { style.translationGap.toPx() }
    val backingGapPx = with(density) { style.backingGap.toPx() }
    val speakerGapPx = with(density) { style.speakerGap.toPx() }
    val backingLeftPx = widthPx * style.backingIndentFraction

    private val translationStyle = TextStyle(
        fontFamily = style.fontFamily,
        fontSize = style.translationFontSize,
        lineHeight = style.translationLineHeight,
        fontWeight = FontWeight.Normal,
    )
    private val baseStartStyle = lyricBaseStyle(style, weights.first, TextAlign.Start)
    private val baseEndStyle = lyricBaseStyle(style, weights.first, TextAlign.End)
    private val translationStart = translationStyle.copy(textAlign = TextAlign.Start)
    private val translationEnd = translationStyle.copy(textAlign = TextAlign.End)
    private val backingStyle = lyricBackingStyle(style)
    private val speakerStyle = TextStyle(
        fontFamily = style.fontFamily,
        fontSize = style.speakerFontSize,
        lineHeight = style.speakerLineHeight,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Start,
    )
    private val backingMaxWidth = (widthPx - backingLeftPx).toInt().coerceAtLeast(1)
    private val backingConstraints = Constraints(
        minWidth = backingMaxWidth,
        maxWidth = backingMaxWidth,
    )

    fun measureRow(
        line: LyricLine,
        backingLine: LyricLine?,
        alignRight: Boolean,
    ): LyricRowParts {
        val constraints = lyricLineConstraints(widthPx, alignRight)
        val layout = measurer.measure(
            text = line.text,
            style = if (alignRight) baseEndStyle else baseStartStyle,
            constraints = constraints,
        )
        val translation = line.translation?.takeIf { it.isNotBlank() }?.let { text ->
            measurer.measure(
                text = text,
                style = if (alignRight) translationEnd else translationStart,
                constraints = constraints,
            )
        }
        val speakerLayout = line.speaker
            ?.takeIf { line.speakerMarked }
            ?.let { speaker ->
                measurer.measure(
                    text = speaker,
                    style = speakerStyle,
                    constraints = Constraints(),
                )
            }
        val textTopPx = if (speakerLayout != null) {
            speakerLayout.size.height.toFloat() + speakerGapPx
        } else {
            0f
        }
        var contentHeight = textTopPx + layout.size.height.toFloat()
        if (translation != null) {
            contentHeight += translationGapPx + translation.size.height
        }
        val backingLayout = backingLine?.let { backing ->
            measurer.measure(
                text = backing.text,
                style = backingStyle,
                constraints = backingConstraints,
            )
        }
        val backingOpenHeight = if (backingLayout != null) {
            backingGapPx + backingLayout.size.height.toFloat()
        } else {
            0f
        }
        return LyricRowParts(
            layout = layout,
            translation = translation,
            speakerLayout = speakerLayout,
            textTopPx = textTopPx,
            contentHeightPx = contentHeight,
            backingLayout = backingLayout,
            backingLeftPx = backingLeftPx,
            backingOpenHeightPx = backingOpenHeight,
        )
    }

    fun measureActiveVariant(
        line: LyricLine,
        baseLayout: TextLayoutResult,
        alignRight: Boolean,
    ): TextLayoutResult? {
        val bold = measurer.measure(
            text = line.text,
            style = lyricBaseStyle(
                style = style,
                weight = style.activeWeight,
                textAlign = if (alignRight) TextAlign.End else TextAlign.Start,
            ),
            constraints = lyricLineConstraints(widthPx, alignRight),
        )
        return bold.takeIf { it.lineCount == baseLayout.lineCount }
    }
}

/**
 * 歌词的静态排版结果。
 *
 * 和声/对唱副行不单独成行：它们排在主行下方，副行展开时才占高度；
 * 前奏与间奏的圆点行同样静态不占高度，成为当前行时才由绘制层动画开辟空间。
 * 宽度与歌词内容不变时只测量一次；滚动、缩放、透明度都由绘制阶段处理，
 * 因此播放过程中不会触发重新排版。
 */
class LyricLayout private constructor(
    val lines: List<LyricLine>,
    val rows: List<RowSpec>,
    val contentHeightPx: Float,
    val widthPx: Int,
    val style: LyricStyle,
    val density: Density,
) {

    /**
     * 一行显示内容：主歌词行（可带一条和声副行或圆点行）。
     *
     * 圆点行没有文字排版，[lineIndex] 为 -1；[gap] 非空即圆点行。
     * [backingLayout] 非空表示主行下方挂着一条和声/对唱副行。
     */
    class RowSpec(
        val lineIndex: Int,
        val gap: LyricGap?,
        val layout: TextLayoutResult?,
        val translation: TextLayoutResult?,
        /** 副行在原歌词列表里的下标；没有时为 -1。 */
        val backingLineIndex: Int,
        val backingLayout: TextLayoutResult?,
        /** 副行左边界：按缩进比例右对齐排版，右侧贴齐主行行尾。 */
        val backingLeftPx: Float,
        /** 副行展开时额外占用的高度：主副行间距加副行高度。 */
        val backingOpenHeightPx: Float,
        /** 该行内容高度，不含行后间距；圆点行取一行的行高。 */
        val contentHeightPx: Float,
        /** 对唱歌手小标签的排版；无标签或非标记行为 null。 */
        val speakerLayout: TextLayoutResult?,
        /** 主行文字相对行顶的纵偏移：有歌手标签时为标签高度加间距。 */
        val textTopPx: Float,
        /** 对唱右声部行：主行与译文右对齐，小标签也靠右。 */
        val alignRight: Boolean,
        /** 该行静态占用高度，含行后间距；圆点行静态不占位。 */
        val heightPx: Float,
        /** 圆点行完全展开时开辟的高度；歌词行等于 [heightPx]。 */
        val openHeightPx: Float,
        val topPx: Float,
        /** 该行开始发声的时间；带副行时取主副行中更早的一个。 */
        val startMs: Long,
        /** 该行结束发声的时间；带副行时取主副行中更晚的一个。 */
        val endMs: Long,
    ) {
        val isGap: Boolean get() = gap != null
        val hasBacking: Boolean get() = backingLayout != null
    }

    /** 当前时间落在哪一行；圆点行在间隔内优先于前一行，早于首行时停在第一行。 */
    fun rowAtTime(timeMs: Long): Int {
        if (rows.isEmpty()) return 0

        var low = 0
        var high = rows.lastIndex
        var result = 0
        while (low <= high) {
            val mid = (low + high) / 2
            if (rows[mid].startMs <= timeMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    /** 画布纵坐标（已含滚动偏移）落在哪一行。 */
    fun rowAtY(yPx: Float): Int? {
        if (rows.isEmpty()) return null

        var low = 0
        var high = rows.lastIndex
        while (low <= high) {
            val mid = (low + high) / 2
            val row = rows[mid]
            when {
                yPx < row.topPx -> high = mid - 1
                yPx > row.topPx + row.heightPx -> low = mid + 1
                else -> return mid
            }
        }
        return null
    }

    /**
     * 当前行的加粗变体。
     *
     * 加粗后字形变宽，折行数可能与基线不同；一旦不同就放弃加粗，
     * 以保证行高与位置不因高亮状态而跳动。圆点行没有文字，直接返回 null。
     */
    fun activeVariant(
        measurer: TextMeasurer,
        rowIndex: Int,
        style: LyricStyle,
    ): TextLayoutResult? {
        val row = rows.getOrNull(rowIndex) ?: return null
        val line = lines.getOrNull(row.lineIndex) ?: return null
        val spec = row.layout ?: return null

        val bold = measurer.measure(
            text = line.text,
            style = lyricBaseStyle(
                style = style,
                weight = style.activeWeight,
                textAlign = if (row.alignRight) TextAlign.End else TextAlign.Start,
            ),
            constraints = lyricLineConstraints(widthPx, row.alignRight),
        )

        return bold.takeIf { it.lineCount == spec.lineCount }
    }

    /** 让指定行停在视口内 [alignFraction] 位置所需的滚动量。 */
    fun targetScrollPx(rowIndex: Int, viewportPx: Float, alignFraction: Float): Float {
        val row = rows.getOrNull(rowIndex) ?: return 0f
        val anchor = viewportPx * alignFraction
        val desired = row.topPx + row.contentHeightPx / 2f - anchor
        val maxScroll = max(0f, contentHeightPx - viewportPx)
        return desired.coerceIn(0f, maxScroll)
    }

    companion object {
        fun measure(
            measurer: TextMeasurer,
            lines: List<LyricLine>,
            widthPx: Int,
            density: Density,
            style: LyricStyle,
            weights: Pair<FontWeight, FontWeight> = style.inactiveWeight to style.activeWeight,
        ): LyricLayout {
            val kit = LyricRowMeasurer(measurer, style, widthPx, density, weights)
            val rightAlignedSpeakers = duetRightAlignedSpeakers(lines)

            val entries = groupLyricEntries(lines)
            val spans = entries.map { (mainIndex, backingIndex) ->
                val main = lines[mainIndex]
                val backing = lines.getOrNull(backingIndex)
                if (backing == null) {
                    LyricSpan(startMs = main.startMs, endMs = main.endMs)
                } else {
                    LyricSpan(
                        startMs = minOf(main.startMs, backing.startMs),
                        endMs = maxOf(main.endMs, backing.endMs),
                    )
                }
            }
            val gaps = lyricGapsForSpans(spans)

            val rows = mutableListOf<RowSpec>()
            var cursor = 0f
            var gapCursor = 0

            for ((entryIndex, entry) in entries.withIndex()) {
                while (gapCursor < gaps.size && gaps[gapCursor].beforeLine == entryIndex) {
                    val gap = gaps[gapCursor]
                    // 圆点行平时不占高度，否则没有间奏的歌也会在行间留出空档；
                    // 展开高度交给绘制层在当前行落在间隔里时动画开辟。
                    rows += RowSpec(
                        lineIndex = -1,
                        gap = gap,
                        layout = null,
                        translation = null,
                        backingLineIndex = -1,
                        backingLayout = null,
                        backingLeftPx = 0f,
                        backingOpenHeightPx = 0f,
                        contentHeightPx = kit.lineHeightPx,
                        speakerLayout = null,
                        textTopPx = 0f,
                        alignRight = false,
                        heightPx = 0f,
                        openHeightPx = kit.lineHeightPx + kit.gapPx,
                        topPx = cursor,
                        startMs = gap.startMs,
                        endMs = gap.endMs,
                    )
                    gapCursor++
                }

                val mainIndex = entry.first
                val line = lines[mainIndex]
                val alignRight = rightAlignedSpeakers.contains(line.speaker)
                val backingIndex = entry.second
                val parts = kit.measureRow(
                    line = line,
                    backingLine = lines.getOrNull(backingIndex),
                    alignRight = alignRight,
                )

                rows += RowSpec(
                    lineIndex = mainIndex,
                    gap = null,
                    layout = parts.layout,
                    translation = parts.translation,
                    backingLineIndex = backingIndex,
                    backingLayout = parts.backingLayout,
                    backingLeftPx = parts.backingLeftPx,
                    backingOpenHeightPx = parts.backingOpenHeightPx,
                    contentHeightPx = parts.contentHeightPx,
                    speakerLayout = parts.speakerLayout,
                    textTopPx = parts.textTopPx,
                    alignRight = alignRight,
                    heightPx = parts.contentHeightPx + kit.gapPx,
                    openHeightPx = parts.contentHeightPx + kit.gapPx,
                    topPx = cursor,
                    startMs = spans[entryIndex].startMs,
                    endMs = spans[entryIndex].endMs,
                )
                cursor += parts.contentHeightPx + kit.gapPx
            }

            return LyricLayout(
                lines = lines,
                rows = rows,
                contentHeightPx = cursor,
                widthPx = widthPx,
                style = style,
                density = density,
            )
        }
    }
}

/**
 * 在后台线程完成整份歌词的排版。
 *
 * TextMeasurer 自带缓存并非线程安全，这里用独立的测量器在后台线程算出只读结果，
 * 主线程复用时不再触碰字体解析与逐行排版；首次使用内置可变字体的解包与解析也在后台完成。
 */
internal fun measureLyricLayoutOffMain(
    fontFamilyResolver: FontFamily.Resolver,
    localeList: LocaleList,
    lines: List<LyricLine>,
    widthPx: Int,
    density: Density,
    layoutDirection: LayoutDirection,
    style: LyricStyle,
): LyricLayout {
    val measurer = TextMeasurer(
        fontFamilyResolver,
        localeList,
        density,
        layoutDirection,
        4,
    )
    return LyricLayout.measure(
        measurer = measurer,
        lines = lines,
        widthPx = widthPx,
        density = density,
        style = style,
    )
}

/**
 * 按对唱声部分配右对齐歌手。
 *
 * 主唱永远居左：显式带「主唱」的角色名、没有前缀的行（隐式主唱）都算主唱；
 * 两者都没有时，第一位出现的歌手当主唱。其余歌手按首次出现顺序交替，
 * 第一位居右、第二位居左，依次类推——突然出现的「歌曲家：」不会占用主唱的左位。
 */
internal fun duetRightAlignedSpeakers(lines: List<LyricLine>): Set<String> {
    val leadKeys = mutableSetOf<String>()
    val orderedSpeakers = mutableListOf<String?>()
    val seenSpeakers = mutableSetOf<String>()
    for (line in lines) {
        if (line.isBacking) continue
        val speaker = line.speaker?.takeIf { it.isNotBlank() }
        if (speaker == null) {
            leadKeys += IMPLICIT_LEAD
            continue
        }
        if (isLeadRole(speaker)) leadKeys += speaker
        if (seenSpeakers.add(speaker)) orderedSpeakers += speaker
    }
    if (leadKeys.isEmpty()) {
        orderedSpeakers.firstOrNull()?.let { leadKeys += it }
    }
    val right = mutableSetOf<String>()
    var guestIndex = 0
    for (speaker in orderedSpeakers) {
        if (speaker == null || speaker in leadKeys) continue
        if (guestIndex % 2 == 0) right += speaker
        guestIndex++
    }
    return right
}

/**
 * 把歌词行按主行分组：紧跟主行的和声行排在主行下方，不单独成行。
 *
 * 首行就是和声行时没有可挂的主行，按普通行处理；
 * 连续多条和声行只保留最后一条（与 AMLL 的分组行为一致）。
 */
internal fun groupLyricEntries(lines: List<LyricLine>): List<Pair<Int, Int>> {
    val entries = mutableListOf<Pair<Int, Int>>()
    for ((index, line) in lines.withIndex()) {
        if (line.isBacking && entries.isNotEmpty()) {
            entries[entries.lastIndex] = entries.last().first to index
        } else {
            entries += index to -1
        }
    }
    return entries
}

/**
 * 胶囊歌词预览的当前主行下标。
 *
 * 选行规则与歌词页的 RowSpec.rowAtTime 一致：和声行归到所挂主行，
 * 组内时间按主副行合并后的最早起点计算；首行之前停在第 0 行，
 * 与 currentLineIndex 的默认规则一致。
 */
internal fun currentLyricMainLineIndex(lines: List<LyricLine>, timeMs: Long): Int {
    if (lines.isEmpty()) return -1

    val entries = groupLyricEntries(lines)
    var result = 0
    var low = 0
    var high = entries.lastIndex
    while (low <= high) {
        val middle = (low + high) / 2
        val (mainIndex, backingIndex) = entries[middle]
        val mainStart = lines[mainIndex].startMs
        val backing = lines.getOrNull(backingIndex)
        val start = if (backing == null) mainStart else minOf(mainStart, backing.startMs)
        if (start <= timeMs) {
            result = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return entries[result].first
}

private const val IMPLICIT_LEAD = "\u0000implicit-lead"

private fun isLeadRole(speaker: String): Boolean =
    speaker.filterNot { it.isWhitespace() }.contains("主唱")
