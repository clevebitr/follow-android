package dev.follow.music.ui.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Animatable
import dev.follow.music.core.LyricLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Apple Music 风格的逐字歌词。
 *
 * 三条视觉规则：
 *  1. 当前行全亮，未唱到的字保持半亮，逐字之间用羽化渐变过渡，不出现硬边；
 *  2. 非当前行按距离降低透明度并加轻微模糊，同时缩小 3.5%，形成纵深感；
 *  3. 换行时整块歌词按弹簧上移，当前行稳定停在视口上部约三分之一处。
 *
 * 手动拖动会暂停自动跟随并临时取消模糊，停手 4 秒后恢复。
 */
// 折行歌词须按视觉行分带裁剪，否则上一行尾部会被误熄
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#逐字擦色的绘制约束
@Composable
fun AppleMusicLyrics(
    lines: List<LyricLine>,
    position: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    style: LyricStyle = LyricStyle.Default,
    litColor: Color = Color.White,
    baseColor: Color = Color.White,
    emptyContent: (@Composable () -> Unit)? = null,
) {
    if (lines.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            emptyContent?.invoke()
        }
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val density = LocalDensity.current
        val viewportWidthPx = constraints.maxWidth
        val viewportHeightPx = constraints.maxHeight.toFloat()

        val measurer = rememberTextMeasurer(cacheSize = 4)
        val layout = remember(lines, viewportWidthPx, style, density) {
            LyricLayout.measure(
                measurer = measurer,
                lines = lines,
                widthPx = viewportWidthPx,
                density = density,
                style = style,
            )
        }

        val topSpacerPx = viewportHeightPx * style.alignFraction
        val bottomSpacerPx = viewportHeightPx - topSpacerPx
        val maxScrollPx = (topSpacerPx + layout.contentHeightPx + bottomSpacerPx - viewportHeightPx)
            .coerceAtLeast(0f)

        val smoothPosition by rememberSmoothPosition(position, isPlaying)
        val currentIndex by remember(layout) {
            derivedStateOf { layout.indexAtTime(smoothPosition) }
        }

        val scroll = remember { Animatable(0f) }
        var autoFollow by remember { mutableStateOf(true) }
        var dragging by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        fun scrollFor(index: Int): Float {
            val spec = layout.specs.getOrNull(index) ?: return 0f
            val anchor = viewportHeightPx * style.alignFraction
            val desired = topSpacerPx + spec.topPx + spec.textHeightPx / 2f - anchor
            return desired.coerceIn(0f, maxScrollPx)
        }

        LaunchedEffect(currentIndex, autoFollow, layout) {
            if (!autoFollow) return@LaunchedEffect
            scroll.animateTo(
                targetValue = scrollFor(currentIndex),
                animationSpec = spring(
                    dampingRatio = FollowLyricSpring.dampingRatio,
                    stiffness = FollowLyricSpring.stiffness,
                ),
            )
        }

        // 首次进入时直接落位，不做从顶部长距离滚动。
        LaunchedEffect(layout) {
            scroll.snapTo(scrollFor(currentIndex))
        }

        // 当前行加粗；折行数变化时自动退回基线字重，避免行高跳动。
        val activeTextLayout = remember(currentIndex, layout) {
            layout.activeVariant(measurer, currentIndex, style)
        }

        val windowStart = (currentIndex - VISIBLE_BEFORE).coerceAtLeast(0)
        val windowEnd = (currentIndex + VISIBLE_AFTER).coerceAtMost(lines.lastIndex)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(layout, maxScrollPx) {
                    detectTapGestures { offset ->
                        val y = offset.y + scroll.value - topSpacerPx
                        layout.indexAtY(y)?.let { index -> onSeek(lines[index].startMs) }
                    }
                }
                .pointerInput(layout, maxScrollPx) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragging = true
                            autoFollow = false
                        },
                        onDragEnd = {
                            dragging = false
                            scope.launch {
                                delay(style.resumeFollowDelayMs)
                                autoFollow = true
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            scope.launch {
                                delay(style.resumeFollowDelayMs)
                                autoFollow = true
                            }
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            val next = (scroll.value - dragAmount).coerceIn(0f, maxScrollPx)
                            scroll.snapTo(next)
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = -scroll.value },
            ) {
                for (index in windowStart..windowEnd) {
                    val spec = layout.specs[index]
                    val line = lines[index]

                    val isActive = index == currentIndex
                    val isPast = index < currentIndex
                    val distance = if (isActive) 0 else if (isPast) -1 else 1

                    val alphaTarget = when {
                        dragging -> style.scrubbingAlpha
                        isActive -> 1f
                        isPast -> style.pastAlpha
                        else -> style.futureAlpha
                    }
                    val scaleTarget = if (isActive) 1f else style.inactiveScale
                    val blurTarget = when {
                        dragging || isActive -> 0f
                        else -> style.inactiveBlur.value
                    }

                    val alpha by animateFloatAsState(
                        targetValue = alphaTarget,
                        animationSpec = spring(
                            dampingRatio = 1f,
                            stiffness = if (isActive) 1600f else 320f,
                        ),
                        label = "lyric-alpha",
                    )
                    val scale by animateFloatAsState(
                        targetValue = scaleTarget,
                        animationSpec = spring(
                            dampingRatio = FollowLyricSpring.dampingRatio,
                            stiffness = FollowLyricSpring.stiffness,
                        ),
                        label = "lyric-scale",
                    )
                    val blurRadius by animateFloatAsState(
                        targetValue = blurTarget,
                        animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
                        label = "lyric-blur",
                    )

                    val charTimes = remember(line) { charStartTimes(line) }
                    val timeProvider: () -> Long = remember(isActive) {
                        if (isActive) ({ smoothPosition }) else ({ 0L })
                    }

                    LyricLineRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = with(density) { (topSpacerPx + spec.topPx).toDp() })
                            .height(with(density) { spec.heightPx.toDp() }),
                        textLayout = if (isActive) (activeTextLayout ?: spec.layout) else spec.layout,
                        translationLayout = spec.translation,
                        active = isActive,
                        past = isPast,
                        distance = distance,
                        alpha = alpha,
                        scale = scale,
                        blurRadius = blurRadius,
                        style = style,
                        litColor = litColor,
                        baseColor = baseColor,
                        lineStartMs = line.startMs,
                        lineEndMs = line.endMs,
                        charTimes = charTimes,
                        timeProvider = timeProvider,
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricLineRow(
    modifier: Modifier,
    textLayout: TextLayoutResult,
    translationLayout: TextLayoutResult?,
    active: Boolean,
    past: Boolean,
    distance: Int,
    alpha: Float,
    scale: Float,
    blurRadius: Float,
    style: LyricStyle,
    litColor: Color,
    baseColor: Color,
    lineStartMs: Long,
    lineEndMs: Long,
    charTimes: FloatArray?,
    timeProvider: () -> Long,
) {
    val density = LocalDensity.current
    val featherPx = with(density) { style.featherWidth.toPx() }
    val unsungAlpha = when {
        active -> 0.5f
        past -> 1f
        else -> 0.85f
    }

    val rowModifier = modifier
        .graphicsLayer {
            this.alpha = alpha
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0.35f)
            translationY = if (active) -2.dp.toPx() else 0f
        }
        .then(if (blurRadius > 0.1f && distance != 0) Modifier.blur(blurRadius.dp) else Modifier)

    Canvas(modifier = rowModifier) {
        drawText(
            textLayoutResult = textLayout,
            color = baseColor.copy(alpha = unsungAlpha),
            topLeft = Offset.Zero,
        )

        if (active) {
            val sweep = sweepFor(textLayout, charTimes, timeProvider(), lineStartMs, lineEndMs)
            if (sweep != null && sweep.x > 0f) {
                drawSweep(
                    layout = textLayout,
                    sweep = sweep,
                    color = litColor,
                    featherPx = featherPx,
                    widthPx = size.width,
                )
            }
        } else if (past) {
            drawText(textLayoutResult = textLayout, color = litColor, topLeft = Offset.Zero)
        }

        translationLayout?.let { translation ->
            drawText(
                textLayoutResult = translation,
                color = baseColor.copy(alpha = 0.62f),
                topLeft = Offset(0f, textLayout.size.height.toFloat() + with(density) { style.translationGap.toPx() }),
            )
        }
    }
}

/** 逐字擦色的当前位置：横向坐标、所在视觉行、该行底部。 */
private data class Sweep(
    val x: Float,
    val rowIndex: Int,
    val rowBottom: Float,
)

private fun sweepFor(
    layout: TextLayoutResult,
    charTimes: FloatArray?,
    timeMs: Long,
    lineStartMs: Long,
    lineEndMs: Long,
): Sweep? {
    val span = (lineEndMs - lineStartMs).toFloat()
    if (span <= 0f) return null

    val charCount = layout.layoutInput.text.length
    if (charCount == 0) return null

    val times = charTimes ?: return sweepProportional(layout, timeMs, lineStartMs, lineEndMs)
    val progress = ((timeMs - lineStartMs) / span).coerceIn(0f, 1f)

    var index = times.lastIndex
    while (index >= 0 && times[index] > progress) index--
    if (index < 0) return null

    val safeIndex = index.coerceAtMost(charCount - 1)
    val box: Rect = layout.getBoundingBox(safeIndex)
    val charStart = times[safeIndex]
    val charEnd = times.getOrElse(safeIndex + 1) { 1f }
    val fraction = if (charEnd > charStart) {
        ((progress - charStart) / (charEnd - charStart)).coerceIn(0f, 1f)
    } else {
        1f
    }

    val x = box.left + box.width * fraction
    val row = layout.getLineForOffset(safeIndex)
    return Sweep(x = x, rowIndex = row, rowBottom = box.bottom)
}

/** 没有词级时间轴时按整行进度线性推进。 */
private fun sweepProportional(
    layout: TextLayoutResult,
    timeMs: Long,
    lineStartMs: Long,
    lineEndMs: Long,
): Sweep? {
    val span = (lineEndMs - lineStartMs).toFloat()
    if (span <= 0f) return null

    val progress = ((timeMs - lineStartMs) / span).coerceIn(0f, 1f)
    if (progress <= 0f) return null

    val lastLine = layout.lineCount - 1
    val row = (progress * layout.lineCount).toInt().coerceIn(0, lastLine)
    val x = layout.size.width.toFloat() * if (layout.lineCount == 1) progress else 1f
    return Sweep(
        x = if (layout.lineCount == 1) x else layout.getLineRight(row),
        rowIndex = row,
        rowBottom = layout.getLineBottom(row),
    )
}

/**
 * 逐字擦色：整行按行带裁剪后，用带羽化的横向渐变画出已唱部分。
 * 单行歌词只需要一次裁剪；折行的歌词按视觉行逐段绘制，避免上一行尾部被误熄。
 */
private fun DrawScope.drawSweep(
    layout: TextLayoutResult,
    sweep: Sweep,
    color: Color,
    featherPx: Float,
    widthPx: Float,
) {
    val safeWidth = widthPx.coerceAtLeast(1f)

    fun brushFor(right: Float): Brush {
        val edge = (right - featherPx).coerceAtLeast(0f)
        val rightStop = (right / safeWidth).coerceIn(0f, 1f)
        return if (edge <= 0f) {
            Brush.horizontalGradient(
                0f to color,
                rightStop to Color.Transparent,
                startX = 0f,
                endX = safeWidth,
            )
        } else {
            val edgeStop = (edge / safeWidth).coerceIn(0f, rightStop)
            Brush.horizontalGradient(
                0f to color,
                edgeStop to color,
                rightStop to Color.Transparent,
                startX = 0f,
                endX = safeWidth,
            )
        }
    }

    if (layout.lineCount <= 1) {
        clipRect(top = 0f, bottom = sweep.rowBottom, left = 0f, right = sweep.x) {
            drawText(textLayoutResult = layout, brush = brushFor(sweep.x), topLeft = Offset.Zero)
        }
        return
    }

    for (row in 0..sweep.rowIndex) {
        val top = layout.getLineTop(row)
        val bottom = layout.getLineBottom(row)
        clipRect(top = top, bottom = bottom, left = 0f, right = size.width) {
            if (row < sweep.rowIndex) {
                drawText(textLayoutResult = layout, color = color, topLeft = Offset.Zero)
            } else {
                clipRect(right = sweep.x) {
                    drawText(textLayoutResult = layout, brush = brushFor(sweep.x), topLeft = Offset.Zero)
                }
            }
        }
    }
}

/**
 * 预计算每个字符的起始时间（归一到 0..1）。
 *
 * 逐字歌词的词文本必须与整行文本一致，否则退回按字数均分的近似；
 * 这样即使歌词源给出的分词与整行文本有出入，也不会出现高亮错位。
 */
private fun charStartTimes(line: LyricLine): FloatArray? {
    val text = line.text
    if (text.isEmpty()) return null

    val words = line.words
    if (words.size < 2) return null

    val span = (line.endMs - line.startMs).toFloat()
    if (span <= 0f) return null

    val joined = words.joinToString(separator = "") { it.text }
    if (joined != text) return null

    val times = FloatArray(text.length) { 1f }
    var cursor = 0

    for (word in words) {
        val length = word.text.length
        if (length == 0) continue

        for (offset in 0 until length) {
            if (cursor >= times.size) break
            val charMs = word.startMs + (word.endMs - word.startMs) * offset / length
            times[cursor] = ((charMs - line.startMs) / span).coerceIn(0f, 1f)
            cursor++
        }
    }

    for (index in cursor until times.size) {
        times[index] = 1f
    }

    // 归一化后必须单调不减，源数据个别词倒序时做一次修正。
    for (index in 1 until times.size) {
        if (times[index] < times[index - 1]) times[index] = times[index - 1]
    }

    return times
}

private object FollowLyricSpring {
    const val dampingRatio = 0.86f
    const val stiffness = 220f
}

private const val VISIBLE_BEFORE = 10
private const val VISIBLE_AFTER = 14
