package dev.follow.music.ui.lyrics

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import dev.follow.music.core.LyricLine
import kotlin.math.max
import kotlin.math.min

/** 当前行点亮层：底字、逐字擦色与词级上浮都在这里合并绘制。 */
internal fun DrawScope.drawActiveLineLayer(
    includeBase: Boolean,
    backing: Boolean,
    fullLit: Boolean = false,
    layout: TextLayoutResult,
    rowTops: List<Float>,
    rowBottoms: List<Float>,
    times: FloatArray?,
    progress: Float,
    nowMs: Long,
    liftGeometry: List<WordLiftGeometry>,
    fontSizePx: Float,
    featherPx: Float,
    liftScale: Float = 1f,
    unsungAlpha: Float,
    baseColor: Color,
    litColor: Color,
    scratch: LyricDrawScratch,
) {
    val base: DrawScope.() -> Unit = {
        if (includeBase) {
            drawText(
                textLayoutResult = layout,
                color = baseColor.copy(alpha = unsungAlpha),
                topLeft = Offset.Zero,
            )
        }
    }

    // 擦色范围与分段每帧只计算一次，因为上浮遮罩会把这段内容重画多遍。
    var right = 0f
    var sweepRow = -1
    if (!fullLit && times != null) {
        val sweep = charSweep(times, progress)
        if (sweep != null) {
            val safeIndex = sweep.charIndex.coerceAtMost(layout.layoutInput.text.length - 1)
            if (safeIndex >= 0) {
                val box = layout.getBoundingBox(safeIndex)
                right = box.left + box.width * sweep.fraction
                if (right > 0f) {
                    sweepRow = layout.getLineForOffset(safeIndex)
                }
            }
        }
    }

    val content: DrawScope.() -> Unit = {
        if (fullLit) {
            base()
            drawText(textLayoutResult = layout, color = litColor, topLeft = Offset.Zero)
        } else {
            base()
            if (sweepRow >= 0 && right > 0f) {
                drawSweep(
                    layout = layout,
                    rowTops = rowTops,
                    rowBottoms = rowBottoms,
                    sweepRow = sweepRow,
                    right = right,
                    color = litColor,
                    featherPx = featherPx,
                    widthPx = layout.size.width.toFloat(),
                )
            }
        }
    }

    val liftCount = fillWordLiftRects(
        geometries = liftGeometry,
        positionMs = nowMs,
        fontSizePx = fontSizePx,
        backing = backing,
        liftScale = liftScale,
        scratch = scratch,
    )

    if (liftCount == 0) {
        content()
        return
    }

    val mask = scratch.maskPath
    mask.reset()
    for (index in 0 until liftCount) mask.addRect(scratch.liftRects[index].rect)
    val full = scratch.fullPath
    full.reset()
    full.addRect(Rect(0f, 0f, size.width, size.height))
    val clipped = scratch.clipPath
    clipped.reset()
    clipped.op(full, mask, PathOperation.Difference)
    clipPath(clipped) { content() }

    drawLiftGroups(scratch, liftCount, content)
}

/** 绘制阶段复用的列表与路径，避免当前行每帧重建临时对象；仅在真正绘制时创建。 */
internal class LyricDrawScratch {
    val liftRects: ArrayList<WordLiftRect> by lazy(LazyThreadSafetyMode.NONE) {
        ArrayList(8)
    }
    var liftCount = 0
    val maskPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }
    val fullPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }
    val clipPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }
    val settledPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }
    val movingPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }
}

/** 一个唱到的词：字形矩形、抬起高度与是否已经到位。 */
internal class WordLiftRect(
    var rect: Rect,
    var dyPx: Float,
    var settled: Boolean,
)

/** 一个词按视觉行拆开的字形矩形；上浮只改变纵向位置，矩形在排版确定后不变。 */
internal class WordLiftGeometry(
    val startMs: Long,
    val endMs: Long,
    val rects: List<Rect>,
)

/**
 * 计算当前行每个词的字形矩形。
 *
 * 一个词折到多个视觉行时按视觉行拆分，各自平移，避免整块矩形一起移动。
 * 排版与歌词变化时才重新计算，逐帧上浮只按矩形平移。
 */
internal fun wordLiftGeometry(
    layout: TextLayoutResult,
    line: LyricLine,
): List<WordLiftGeometry> {
    if (!line.hasWordTiming || line.text.isEmpty()) return emptyList()

    val result = mutableListOf<WordLiftGeometry>()
    var charStart = 0
    for (word in line.words) {
        val charEnd = (charStart + word.text.length).coerceAtMost(line.text.length)
        if (charEnd <= charStart) continue

        val rects = mutableListOf<Rect>()
        var index = charStart
        while (index < charEnd) {
            val visualRow = layout.getLineForOffset(index)
            var last = index
            while (last + 1 < charEnd && layout.getLineForOffset(last + 1) == visualRow) last++

            val head = layout.getBoundingBox(index)
            val tail = layout.getBoundingBox(last)
            val rect = Rect(
                left = min(head.left, tail.left),
                top = min(head.top, tail.top),
                right = max(head.right, tail.right),
                bottom = max(head.bottom, tail.bottom),
            )
            if (rect.width > 0f && rect.height > 0f) rects += rect
            index = last + 1
        }

        if (rects.isNotEmpty()) result += WordLiftGeometry(word.startMs, word.endMs, rects)
        charStart = charEnd
    }
    return result
}

/**
 * 返回指定时刻需要上浮的词。
 *
 * 上浮高度按 AMLL 的 word float 曲线：时长取词长与 1 秒的较大值，整词时长内升到 0.05em 后保持，
 * 背景人声幅度翻倍。
 */
private fun fillWordLiftRects(
    geometries: List<WordLiftGeometry>,
    positionMs: Long,
    fontSizePx: Float,
    backing: Boolean,
    liftScale: Float = 1f,
    scratch: LyricDrawScratch,
): Int {
    scratch.liftCount = 0
    if (geometries.isEmpty() || liftScale <= 0.0005f) return 0

    val maxFloatEm = LyricWordFloatEm * if (backing) 2f else 1f
    if (maxFloatEm * fontSizePx < 0.01f) return 0

    for (geometry in geometries) {
        val floatEm = wordFloatEm(
            wordStartMs = geometry.startMs,
            wordEndMs = geometry.endMs,
            positionMs = positionMs,
            isBacking = backing,
        )
        if (floatEm <= 0.0005f) continue

        val settled = floatEm >= maxFloatEm * 0.995f
        val dyPx = floatEm * fontSizePx * liftScale
        for (rect in geometry.rects) {
            val index = scratch.liftCount
            if (index < scratch.liftRects.size) {
                val lift = scratch.liftRects[index]
                lift.rect = rect
                lift.dyPx = dyPx
                lift.settled = settled
            } else {
                scratch.liftRects.add(WordLiftRect(rect, dyPx, settled))
            }
            scratch.liftCount = index + 1
        }
    }
    return scratch.liftCount
}

/**
 * 遮住被上浮的词在原位置的绘制，再在抬起的位置重画。
 *
 * 不遮挡原位置时原地会保留一份未上浮的字，形成重影。
 * 已到位的词位移相同，合并为一次裁剪与重画。
 */
private fun DrawScope.drawLiftGroups(
    scratch: LyricDrawScratch,
    count: Int,
    content: DrawScope.() -> Unit,
) {
    if (count <= 0) return

    var settledDy = Float.NaN
    for (index in 0 until count) {
        val lift = scratch.liftRects[index]
        if (lift.settled) {
            settledDy = lift.dyPx
            break
        }
    }
    if (!settledDy.isNaN()) {
        val dy = settledDy
        val clip = scratch.settledPath
        clip.reset()
        for (index in 0 until count) {
            val lift = scratch.liftRects[index]
            if (lift.settled) clip.addRect(lift.rect.translate(0f, -dy))
        }
        clipPath(clip) {
            translate(top = -dy) { content() }
        }
    }

    for (index in 0 until count) {
        val lift = scratch.liftRects[index]
        if (lift.settled) continue
        val clip = scratch.movingPath
        clip.reset()
        clip.addRect(lift.rect.translate(0f, -lift.dyPx))
        clipPath(clip) {
            translate(top = -lift.dyPx) { content() }
        }
    }
}

/**
 * 按视觉行分段绘制已唱部分。
 *
 * 已唱完的视觉行整行填色；正在唱的视觉行额外按右边界裁剪，
 * 边界处用横向渐变羽化，避免硬边。
 */
private fun DrawScope.drawSweep(
    layout: TextLayoutResult,
    rowTops: List<Float>,
    rowBottoms: List<Float>,
    sweepRow: Int,
    right: Float,
    color: Color,
    featherPx: Float,
    widthPx: Float,
) {
    if (rowTops.isEmpty() || rowTops.size != rowBottoms.size) return
    val width = widthPx.coerceAtLeast(1f)
    // 羽化从边界向前延伸：已擦过的部分保持全亮，前方渐隐；边界越过最后一个字时整行亮满。
    val featherRight = (right + featherPx).coerceAtMost(width)
    val brush = sweepBrush(solidEndPx = right, fadeEndPx = right + featherPx, color = color, widthPx = width)
    val last = sweepRow.coerceIn(0, rowTops.lastIndex)

    for (row in 0..last) {
        val top = rowTops[row]
        val bottom = rowBottoms[row]
        val fullRow = row < last
        clipRect(top = top, bottom = bottom, left = 0f, right = width) {
            if (fullRow) {
                drawText(textLayoutResult = layout, color = color, topLeft = Offset.Zero)
            } else {
                clipRect(right = featherRight) {
                    drawText(
                        textLayoutResult = layout,
                        brush = brush,
                        topLeft = Offset.Zero,
                    )
                }
            }
        }
    }
}
