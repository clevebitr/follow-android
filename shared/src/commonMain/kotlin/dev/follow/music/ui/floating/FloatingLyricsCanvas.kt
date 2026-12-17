package dev.follow.music.ui.floating

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.follow.music.core.FloatingLyricsAlignment
import dev.follow.music.core.FloatingLyricsMotion
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.FloatingLyricsTone
import dev.follow.music.core.LyricLine
import dev.follow.music.core.currentLineIndex
import dev.follow.music.core.lineLightProgress
import dev.follow.music.core.preExpandLeadMs
import dev.follow.music.ui.lyrics.charProgressTimes
import dev.follow.music.ui.lyrics.charSweep
import dev.follow.music.ui.lyrics.lineProgress
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// 位置只在绘制阶段读取，不参与组合
// agents see: .agents/memories/codes/ui-FloatingLyricsCanvas.md#浮层画布的性能取舍
/**
 * 悬浮歌词画布。
 *
 * 浮层与设置页预览共用同一组件，排版与擦色逻辑一致，预览即实际显示效果。
 *
 * 只绘制一行，使用系统字体粗体；文字为单一颜色，已唱部分接近不透明，未唱部分较暗。
 * 有词级时间时按字擦色并让已唱的词略微上浮，没有时整行一起点亮。
 * 换行时旧行向上滚出一行高度、新行从下方升入，超出面板的部分会被裁剪。
 * 窗口尺寸按整篇歌词的最大排版确定一次，播放期间不变；面板宽高由动画驱动。
 *
 * 实现约束：
 *  1. 帧循环只写一个状态，且只在绘制阶段读取，位置推进与换行滚动只触发重绘，不触发重组；
 *  2. 文字排版只测量当前行，键为歌词、样式、可用宽度与当前行；
 *  3. 当前行按固定节拍轮询，只有跨行时才触发一次重组。
 */
@Composable
fun FloatingLyricsCanvas(
    lines: List<LyricLine>,
    style: FloatingLyricsStyle,
    positionProvider: () -> Long,
    modifier: Modifier = Modifier,
    emptyText: String = "暂无歌词",
    /** 播放时钟是否在推进：暂停时停止逐帧时钟，仅由宿主事件触发重绘。 */
    isPlaying: Boolean = true,
    /** 歌曲播放进度（0..1），沿面板圆角边缘绘制进度描边；为 null 时不绘制。 */
    progressProvider: (() -> Float)? = null,
    /**
     * 需要的窗口尺寸（内容像素）：整篇歌词的最大排版，一首歌只上报一次。
     *
     * 窗口尺寸由宿主显式写入，并与窗口中心位置分数一起下发。
     */
    onWindowSizeRequested: ((widthPx: Int, heightPx: Int) -> Unit)? = null,
    /**
     * 排版可用的最大宽度（像素）；为 null 时使用外层布局约束的宽度。
     *
     * 窗口按整篇歌词定宽，布局约束不等于单句的排版上限，不能直接使用：
     * 否则每换一句都会按新宽度重新测量，长句还会被宽度挤成两行。
     * 浮层传入样式中的宽度上限；预览不传，使用外层约束。
     */
    maxContentWidthPx: Int? = null,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 4)

    // 当前行只在跨行时变化，轮询间隔远低于帧率即可。
    // 同一轮询同时判断是否接近唱完，以便提前扩展窗口宽度。
    val cursor by produceState(
        initialValue = cursorAt(lines, positionProvider()),
        lines,
        positionProvider,
    ) {
        while (lines.isNotEmpty()) {
            value = cursorAt(lines, positionProvider())
            delay(FloatingLinePollMs)
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = (maxContentWidthPx ?: constraints.maxWidth).coerceAtLeast(1)
        val currentIndex = cursor.index

        val row = remember(lines, style, maxWidthPx, currentIndex) {
            measureFloatingRow(
                measurer = measurer,
                line = lines.getOrNull(currentIndex),
                index = currentIndex,
                style = style,
                maxWidthPx = maxWidthPx,
                density = density.density,
                emptyText = emptyText,
            )
        }

        // 下一句提前测量：接近唱完时先按它的宽度扩展窗口，
        // 避免换行时临时扩展宽度，把长句裁在面板边缘。
        val nextRow = remember(lines, style, maxWidthPx, currentIndex) {
            lines.getOrNull(currentIndex + 1)?.let { line ->
                measureFloatingRow(
                    measurer = measurer,
                    line = line,
                    index = currentIndex + 1,
                    style = style,
                    maxWidthPx = maxWidthPx,
                    density = density.density,
                    emptyText = emptyText,
                )
            }
        }

        // 帧时钟：位置或进度变化时才写入，避免无变化时触发重绘；暂停时停止逐帧循环。
        val frameMs = remember { mutableLongStateOf(0L) }
        val latestPositionProvider = rememberUpdatedState(positionProvider)
        val latestProgressProvider = rememberUpdatedState(progressProvider)
        LaunchedEffect(isPlaying) {
            if (!isPlaying) return@LaunchedEffect
            var lastPosition = Long.MIN_VALUE
            var lastProgressBits = 0
            while (true) {
                withFrameNanos { nanos ->
                    val position = latestPositionProvider.value()
                    val progressBits = latestProgressProvider.value?.invoke()?.toRawBits() ?: 0
                    if (position != lastPosition || progressBits != lastProgressBits) {
                        lastPosition = position
                        lastProgressBits = progressBits
                        frameMs.longValue = nanos / 1_000_000L
                    }
                }
            }
        }

        // 换行滚动：保留上一行用于滚动退出。判断依据是行下标而非文本，
        // 副歌连续两句文本相同时按文本比较会被误判为未换行；改字号或对齐只重新排版，下标不变，不滚动。
        val lastRow = remember { mutableStateOf<FloatingLyricsRow?>(null) }
        val switching = remember { mutableStateOf<FloatingLyricsRow?>(null) }
        LaunchedEffect(row) {
            val previous = lastRow.value
            lastRow.value = row
            if (previous != null && previous.index != row.index) switching.value = previous
        }

        // 滚动进度使用按 key 重建的 Animatable：每次换行从 0 开始，固定 300ms 走完。
        // 不依赖帧时间戳相减，避免时间戳过期或两次换行间隔过近时进度从中途开始。
        val scroll = remember { Animatable(1f) }
        LaunchedEffect(switching.value) {
            val current = switching.value ?: return@LaunchedEffect
            scroll.snapTo(0f)
            scroll.animateTo(
                targetValue = 1f,
                animationSpec = tween(FloatingLyricsMotion.LineEnterMs.toInt(), easing = LinearEasing),
            )
            if (switching.value === current) switching.value = null
        }

        val densityValue = density.density
        val paddingHorizontalPx = style.horizontalPaddingDp * densityValue
        val paddingVerticalPx = style.verticalPaddingDp * densityValue
        val fontSizePx = style.textSizeSp * densityValue
        val featherPx = FloatingLyricsMotion.SweepFeatherEm * fontSizePx
        val cornerRadiusPx = style.cornerRadiusDp * densityValue
        val drawScratch = remember { FloatingDrawScratch() }

        val previousRow = switching.value
        // 接近唱完时将下一句也计入宽度，使宽度扩展发生在换行之前，新行进入时宽度已足够。
        val growingRow = if (cursor.nearEnd) nextRow else null
        val rowHeightPx = row.result.size.height + paddingVerticalPx * 2
        val targetWidthPx = maxOf(
            row.result.size.width + paddingHorizontalPx * 2,
            // 上一行退场的 300ms 内宽度需要覆盖它，快速收缩会把长句尾部裁在面板边缘；
            // 退场结束后宽度才收缩。
            previousRow?.let { it.result.size.width + paddingHorizontalPx * 2 } ?: 0f,
            growingRow?.let { it.result.size.width + paddingHorizontalPx * 2 } ?: 0f,
        )
        // 高度只由当前行决定，上一行与下一句不参与，换行滚动与宽度预扩都不会改变高度。
        // 只有当前行折行数变化时高度才变化。
        val targetHeightPx = rowHeightPx

        // 窗口尺寸按整篇歌词的最大排版计算一次，播放期间不变，宽高变化只在绘制阶段完成。
        // 若每换一句都修改窗口大小，系统会出现一帧尺寸与位置不一致，表现为面板朝尺寸变化方向跳动。
        val documentSize = remember(lines, style, maxWidthPx, emptyText) {
            measureDocumentSize(
                measurer = measurer,
                lines = lines,
                style = style,
                maxWidthPx = maxWidthPx,
                density = density.density,
                emptyText = emptyText,
            )
        }
        // 多留一些宽度余量：弹簧会过冲几个像素，窗口过窄会把过冲截断。
        val windowWidthPx = documentSize.width + with(density) { PanelOvershootRoom.toPx() }
        val windowHeightPx = documentSize.height
        SideEffect {
            onWindowSizeRequested?.invoke(
                windowWidthPx.roundToInt().coerceAtLeast(1),
                windowHeightPx.roundToInt().coerceAtLeast(1),
            )
        }

        // 面板尺寸动画只在绘制阶段读取，使每帧动画值变化只触发重绘而不触发重组。
        val panelWidth = animateFloatAsState(
            targetValue = targetWidthPx,
            animationSpec = PanelWidthSpring,
            label = "floating-panel-width",
        )
        val panelHeight = animateFloatAsState(
            targetValue = targetHeightPx,
            animationSpec = PanelHeightSpring,
            label = "floating-panel-height",
        )

        val textColor = Color(style.textColorArgb)
        val background = Color(style.backgroundArgb)
        val ringColor = MaterialTheme.colorScheme.primary
        val ringStrokePx = with(density) { RingStrokeDp.toPx() }
        val ringInsetPx = ringStrokePx / 2f
        // 绘制中重复使用的路径与测量对象复用，避免在绘制阶段分配。
        val ringPath = remember { Path() }
        val ringMeasure = remember { PathMeasure() }
        val ringSegment = remember { Path() }
        val panelPath = remember { Path() }

        Box(
            modifier = Modifier
                .size(
                    width = with(density) { windowWidthPx.roundToInt().coerceAtLeast(1).toDp() },
                    height = with(density) { windowHeightPx.roundToInt().coerceAtLeast(1).toDp() },
                )
                .drawBehind {
                    // 读取帧时钟，使绘制在每帧重新计算位置与滚动。
                    frameMs.longValue
                    val position = positionProvider()

                    // 面板比窗口窄时居中显示，窗口多出的部分仅作为动画余量。
                    val panelLeft = ((size.width - panelWidth.value) / 2f).coerceAtLeast(0f)
                    val panelTop = ((size.height - panelHeight.value) / 2f).coerceAtLeast(0f)
                    val viewportWidth = panelWidth.value.coerceAtMost(size.width)
                    val viewportHeight = panelHeight.value.coerceAtMost(size.height)

                    if (style.backgroundAlpha > 0f) {
                        drawRoundRect(
                            color = background.copy(alpha = style.backgroundAlpha),
                            topLeft = Offset(panelLeft, panelTop),
                            size = Size(viewportWidth, viewportHeight),
                            cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                        )
                    }

                    // 进度描边：沿面板圆角边缘绘制一圈，主题色部分表示已播放进度。
                    if (progressProvider != null &&
                        viewportWidth > ringInsetPx * 2 &&
                        viewportHeight > ringInsetPx * 2
                    ) {
                        val progress = progressProvider().coerceIn(0f, 1f)
                        val ring = ringPath
                        ring.reset()
                        ring.addRoundRect(
                            RoundRect(
                                rect = Rect(
                                    panelLeft + ringInsetPx,
                                    panelTop + ringInsetPx,
                                    panelLeft + viewportWidth - ringInsetPx,
                                    panelTop + viewportHeight - ringInsetPx,
                                ),
                                cornerRadius = CornerRadius(
                                    (cornerRadiusPx - ringInsetPx).coerceAtLeast(0f),
                                    (cornerRadiusPx - ringInsetPx).coerceAtLeast(0f),
                                ),
                            ),
                        )
                        drawPath(
                            path = ring,
                            color = textColor.copy(alpha = textColor.alpha * RingTrackAlpha),
                            style = Stroke(width = ringStrokePx),
                        )
                        if (progress > 0f) {
                            ringMeasure.setPath(ring, false)
                            ringSegment.reset()
                            ringMeasure.getSegment(
                                startDistance = 0f,
                                stopDistance = ringMeasure.length * progress,
                                destination = ringSegment,
                                startWithMoveTo = true,
                            )
                            drawPath(
                                path = ringSegment,
                                color = ringColor,
                                style = Stroke(width = ringStrokePx, cap = StrokeCap.Round),
                            )
                        }
                    }

                    val switch = switching.value
                    val eased = FloatingLyricsMotion.lineEase(scroll.value)
                    // 位移为一行高度：旧行整行向上移出，新行整行从下方升入，
                    // 两行在面板内交错，超出面板的部分会被裁剪。
                    val travel = max(
                        rowHeightPx,
                        switch?.let { it.result.size.height + paddingVerticalPx * 2 } ?: 0f,
                    )

                    // 裁剪到面板的圆角矩形，避免滚动时在透明圆角处露出直角边缘。
                    panelPath.reset()
                    panelPath.addRoundRect(
                        RoundRect(
                            rect = Rect(panelLeft, panelTop, panelLeft + viewportWidth, panelTop + viewportHeight),
                            cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                        ),
                    )
                    clipPath(panelPath) {
                        if (switch != null && eased < 1f) {
                            drawLyricRow(
                                row = switch,
                                position = position,
                                textColor = textColor,
                                topLeft = Offset(
                                    x = panelLeft + rowLeft(switch, viewportWidth, paddingHorizontalPx, style.alignment),
                                    y = panelTop + paddingVerticalPx - eased * travel,
                                ),
                                textScale = 1f,
                                featherPx = featherPx,
                                liftWords = false,
                                scratch = drawScratch,
                            )
                        }

                        drawLyricRow(
                            row = row,
                            position = position,
                            textColor = textColor,
                            topLeft = Offset(
                                x = panelLeft + rowLeft(row, viewportWidth, paddingHorizontalPx, style.alignment),
                                y = panelTop + paddingVerticalPx + (1f - eased) * travel,
                            ),
                            textScale = FloatingLyricsMotion.LineEnterScale +
                                (1f - FloatingLyricsMotion.LineEnterScale) * eased,
                            featherPx = featherPx,
                            liftWords = true,
                            scratch = drawScratch,
)
                    }
                },
        )
    }
}

/**
 * 当前行轮询间隔。
 *
 * 只判断是否跨行与是否接近唱完，一次二分查找的开销可以忽略；
 * 取 100ms 是为了让宽度预扩的起点不因轮询间隔被推迟。
 */
private const val FloatingLinePollMs = 100L

/** 窗口比内容多留的宽度：弹簧会过冲几个像素，窗口过窄会把过冲截断。 */
internal val PanelOvershootRoom = 12.dp

/** 进度描边宽度。 */
private val RingStrokeDp = 2.dp

/** 未播放进度部分的描边透明度：保留轨迹可见，又不覆盖歌词。 */
private const val RingTrackAlpha = 0.22f

/**
 * 面板宽度弹簧：偏硬、略欠阻尼，几十毫秒内完成大部分变化并保留少量回弹。
 *
 * 前段变化快，能在预扩时间（280..700ms）内到位；欠阻尼产生回弹效果。
 * 过冲约为行程的 1% 至 2%，面板两侧仍保留内边距，不会裁剪文字。
 */
private val PanelWidthSpring = spring<Float>(dampingRatio = 0.8f, stiffness = 650f)

/** 面板高度弹簧：高度只在当前行折行数变化时变化，使用临界阻尼，不产生回弹。 */
private val PanelHeightSpring = spring<Float>(dampingRatio = 1f, stiffness = 600f)

/** 轮询结果：当前行下标，以及是否已进入接近唱完的预扩窗口。 */
private data class FloatingCursor(val index: Int, val nearEnd: Boolean)

/** 计算一次轮询结果：当前行下标，以及该行距唱完是否进入预扩时间。 */
private fun cursorAt(lines: List<LyricLine>, positionMs: Long): FloatingCursor {
    if (lines.isEmpty()) return FloatingCursor(-1, false)
    val index = currentLineIndex(lines, positionMs)
    val line = lines.getOrNull(index) ?: return FloatingCursor(index, false)
    val lead = preExpandLeadMs(line)
    val nearEnd = lead > 0L && positionMs >= line.endMs - lead
    return FloatingCursor(index, nearEnd)
}

/** 一行的排版结果；[index] 是它在整篇歌词中的下标，用于判断是否真正换行。 */
private class FloatingLyricsRow(
    val index: Int,
    val result: TextLayoutResult,
    val line: LyricLine?,
    val charTimes: FloatArray?,
    val rowTops: List<Float>,
    val rowBottoms: List<Float>,
    val liftEm: Float,
    val liftWords: List<FloatingLiftWord>,
)

/** 需要上浮的词及其按视觉行拆分的字形矩形，坐标为行内局部坐标。 */
private class FloatingLiftWord(
    val startMs: Long,
    val endMs: Long,
    val segments: List<FloatingLiftSegment>,
)

/** 字形矩形与上浮到位后的矩形；后者在排版时计算，避免逐帧平移时分配。 */
private class FloatingLiftSegment(val rect: Rect, val liftedRect: Rect)

/** 绘制阶段复用的词级上浮列表、路径与羽化画刷。 */
private class FloatingDrawScratch {
    val lifts = ArrayList<FloatingWordLift>(8)
    var liftCount = 0
    val maskPath = Path()
    val fullPath = Path()
    val clipPath = Path()
    val settledPath = Path()
}

/** 当前帧需要上浮的词：字形矩形、上浮矩形、位移与是否已到位。 */
private class FloatingWordLift(
    var rect: Rect,
    var liftedRect: Rect,
    var dyPx: Float,
    var settled: Boolean,
)

/** 整篇歌词排版后的最大尺寸（含内边距）；窗口按此尺寸确定，播放期间不再修改。 */
private class DocumentSize(val width: Float, val height: Float)

/**
 * 测量整篇歌词，取最大的宽与高。
 *
 * 只在换歌、修改样式或屏宽变化时执行，使窗口在整个播放期间保持不变。
 * 窗口若在播放中改变尺寸，系统会出现一帧尺寸与位置不一致。
 * 不保留单行排版结果以节省内存，逐句排版时重新测量。
 */
private fun measureDocumentSize(
    measurer: TextMeasurer,
    lines: List<LyricLine>,
    style: FloatingLyricsStyle,
    maxWidthPx: Int,
    density: Float,
    emptyText: String,
): DocumentSize {
    val paddingWidth = style.horizontalPaddingDp * density * 2
    val paddingHeight = style.verticalPaddingDp * density * 2
    val innerMaxWidth = (maxWidthPx - paddingWidth).toInt().coerceAtLeast(1)
    val textStyle = textStyleOf(style)

    fun measure(text: String): DocumentSize {
        val result = measurer.measure(
            text = text,
            style = textStyle,
            overflow = TextOverflow.Clip,
            constraints = Constraints(maxWidth = innerMaxWidth),
        )
        return DocumentSize(result.size.width + paddingWidth, result.size.height + paddingHeight)
    }

    if (lines.isEmpty()) return measure(emptyText)

    var width = 0f
    var height = 0f
    lines.forEach { line ->
        val size = measure(line.text)
        if (size.width > width) width = size.width
        if (size.height > height) height = size.height
    }
    return DocumentSize(width, height)
}

/**
 * 测量当前行。
 *
 * 浮层只绘制一行，没有上下文行：只测量当前行，换曲与拖动进度都不会排版整篇歌词。
 */
private fun measureFloatingRow(
    measurer: TextMeasurer,
    line: LyricLine?,
    index: Int,
    style: FloatingLyricsStyle,
    maxWidthPx: Int,
    density: Float,
    emptyText: String,
): FloatingLyricsRow {
    val innerMaxWidth = (maxWidthPx - style.horizontalPaddingDp * 2 * density).toInt().coerceAtLeast(1)
    val text = line?.text ?: emptyText
    val result = measurer.measure(
        text = text,
        style = textStyleOf(style),
        overflow = TextOverflow.Clip,
        constraints = Constraints(maxWidth = innerMaxWidth),
    )
    val liftEm = FloatingLyricsMotion.WordLiftEm * style.textSizeSp * density
    return FloatingLyricsRow(
        index = index,
        result = result,
        line = line,
        charTimes = line?.let { charProgressTimes(it) },
        rowTops = List(result.lineCount) { result.getLineTop(it) },
        rowBottoms = List(result.lineCount) { result.getLineBottom(it) },
        liftEm = liftEm,
        liftWords = buildFloatingLiftWords(line, result, liftEm),
    )
}

/** 预先测量每个词的字形矩形；只在排版变化时执行，逐帧只计算上浮高度。 */
private fun buildFloatingLiftWords(
    line: LyricLine?,
    result: TextLayoutResult,
    liftEm: Float,
): List<FloatingLiftWord> {
    if (line == null) return emptyList()
    val words = line.words
    if (words.size < 2) return emptyList()
    if (line.text.isEmpty()) return emptyList()
    if (line.endMs <= line.startMs) return emptyList()
    if (liftEm < 0.01f) return emptyList()

    val lifts = ArrayList<FloatingLiftWord>(words.size)
    var charStart = 0
    for (word in words) {
        val charEnd = (charStart + word.text.length).coerceAtMost(line.text.length)
        if (charEnd <= charStart) continue

        val segments = ArrayList<FloatingLiftSegment>(1)
        var index = charStart
        while (index < charEnd) {
            val visualRow = result.getLineForOffset(index)
            var last = index
            while (last + 1 < charEnd && result.getLineForOffset(last + 1) == visualRow) last++

            val head = result.getBoundingBox(index)
            val tail = result.getBoundingBox(last)
            val rect = Rect(
                left = min(head.left, tail.left),
                top = min(head.top, tail.top),
                right = max(head.right, tail.right),
                bottom = max(head.bottom, tail.bottom),
            )
            if (rect.width > 0f && rect.height > 0f) {
                segments += FloatingLiftSegment(
                    rect = rect,
                    liftedRect = Rect(
                        left = rect.left,
                        top = rect.top - liftEm,
                        right = rect.right,
                        bottom = rect.bottom - liftEm,
                    ),
                )
            }
            index = last + 1
        }
        if (segments.isNotEmpty()) {
            lifts += FloatingLiftWord(word.startMs, word.endMs, segments)
        }
        charStart = charEnd
    }
    return lifts
}

private fun FloatingLyricsAlignment.toTextAlign(): TextAlign = when (this) {
    FloatingLyricsAlignment.Start -> TextAlign.Start
    FloatingLyricsAlignment.Center -> TextAlign.Center
    FloatingLyricsAlignment.End -> TextAlign.End
}

/**
 * 文字样式。
 *
 * 字重取自模型档位，仅使用系统字体实际提供的档位（400/500/700）：
 * 写 600 时系统字体会回落到 Medium，导致字重不足。
 */
private fun textStyleOf(style: FloatingLyricsStyle): TextStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = style.textSizeSp.sp,
    fontWeight = FontWeight(style.fontWeight),
    textAlign = style.alignment.toTextAlign(),
)

/** 一行在窗口中的左边界：面板宽度在动画中，行需按对齐方式贴着当前宽度定位。 */
private fun rowLeft(
    row: FloatingLyricsRow,
    viewportWidthPx: Float,
    paddingHorizontalPx: Float,
    alignment: FloatingLyricsAlignment,
): Float = when (alignment) {
    FloatingLyricsAlignment.Start -> paddingHorizontalPx
    FloatingLyricsAlignment.Center -> (viewportWidthPx - row.result.size.width) / 2f
    FloatingLyricsAlignment.End -> viewportWidthPx - paddingHorizontalPx - row.result.size.width
}

/**
 * 绘制一行：先绘制整行的未唱色，再点亮已唱部分。
 *
 * 有逐字时间轴时按字符推算位置（折行时按视觉行分带，避免上一行尾部被横向裁掉），
 * 已唱的词再单独上浮；没有时间轴时整行一起点亮，不按水平比例推测已唱字符。
 */
private fun DrawScope.drawLyricRow(
    row: FloatingLyricsRow,
    position: Long,
    textColor: Color,
    topLeft: Offset,
    textScale: Float,
    featherPx: Float,
    liftWords: Boolean,
    scratch: FloatingDrawScratch,
) {
    val unsung = textColor.copy(alpha = textColor.alpha * FloatingLyricsTone.Unsung)
    val sung = textColor.copy(alpha = textColor.alpha * FloatingLyricsTone.Sung)

    // 以行的下沿中点为缩放中心，使行从底部放大进入。
    val pivot = Offset(
        x = topLeft.x + row.result.size.width / 2f,
        y = topLeft.y + row.result.size.height,
    )
    scale(scaleX = textScale, scaleY = textScale, pivot = pivot) {
        translate(left = topLeft.x, top = topLeft.y) {
            val drawContent: DrawScope.() -> Unit = {
                drawRowContent(
                    row = row,
                    position = position,
                    textColor = textColor,
                    unsung = unsung,
                    sung = sung,
                    featherPx = featherPx,
                    scratch = scratch,
                )
            }

            val liftCount = if (liftWords) {
                fillFloatingLifts(row, position, scratch)
            } else {
                0
            }
            if (liftCount == 0) {
                drawContent()
                return@translate
            }

            // 先绘制未上浮的文字，再单独绘制上浮的词，
            // 否则原位置会残留未上浮的文字，形成重影。
            val lifted = scratch.maskPath
            lifted.reset()
            for (index in 0 until liftCount) lifted.addRect(scratch.lifts[index].rect)
            val mask = scratch.fullPath
            mask.reset()
            mask.addRect(
                Rect(
                    left = -topLeft.x,
                    top = -topLeft.y,
                    right = size.width - topLeft.x,
                    bottom = size.height - topLeft.y,
                ),
            )
            val clipped = scratch.clipPath
            clipped.reset()
            clipped.op(mask, lifted, PathOperation.Difference)
            clipPath(clipped) { drawContent() }

            // 已到位的词位移相同，合并为一次裁剪与一次绘制。
            var settledDy = Float.NaN
            for (index in 0 until liftCount) {
                val lift = scratch.lifts[index]
                if (lift.settled) {
                    settledDy = lift.dyPx
                    break
                }
            }
            if (!settledDy.isNaN()) {
                val clip = scratch.settledPath
                clip.reset()
                for (index in 0 until liftCount) {
                    val lift = scratch.lifts[index]
                    if (lift.settled) clip.addRect(lift.liftedRect)
                }
                clipPath(clip) {
                    translate(top = -settledDy) { drawContent() }
                }
            }

            for (index in 0 until liftCount) {
                val lift = scratch.lifts[index]
                if (lift.settled) continue
                clipRect(
                    left = lift.rect.left,
                    top = lift.rect.top - lift.dyPx,
                    right = lift.rect.right,
                    bottom = lift.rect.bottom - lift.dyPx,
                ) {
                    translate(top = -lift.dyPx) { drawContent() }
                }
            }
        }
    }
}

/** 计算当前时刻需要上浮的词并写入复用列表，避免逐帧分配对象。 */
private fun fillFloatingLifts(
    row: FloatingLyricsRow,
    position: Long,
    scratch: FloatingDrawScratch,
): Int {
    scratch.liftCount = 0
    val words = row.liftWords
    if (words.isEmpty() || row.liftEm < 0.01f) return 0

    for (word in words) {
        val lift = FloatingLyricsMotion.wordLift((position - word.startMs).toFloat())
        if (lift <= FloatingLyricsMotion.WordLiftVisible) continue
        val settled = lift >= FloatingLyricsMotion.WordLiftSettled
        val dy = if (settled) row.liftEm else row.liftEm * lift
        for (segment in word.segments) {
            val index = scratch.liftCount
            if (index < scratch.lifts.size) {
                val entry = scratch.lifts[index]
                entry.rect = segment.rect
                entry.liftedRect = segment.liftedRect
                entry.dyPx = dy
                entry.settled = settled
            } else {
                scratch.lifts.add(
                    FloatingWordLift(segment.rect, segment.liftedRect, dy, settled),
                )
            }
            scratch.liftCount = index + 1
        }
    }
    return scratch.liftCount
}

/** 绘制一行文字的底色与点亮层；上浮的词由外层裁剪到自身矩形后重绘。 */
private fun DrawScope.drawRowContent(
    row: FloatingLyricsRow,
    position: Long,
    textColor: Color,
    unsung: Color,
    sung: Color,
    featherPx: Float,
    scratch: FloatingDrawScratch,
) {
    val line = row.line
    if (line == null) {
        drawText(
            textLayoutResult = row.result,
            color = textColor.copy(alpha = textColor.alpha * FloatingLyricsTone.Empty),
            topLeft = Offset.Zero,
        )
        return
    }

    drawText(textLayoutResult = row.result, color = unsung, topLeft = Offset.Zero)

    val times = row.charTimes
    if (times == null) {
        val lit = lineLightProgress(position, line)
        if (lit > 0f) {
            drawText(
                textLayoutResult = row.result,
                color = sung.copy(alpha = sung.alpha * lit),
                topLeft = Offset.Zero,
            )
        }
        return
    }

    val progress = lineProgress(position, line.startMs, line.endMs)
    if (progress == null) {
        // 行时长无效时无法推算擦色：整行点亮，避免该句一直停留在未唱色。
        drawText(textLayoutResult = row.result, color = sung, topLeft = Offset.Zero)
        return
    }
    if (progress <= 0f) return
    val sweep = charSweep(times, progress) ?: return

    val charBox = row.result.getBoundingBox(sweep.charIndex)
    val rowIndex = row.result.getLineForOffset(sweep.charIndex)
    val right = charBox.left + charBox.width * sweep.fraction
    val width = row.result.size.width.toFloat()
    val brush = sweepBrush(
        right = right,
        color = sung,
        featherPx = featherPx,
        widthPx = width,
    )
    val lastRow = rowIndex.coerceIn(0, row.rowTops.lastIndex)

    for (index in 0..lastRow) {
        clipRect(
            left = 0f,
            top = row.rowTops[index],
            right = width,
            bottom = row.rowBottoms[index],
        ) {
            if (index < lastRow) {
                drawText(textLayoutResult = row.result, color = sung, topLeft = Offset.Zero)
            } else {
                clipRect(right = right) {
                    drawText(
                        textLayoutResult = row.result,
                        brush = brush,
                        topLeft = Offset.Zero,
                    )
                }
            }
        }
    }
}

/** 擦色渐变：在边界前一段渐变为透明，避免出现硬边。 */
private fun sweepBrush(
    right: Float,
    color: Color,
    featherPx: Float,
    widthPx: Float,
): Brush {
    val width = widthPx.coerceAtLeast(1f)
    val rightStop = (right / width).coerceIn(0f, 1f)
    val edgeStop = ((right - featherPx).coerceAtLeast(0f) / width).coerceIn(0f, rightStop)
    // 透明端沿用相同色相，避免边缘插值到透明黑后比整行点亮更灰。
    val transparent = color.copy(alpha = 0f)
    return if (edgeStop <= 0f) {
        Brush.horizontalGradient(0f to color, rightStop to transparent, endX = width)
    } else {
        Brush.horizontalGradient(
            0f to color,
            edgeStop to color,
            rightStop to transparent,
            endX = width,
        )
    }
}
