package dev.follow.music.ui.floating

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.follow.music.core.FloatingLyricsAlignment
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.LyricLine
import dev.follow.music.core.currentLineIndex
import dev.follow.music.core.floatingLyricsWindowAt
import dev.follow.music.ui.lyrics.charProgressTimes
import dev.follow.music.ui.lyrics.charSweep
import dev.follow.music.ui.lyrics.lineProgress
import dev.follow.music.ui.lyrics.sweepBands
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// 位置只进绘制、不进组合；预览与浮层共用同一套排版
// agents see: .agents/memories/codes/ui-FloatingLyricsCanvas.md#浮层画布的性能取舍
/**
 * 悬浮歌词的画布。
 *
 * 浮层与设置页的预览共用这一个组件：同一套排版与扫色，预览看到的就是屏幕上会看到的样子。
 *
 * 三条实现约束：
 *  1. 帧循环只写一个状态，且只被绘制阶段读取，位置推进因此只重画、不重组；
 *  2. 文字排版只按「歌词 + 样式 + 宽度 + 当前行」缓存，换行与测量只在必要时重做；
 *  3. 当前行按固定节拍轮询，行切换才会触发一次重组，行内推进完全走绘制。
 */
@Composable
fun FloatingLyricsCanvas(
    lines: List<LyricLine>,
    style: FloatingLyricsStyle,
    positionProvider: () -> Long,
    modifier: Modifier = Modifier,
    emptyText: String = "暂无歌词",
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 8)

    // 当前行只在跨行时才变，轮询节拍比帧率低两个数量级即可。
    val currentIndex by produceState(
        initialValue = if (lines.isEmpty()) -1 else currentLineIndex(lines, positionProvider()),
        lines,
        positionProvider,
    ) {
        while (lines.isNotEmpty()) {
            value = currentLineIndex(lines, positionProvider())
            delay(FloatingLinePollMs)
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = constraints.maxWidth.coerceAtLeast(1)

        val layout = remember(lines, style, maxWidthPx, currentIndex) {
            measureFloatingLyrics(
                measurer = measurer,
                lines = lines,
                style = style,
                currentIndex = currentIndex,
                maxWidthPx = maxWidthPx,
                density = density.density,
                emptyText = emptyText,
            )
        }

        // 帧时钟：只被 drawBehind 读，因此每帧只重画。
        val frameMs = remember { mutableLongStateOf(0L) }
        LaunchedEffect(Unit) {
            while (true) {
                withFrameNanos { nanos -> frameMs.longValue = nanos / 1_000_000L }
            }
        }

        val textColor = Color(style.textColorArgb)
        val highlightColor = Color(style.highlightColorArgb)
        val background = Color(style.backgroundArgb)
        val cornerRadiusPx = with(density) { style.cornerRadiusDp.dp.toPx() }
        val paddingHorizontalPx = with(density) { style.horizontalPaddingDp.dp.toPx() }
        val paddingVerticalPx = with(density) { style.verticalPaddingDp.dp.toPx() }

        Box(
            modifier = Modifier
                .size(
                    width = with(density) { layout.widthPx.toDp() },
                    height = with(density) { layout.heightPx.toDp() },
                )
                .drawBehind {
                    // 读一下帧时钟，让绘制在每帧都重算一次位置。
                    frameMs.longValue
                    val position = positionProvider()

                    if (style.backgroundAlpha > 0f) {
                        drawRoundRect(
                            color = background.copy(alpha = style.backgroundAlpha),
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                        )
                    }

                    for (row in layout.rows) {
                        val topLeft = Offset(paddingHorizontalPx, row.topPx)
                        if (row.isCurrent) {
                            drawSweptRow(
                                row = row,
                                position = position,
                                textColor = textColor,
                                highlightColor = highlightColor,
                                topLeft = topLeft,
                            )
                        } else {
                            drawText(
                                textLayoutResult = row.result,
                                color = textColor.copy(alpha = ContextLineAlpha),
                                topLeft = topLeft,
                            )
                        }
                    }
                },
        )
    }
}

/** 当前行轮询节拍：只用来判断有没有跨行，180ms 足够跟手。 */
private const val FloatingLinePollMs = 180L

/** 上下文行比当前行淡，视线才会落在正在唱的那一句。 */
private const val ContextLineAlpha = 0.62f

/** 擦色边界的羽化宽度。 */
private const val SweepFeatherDp = 6f

/** 上下文行的字号比例。 */
private const val ContextLineScale = 0.84f

/** 行间距。 */
private const val LineGapDp = 4f

private class MeasuredRow(
    val result: TextLayoutResult,
    val line: LyricLine?,
    val topPx: Float,
    val isCurrent: Boolean,
)

private class FloatingLyricsLayout(
    val rows: List<MeasuredRow>,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * 量出可见的几行。
 *
 * 浮层最多三行，只量当前行与上下文：量整篇会让每次换曲多花几十毫秒，
 * 而浮层根本画不到那些行。
 */
private fun measureFloatingLyrics(
    measurer: TextMeasurer,
    lines: List<LyricLine>,
    style: FloatingLyricsStyle,
    currentIndex: Int,
    maxWidthPx: Int,
    density: Float,
    emptyText: String,
): FloatingLyricsLayout {
    val paddingHorizontal = style.horizontalPaddingDp * density
    val paddingVertical = style.verticalPaddingDp * density
    val innerMaxWidth = (maxWidthPx - paddingHorizontal * 2).toInt().coerceAtLeast(1)
    val textAlign = style.alignment.toTextAlign()

    val window = floatingLyricsWindowAt(lines, currentIndex, style.contextLines)
    if (window == null) {
        val result = measurer.measure(
            text = emptyText,
            style = textStyleOf(style, isCurrent = false, textAlign),
            overflow = TextOverflow.Clip,
            constraints = Constraints(maxWidth = innerMaxWidth),
        )
        return FloatingLyricsLayout(
            rows = listOf(MeasuredRow(result, line = null, topPx = paddingVertical, isCurrent = false)),
            widthPx = (result.size.width + paddingHorizontal * 2).roundToInt(),
            heightPx = (result.size.height + paddingVertical * 2).roundToInt(),
        )
    }

    val from = window.from
    val to = window.to

    var y = paddingVertical
    var width = 0f
    val rows = ArrayList<MeasuredRow>(to - from + 1)

    for (index in from..to) {
        val line = lines[index]
        val isCurrent = index == currentIndex
        val result = measurer.measure(
            text = line.text,
            style = textStyleOf(style, isCurrent = isCurrent, textAlign),
            overflow = TextOverflow.Clip,
            constraints = Constraints(maxWidth = innerMaxWidth),
        )
        rows += MeasuredRow(result, line, y, isCurrent)
        width = maxOf(width, result.size.width + paddingHorizontal * 2)
        y += result.size.height + LineGapDp * density
    }

    return FloatingLyricsLayout(
        rows = rows,
        widthPx = width.roundToInt().coerceAtLeast(1),
        heightPx = (y - LineGapDp * density + paddingVertical).roundToInt(),
    )
}

private fun FloatingLyricsAlignment.toTextAlign(): TextAlign = when (this) {
    FloatingLyricsAlignment.Start -> TextAlign.Start
    FloatingLyricsAlignment.Center -> TextAlign.Center
    FloatingLyricsAlignment.End -> TextAlign.End
}

private fun textStyleOf(
    style: FloatingLyricsStyle,
    isCurrent: Boolean,
    textAlign: TextAlign,
): TextStyle {
    val size = if (isCurrent) style.textSizeSp else style.textSizeSp * ContextLineScale
    val weight = if (isCurrent) style.fontWeight else (style.fontWeight - 100).coerceAtLeast(400)
    return TextStyle(
        fontSize = size.sp,
        fontWeight = FontWeight(weight),
        textAlign = textAlign,
    )
}

/**
 * 先画整行基础色，再把已唱过的部分按字符位置裁出来点亮。
 *
 * 有逐字时间轴时按字符推位置，没有时退回按行内比例均分；
 * 折行的行按视觉行分带，避免上一行尾部被横坐标裁掉。
 */
private fun DrawScope.drawSweptRow(
    row: MeasuredRow,
    position: Long,
    textColor: Color,
    highlightColor: Color,
    topLeft: Offset,
) {
    drawText(textLayoutResult = row.result, color = textColor, topLeft = topLeft)

    val line = row.line ?: return
    val progress = lineProgress(position, line.startMs, line.endMs) ?: return
    if (progress <= 0f) return

    val times = charProgressTimes(line)
    val sweep = times?.let { charSweep(it, progress) }
    if (sweep == null) {
        clipRect(
            left = topLeft.x,
            top = topLeft.y,
            right = topLeft.x + row.result.size.width * progress,
            bottom = topLeft.y + row.result.size.height,
        ) {
            drawText(textLayoutResult = row.result, color = highlightColor, topLeft = topLeft)
        }
        return
    }

    val charBox = row.result.getBoundingBox(sweep.charIndex)
    val rowIndex = row.result.getLineForOffset(sweep.charIndex)
    val right = charBox.left + charBox.width * sweep.fraction
    val bands = sweepBands(
        rowTops = List(row.result.lineCount) { row.result.getLineTop(it) },
        rowBottoms = List(row.result.lineCount) { row.result.getLineBottom(it) },
        rowIndex = rowIndex,
    )

    for (band in bands) {
        clipRect(
            left = topLeft.x,
            top = topLeft.y + band.topPx,
            right = topLeft.x + row.result.size.width,
            bottom = topLeft.y + band.bottomPx,
        ) {
            if (band.fullRow) {
                drawText(textLayoutResult = row.result, color = highlightColor, topLeft = topLeft)
            } else {
                clipRect(right = topLeft.x + right) {
                    drawText(
                        textLayoutResult = row.result,
                        brush = sweepBrush(
                            right = right,
                            color = highlightColor,
                            featherPx = SweepFeatherDp * density,
                            widthPx = row.result.size.width.toFloat(),
                        ),
                        topLeft = topLeft,
                    )
                }
            }
        }
    }
}

/** 擦色渐变：边界前一段羽化到透明，避免出现硬边。 */
private fun sweepBrush(
    right: Float,
    color: Color,
    featherPx: Float,
    widthPx: Float,
): Brush {
    val width = widthPx.coerceAtLeast(1f)
    val rightStop = (right / width).coerceIn(0f, 1f)
    val edgeStop = ((right - featherPx).coerceAtLeast(0f) / width).coerceIn(0f, rightStop)
    return if (edgeStop <= 0f) {
        Brush.horizontalGradient(0f to color, rightStop to Color.Transparent, endX = width)
    } else {
        Brush.horizontalGradient(
            0f to color,
            edgeStop to color,
            rightStop to Color.Transparent,
            endX = width,
        )
    }
}
