package dev.follow.music.ui.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import dev.follow.music.core.LyricLine

/** 悬停高亮覆盖整句文字的矩形范围，坐标相对所在行左上角。 */
internal class LyricHoverRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * 计算一行歌词整句文字的悬停范围。
 *
 * 主句按所有折行视觉行的并集计算，再并入译文与歌手标签；[rowWidthPx] 用于右对齐时定位标签。
 */
internal fun lyricHoverRect(
    layout: TextLayoutResult,
    translation: TextLayoutResult?,
    speakerLayout: TextLayoutResult?,
    textTopPx: Float,
    translationGapPx: Float,
    speakerChipPaddingPx: Float,
    alignRight: Boolean,
    rowWidthPx: Float,
): LyricHoverRect? {
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY

    fun includeLines(target: TextLayoutResult, offsetX: Float, offsetY: Float) {
        for (line in 0 until target.lineCount) {
            val lineLeft = target.getLineLeft(line) + offsetX
            val lineRight = target.getLineRight(line) + offsetX
            if (lineRight <= lineLeft) continue
            val lineTop = target.getLineTop(line) + offsetY
            val lineBottom = target.getLineBottom(line) + offsetY
            left = minOf(left, lineLeft)
            right = maxOf(right, lineRight)
            top = minOf(top, lineTop)
            bottom = maxOf(bottom, lineBottom)
        }
    }

    includeLines(layout, offsetX = 0f, offsetY = textTopPx)
    if (translation != null) {
        val translationTop = textTopPx + layout.size.height + translationGapPx
        includeLines(translation, offsetX = 0f, offsetY = translationTop)
    }
    if (speakerLayout != null) {
        val chipWidth = speakerLayout.size.width + speakerChipPaddingPx * 2f
        val chipLeft = if (alignRight) rowWidthPx - chipWidth else 0f
        left = minOf(left, chipLeft)
        right = maxOf(right, chipLeft + chipWidth)
        top = minOf(top, 0f)
        bottom = maxOf(bottom, speakerLayout.size.height.toFloat())
    }

    if (!left.isFinite() || !right.isFinite() || right <= left || bottom <= top) return null
    return LyricHoverRect(left = left, top = top, right = right, bottom = bottom)
}

/**
 * 前奏与间奏的等待圆点：三颗圆点的视觉状态全部由间隔时间算出，每帧重新计算。
 *
 * 圆点行平时不占高度，所在行成为当前行时由外层动画展开空间，下一句开始后收起。
 */
@Composable
internal fun LyricDotsRow(
    modifier: Modifier,
    gap: LyricGap,
    active: Boolean,
    alpha: () -> Float,
    contentHeightPx: Float,
    style: LyricStyle,
    color: Color,
    timeProvider: () -> Long,
    screenY: () -> Float,
    visible: () -> Boolean,
) {
    val density = LocalDensity.current
    val fontSizePx = with(density) { style.fontSize.toPx() }
    val rowModifier = modifier.graphicsLayer {
        // 行位置、展开位移与渐隐都在同一层读取，只保留一层 RenderNode。
        translationY = screenY()
        this.alpha = if (visible()) alpha() else 0f
    }

    Canvas(modifier = rowModifier) {
        if (!visible() || !active) return@Canvas

        val frame = interludeDotsFrame(
            elapsedMs = timeProvider() - gap.startMs,
            durationMs = gap.durationMs,
            isIntro = gap.isIntro,
        )
        if (!frame.visible) return@Canvas

        val diameter = fontSizePx * INTERLUDE_DOT_DIAMETER_EM
        val radius = diameter / 2f
        val step = diameter + fontSizePx * INTERLUDE_DOT_GAP_EM
        val totalWidth = diameter + step * (INTERLUDE_DOT_COUNT - 1)
        val centerY = contentHeightPx / 2f

        // 呼吸放大以中心为轴向两侧扩展，左侧预留放大所需的溢出宽度和少量余量，避免超出画布被裁切。
        val left = totalWidth * (INTERLUDE_DOTS_MAX_SCALE - 1f) / 2f +
            fontSizePx * INTERLUDE_DOTS_LEADING_EM

        // 呼吸与退场缩放都以圆点块的中心为轴，不以行首为轴，否则圆点会左右漂移。
        scale(
            scaleX = frame.scale,
            scaleY = frame.scale,
            pivot = Offset(left + totalWidth / 2f, centerY),
        ) {
            for (index in 0 until INTERLUDE_DOT_COUNT) {
                val fraction = when (index) {
                    0 -> frame.dot0
                    1 -> frame.dot1
                    else -> frame.dot2
                }
                val dotAlpha = (fraction * frame.opacity).coerceIn(0f, 1f)
                if (dotAlpha <= 0.01f) continue
                drawCircle(
                    color = color.copy(alpha = color.alpha * dotAlpha),
                    radius = radius,
                    center = Offset(left + radius + index * step, centerY),
                )
            }
        }
    }
}

/**
 * 和声/对唱副行：小字号、右对齐，按自身时间轴擦色，词级上浮幅度为 AMLL 的两倍。
 *
 * 展开进度同时控制透明度与轻微上滑，占用的空间由外层行偏移预留。
 */
@Composable
internal fun LyricBackingRow(
    modifier: Modifier,
    line: LyricLine,
    layout: TextLayoutResult,
    leftPx: Float,
    active: Boolean,
    expand: () -> Float,
    style: LyricStyle,
    litColor: Color,
    baseColor: Color,
    timeProvider: () -> Long,
) {
    val density = LocalDensity.current
    val featherPx = with(density) { style.featherWidth.toPx() * 0.7f }
    val slidePx = with(density) { BackingSlideDp.toPx() }
    val fontSizePx = with(density) { style.backingFontSize.toPx() }
    val charTimes = remember(line) { charProgressTimes(line) }
    val liftGeometry = remember(layout, line) { wordLiftGeometry(layout, line) }
    val rowTops = remember(layout) { List(layout.lineCount) { layout.getLineTop(it) } }
    val rowBottoms = remember(layout) { List(layout.lineCount) { layout.getLineBottom(it) } }
    val drawScratch = remember { LyricDrawScratch() }

    val rowModifier = modifier.graphicsLayer {
        val progress = expand().coerceIn(0f, 1f)
        alpha = progress
        translationY = (1f - progress) * slidePx
    }

    Canvas(modifier = rowModifier) {
        val baseAlpha = 0.42f
        val lit = litColor.copy(alpha = 0.76f)
        translate(left = leftPx) {
            if (!active) {
                drawText(
                    textLayoutResult = layout,
                    color = baseColor.copy(alpha = baseAlpha),
                    topLeft = Offset.Zero,
                )
                return@translate
            }

            val now = timeProvider()
            val times = charTimes
            val progress = lineProgress(now, line.startMs, line.endMs)
            if (times == null) {
                drawText(
                    textLayoutResult = layout,
                    color = baseColor.copy(alpha = baseAlpha),
                    topLeft = Offset.Zero,
                )
                if (progress != null && progress > 0f) {
                    // 没有词级时间时整行亮色在句首后 260ms 内缓入，不能瞬间切换，
                    // 使副行从淡色过渡到高亮。
                    val elapsedMs = (now - line.startMs).coerceAtLeast(0L)
                    val raw = (elapsedMs.toFloat() / BackingLitFadeMs).coerceIn(0f, 1f)
                    val faded = raw * raw * (3f - 2f * raw)
                    drawText(
                        textLayoutResult = layout,
                        color = lit.copy(alpha = lit.alpha * faded),
                        topLeft = Offset.Zero,
                    )
                }
                return@translate
            }
            if (progress == null) {
                drawText(
                    textLayoutResult = layout,
                    color = baseColor.copy(alpha = baseAlpha),
                    topLeft = Offset.Zero,
                )
                return@translate
            }

            drawActiveLineLayer(
                includeBase = true,
                backing = true,
                layout = layout,
                rowTops = rowTops,
                rowBottoms = rowBottoms,
                times = times,
                progress = progress,
                nowMs = now,
                liftGeometry = liftGeometry,
                fontSizePx = fontSizePx,
                featherPx = featherPx,
                unsungAlpha = baseAlpha,
                baseColor = baseColor,
                litColor = lit,
                scratch = drawScratch,
            )
        }
    }
}

/**
 * 单行歌词的绘制：先画未唱部分的底色，再按演唱进度叠加亮色层。
 *
 * 亮色范围来自 [CharSweep]；没有可用的字符时间表时整行点亮。
 * 当前行唱到的词按 AMLL 的 float 曲线轻微上浮，上浮前先遮住原位置，避免留下重影。
 */
@Composable
internal fun LyricLineRow(
    modifier: Modifier,
    line: LyricLine,
    textLayout: TextLayoutResult,
    translationLayout: TextLayoutResult?,
    speakerLayout: TextLayoutResult?,
    textTopPx: Float,
    alignRight: Boolean,
    active: Boolean,
    past: Boolean,
    distance: Int,
    alpha: () -> Float,
    scale: () -> Float,
    blurRadius: () -> Float,
    translationAlpha: () -> Float,
    /** 离开高亮后词级上浮的回落比例：1 表示仍在抬起位置，0 表示已回到原位。 */
    floatSettle: () -> Float,
    /** 离开高亮瞬间的播放位置，用于冻结词级上浮的起始高度。 */
    pastPositionMs: Long,
    style: LyricStyle,
    litColor: Color,
    baseColor: Color,
    charTimes: FloatArray?,
    timeProvider: () -> Long,
    screenY: () -> Float,
    visible: () -> Boolean,
) {
    val density = LocalDensity.current
    val featherPx = with(density) { style.featherWidth.toPx() }
    val fontSizePx = with(density) { style.fontSize.toPx() }
    val translationGapPx = with(density) { style.translationGap.toPx() }
    // 已唱行与高亮行的底字亮度都用 0.4：先画底字，再叠加不透明的亮色。
    // 已唱行不能把底字亮度提到 1.0，否则底字与亮色各画一次，抗锯齿边缘叠加后会发白变粗，
    // 切行时整行会短暂闪白。
    val unsungAlpha = when {
        active || past -> 0.4f
        else -> 0.85f
    }

    val rowTops = remember(textLayout) {
        List(textLayout.lineCount) { textLayout.getLineTop(it) }
    }
    val rowBottoms = remember(textLayout) {
        List(textLayout.lineCount) { textLayout.getLineBottom(it) }
    }
    val everActive = remember(line) { booleanArrayOf(false) }
    if (active) everActive[0] = true
    // 未唱到且从未高亮的行不会绘制词级上浮，不必预先量每个词的字形矩形。
    val liftGeometry = remember(textLayout, line, everActive[0]) {
        if (everActive[0]) wordLiftGeometry(textLayout, line) else emptyList()
    }
    val drawScratch = remember { LyricDrawScratch() }

    // 整行的 2dp 上移也用弹簧动画：直接切换看不出移动，只会像行距短暂变化。
    val rowLift = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(
            dampingRatio = FollowLyricSpring.dampingRatio,
            stiffness = FollowLyricSpring.stiffness,
        ),
        label = "lyric-row-lift",
    )

    val rowModifier = modifier.graphicsLayer {
        // 动画值都在 graphicsLayer 块内读取，弹簧每帧只更新图层属性，不重组整窗歌词。
        // 行位置、展开位移与视野外隐藏合并到同一图层，每行只使用一层 RenderNode。
        translationY = screenY() - rowLift.value * 2.dp.toPx()
        this.alpha = if (visible()) alpha() else 0f
        scaleX = scale()
        scaleY = scale()
        // 右对齐行的当前行放大以右边缘为锚点向左扩展，不能从左边框向右超出。
        transformOrigin = TransformOrigin(if (alignRight) 1f else 0f, 0.35f)

        // 模糊也设置在同一图层，半径变化只更新 RenderEffect；低版本系统会自动忽略。
        val blurPx = if (distance != 0) blurRadius().dp.toPx() else 0f
        if (blurPx > 0.1f) {
            renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
            shape = RectangleShape
            clip = true
        } else {
            renderEffect = null
            clip = false
        }
    }

    Box(modifier = rowModifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 渲染带外的行整层透明，直接跳过文字绘制；进入视野后再生成显示列表。
            if (!visible()) return@Canvas
            val drawRow: DrawScope.() -> Unit = {
                val baseLayer: DrawScope.() -> Unit = {
                    drawText(
                        textLayoutResult = textLayout,
                        color = baseColor.copy(alpha = unsungAlpha),
                        topLeft = Offset.Zero,
                    )
                }

                when {
                    // 已唱过的行整行点亮，仍使用与当前行相同的擦色绘制路径，
                    // 避免纯色绘制与渐变画刷的栅格差异在切换时造成闪烁。
                    past -> {
                        drawActiveLineLayer(
                            includeBase = true,
                            backing = false,
                            fullLit = charTimes == null,
                            layout = textLayout,
                            rowTops = rowTops,
                            rowBottoms = rowBottoms,
                            times = charTimes,
                            progress = 1f,
                            nowMs = pastPositionMs,
                            liftGeometry = liftGeometry,
                            fontSizePx = fontSizePx,
                            featherPx = featherPx,
                            liftScale = if (charTimes == null) 0f else floatSettle(),
                            unsungAlpha = unsungAlpha,
                            baseColor = baseColor,
                            litColor = litColor,
                            scratch = drawScratch,
                        )
                    }

                    active -> {
                        val times = charTimes
                        // 没有词级时间表的行在行首一次性点亮，画面不随时间变化；
                        // 这里不读 timeProvider，避免时间每帧推进都导致这一行重绘。
                        if (times == null) {
                            baseLayer()
                            drawText(textLayoutResult = textLayout, color = litColor, topLeft = Offset.Zero)
                        } else {
                            val now = timeProvider()
                            val progress = lineProgress(now, line.startMs, line.endMs)
                            if (progress == null) {
                                baseLayer()
                                drawText(textLayoutResult = textLayout, color = litColor, topLeft = Offset.Zero)
                            } else {
                                drawActiveLineLayer(
                                    includeBase = true,
                                    backing = false,
                                    layout = textLayout,
                                    rowTops = rowTops,
                                    rowBottoms = rowBottoms,
                                    times = times,
                                    progress = progress,
                                    nowMs = now,
                                    liftGeometry = liftGeometry,
                                    fontSizePx = fontSizePx,
                                    featherPx = featherPx,
                                    unsungAlpha = unsungAlpha,
                                    baseColor = baseColor,
                                    litColor = litColor,
                                    scratch = drawScratch,
                                )
                            }
                        }
                    }

                    else -> baseLayer()
                }

                translationLayout?.let { translation ->
                    drawText(
                        textLayoutResult = translation,
                        color = baseColor.copy(alpha = translationAlpha().coerceIn(0f, 1f)),
                        topLeft = Offset(
                            x = 0f,
                            y = textLayout.size.height.toFloat() + translationGapPx,
                        ),
                    )
                }
            }

            speakerLayout?.let { speaker ->
                val padH = LyricSpeakerChipPadding.toPx()
                val chipHeight = speaker.size.height.toFloat()
                val chipWidth = speaker.size.width + padH * 2f
                val chipLeft = if (alignRight) (size.width - chipWidth).coerceAtLeast(0f) else 0f
                drawRoundRect(
                    color = litColor.copy(alpha = 0.12f),
                    topLeft = Offset(chipLeft, 0f),
                    size = Size(chipWidth, chipHeight),
                    cornerRadius = CornerRadius(chipHeight / 2f, chipHeight / 2f),
                )
                drawText(
                    textLayoutResult = speaker,
                    color = litColor.copy(alpha = 0.78f),
                    topLeft = Offset(chipLeft + padH, 0f),
                )
            }
            translate(top = textTopPx) {
                drawRow()
            }
        }
    }
}

private object FollowLyricSpring {
    const val dampingRatio = 0.86f
    const val stiffness = 220f
}

/** 副行展开、收起时的纵向位移。 */
private val BackingSlideDp = 10.dp

/** 没有词级时间轴的副行在句首后整行亮起的缓入时长。 */
private const val BackingLitFadeMs = 260
