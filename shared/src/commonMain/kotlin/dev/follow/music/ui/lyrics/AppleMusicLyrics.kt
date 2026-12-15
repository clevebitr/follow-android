package dev.follow.music.ui.lyrics

import androidx.compose.animation.core.Animatable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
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
import dev.follow.music.core.LyricLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Apple Music 风格的逐字歌词。
 *
 * 三层视觉约定：当前行不透明、非当前行按距离衰减并轻微模糊、换行时整块按弹簧上移，
 * 当前行稳定停在视口上部三分之一处。
 *
 * 擦色只对带词级时间轴的行生效：有词级时间轴时按字符推进，没有时整行随行首一次性点亮，
 * 不使用下一行的起始时间反推当前唱到哪个字。
 *
 * 手动拖动会暂停自动跟随并临时取消模糊，停手一段时间后恢复。
 */
// 折行歌词按视觉行分带裁剪擦色
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#逐字擦色的绘制约束
@Composable
fun AppleMusicLyrics(
    lines: List<LyricLine>,
    position: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    style: LyricStyle = LyricStyle.Default,
    litColor: Color = MaterialTheme.colorScheme.onSurface,
    baseColor: Color = MaterialTheme.colorScheme.onSurface,
    positionKey: Any? = null,
    emptyContent: (@Composable () -> Unit)? = null,
) {
    if (lines.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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

        val smoothPosition by rememberSmoothPosition(position, isPlaying, positionKey)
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

        // 首次进入直接落位，避免从顶部长距离滚到当前行。
        LaunchedEffect(layout) {
            scroll.snapTo(scrollFor(currentIndex))
        }

        // 当前行加粗；折行数与基线不一致时退回基线字重，保证行高不跳动。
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
                // 只组合当前行附近的窗口；整份歌词同时参与组合会拖慢滚动。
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

                    val charTimes = remember(line) { charProgressTimes(line) }

                    // 只有当前行需要逐帧读位置，其余行给常量，避免整份歌词随进度重组。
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

/**
 * 单行歌词的绘制：先铺未唱的底色，再按演唱进度叠一层亮色。
 *
 * 亮色的范围来自 [CharSweep]；没有可用的字符时间表时整行点亮。
 */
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

        when {
            // 已唱过的行整行点亮，不再做字符级区分。
            past -> drawText(textLayoutResult = textLayout, color = litColor, topLeft = Offset.Zero)

            active -> {
                val times = charTimes
                // 没有词级时间表的行在行首一次性点亮，画面不随时间变化；
                // 这里不读 timeProvider，避免时间每帧推进都让这一行失效重画。
                if (times == null) {
                    drawText(textLayoutResult = textLayout, color = litColor, topLeft = Offset.Zero)
                } else {
                    val progress = lineProgress(timeProvider(), lineStartMs, lineEndMs)
                    if (progress == null) {
                        drawText(textLayoutResult = textLayout, color = litColor, topLeft = Offset.Zero)
                    } else {
                        val sweep = charSweep(times, progress)
                        if (sweep != null) {
                            val safeIndex = sweep.charIndex
                                .coerceAtMost(textLayout.layoutInput.text.length - 1)
                            if (safeIndex >= 0) {
                                val box = textLayout.getBoundingBox(safeIndex)
                                val right = box.left + box.width * sweep.fraction
                                if (right > 0f) {
                                    drawSweep(
                                        layout = textLayout,
                                        rowIndex = textLayout.getLineForOffset(safeIndex),
                                        right = right,
                                        color = litColor,
                                        featherPx = featherPx,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        translationLayout?.let { translation ->
            drawText(
                textLayoutResult = translation,
                color = baseColor.copy(alpha = 0.62f),
                topLeft = Offset(
                    x = 0f,
                    y = textLayout.size.height.toFloat() + with(density) { style.translationGap.toPx() },
                ),
            )
        }
    }
}

/**
 * 按视觉行分带绘制已唱部分。
 *
 * 已唱完的视觉行整行填色；正在唱的视觉行再加一道右边界裁剪，
 * 边界处用横向渐变羽化，避免出现硬边。
 */
private fun DrawScope.drawSweep(
    layout: TextLayoutResult,
    rowIndex: Int,
    right: Float,
    color: Color,
    featherPx: Float,
) {
    val widthPx = size.width.coerceAtLeast(1f)
    val brush = sweepBrush(right = right, color = color, featherPx = featherPx, widthPx = widthPx)
    val bands = sweepBands(
        rowTops = List(layout.lineCount) { layout.getLineTop(it) },
        rowBottoms = List(layout.lineCount) { layout.getLineBottom(it) },
        rowIndex = rowIndex,
    )

    for (band in bands) {
        clipRect(top = band.topPx, bottom = band.bottomPx, left = 0f, right = size.width) {
            if (band.fullRow) {
                drawText(textLayoutResult = layout, color = color, topLeft = Offset.Zero)
            } else {
                clipRect(right = right) {
                    drawText(textLayoutResult = layout, brush = brush, topLeft = Offset.Zero)
                }
            }
        }
    }
}

/** 擦色渐变：从行首到边界为纯色，边界前的一段羽化到透明。 */
private fun sweepBrush(
    right: Float,
    color: Color,
    featherPx: Float,
    widthPx: Float,
): Brush {
    val rightStop = (right / widthPx).coerceIn(0f, 1f)
    val edgeStop = ((right - featherPx).coerceAtLeast(0f) / widthPx).coerceIn(0f, rightStop)

    return if (edgeStop <= 0f) {
        Brush.horizontalGradient(
            0f to color,
            rightStop to Color.Transparent,
            startX = 0f,
            endX = widthPx,
        )
    } else {
        Brush.horizontalGradient(
            0f to color,
            edgeStop to color,
            rightStop to Color.Transparent,
            startX = 0f,
            endX = widthPx,
        )
    }
}

private object FollowLyricSpring {
    const val dampingRatio = 0.86f
    const val stiffness = 220f
}

private const val VISIBLE_BEFORE = 10
private const val VISIBLE_AFTER = 14
