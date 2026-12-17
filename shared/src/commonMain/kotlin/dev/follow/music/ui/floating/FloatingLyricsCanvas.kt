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

// 位置只进绘制、不进组合；观感常数在 FloatingLyricsStyleSpec
// agents see: .agents/memories/codes/ui-FloatingLyricsCanvas.md#浮层画布的性能取舍
/**
 * 悬浮歌词的画布。
 *
 * 浮层与设置页的预览共用这一个组件：同一套排版与扫色，预览看到的就是屏幕上会看到的样子。
 *
 * 观感参照 Apple Music 与 spicy-lyrics-mobile 的单行做法：
 *  - 整块只有一行，用系统字体的粗体；
 *  - 文字只有一种颜色，唱到的部分提到接近不透明，没唱到的压得很暗；
 *  - 有词级时间时逐字擦色、唱到的词微微上浮；没有时整行一起亮；
 *  - 换行是一整行的滚动：新行从下方升上来、旧行滚出去一整行高度，
 *    滚到面板外的部分直接不渲染，于是看起来像相邻的两句在推着走；
 *  - **面板**的宽高跟着歌词长短走弹簧，而**窗口**按整篇歌词的最大排版定死一次：
 *    窗口在播放期间改尺寸，系统必然有一帧尺寸与位置对不上，就是那种方向性闪跳。
 *
 * 三条实现约束：
 *  1. 帧循环只写一个状态，且只被绘制阶段读取，位置推进与换行滚动因此只重画、不重组；
 *  2. 文字排版只量当前这一行，键是「歌词 + 样式 + 可用宽度 + 当前行」；
 *  3. 当前行按固定节拍轮询，只有跨行才触发一次重组。
 */
@Composable
fun FloatingLyricsCanvas(
    lines: List<LyricLine>,
    style: FloatingLyricsStyle,
    positionProvider: () -> Long,
    modifier: Modifier = Modifier,
    emptyText: String = "暂无歌词",
    /** 播放时钟是否在推进：暂停时停掉逐帧时钟，只靠宿主事件触发重绘。 */
    isPlaying: Boolean = true,
    /** 歌曲播放进度（0..1），沿胶囊边缘画一圈描边；null 表示不画。 */
    progressProvider: (() -> Float)? = null,
    /**
     * 需要的窗口尺寸（内容像素）：整篇歌词的最大排版，一首歌只报一次。
     *
     * 窗口尺寸由宿主显式写入，位置（窗口中心分数）与它一起下发。
     */
    onWindowSizeRequested: ((widthPx: Int, heightPx: Int) -> Unit)? = null,
    /**
     * 排版可用的最大宽度（像素）。
     *
     * 窗口按整篇歌词定宽，布局约束不等于句子的排版上限，不能拿它当上限：
     * 那样每换一句都会按新宽度重量一次，长句还会被宽度反过来挤成两行。
     * 浮层传样式里的宽度上限；预览不传，用外层给的约束。
     */
    maxContentWidthPx: Int? = null,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 4)

    // 当前行只在跨行时才变，轮询节拍比帧率低两个数量级即可。
    // 同一次轮询顺带判断「是不是快唱完了」：窗口宽度要提前扩。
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

        // 下一句提前量好：快唱完时先按它的宽度把窗口扩开，
        // 换行那一帧就不必再临时扩展宽度——临时扩展会把长句裁在面板边缘，看起来像被挤压。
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

        // 帧时钟：只在内容真的变化时写一次，播放中逐帧刷新，暂停时停掉逐帧循环。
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

        // 换行滚动：留住上一行做滚出。判断用行下标而不是文字——副歌连着两句一模一样，
        // 按文字比会当成「没换行」而不滚。改字号或改对齐只是重排版，下标没变，所以不滚。
        val lastRow = remember { mutableStateOf<FloatingLyricsRow?>(null) }
        val switching = remember { mutableStateOf<FloatingLyricsRow?>(null) }
        LaunchedEffect(row) {
            val previous = lastRow.value
            lastRow.value = row
            if (previous != null && previous.index != row.index) switching.value = previous
        }

        // 滚动的进度用一个 keyed Animatable：每次换行都从 0 起、固定 300ms 走完，
        // 不再靠帧时间戳相减。之前那套一旦时间戳过期或两次换行靠得太近，
        // 进度就会从半路开始，表现出来就是「有时没有动画」。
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
        // 快唱完时把下一句也算进**宽度**：扩发生在换行之前，新句落地时宽度已经够了。
        val growingRow = if (cursor.nearEnd) nextRow else null
        val rowHeightPx = row.result.size.height + paddingVerticalPx * 2
        val targetWidthPx = maxOf(
            row.result.size.width + paddingHorizontalPx * 2,
            // 上一行退场那 300ms 里宽度要罩得住它：缩得太快会把长句的尾巴裁在面板边缘上，
            // 看着就像上一句被强制换行了。退场结束之后宽度才往回缩。
            previousRow?.let { it.result.size.width + paddingHorizontalPx * 2 } ?: 0f,
            growingRow?.let { it.result.size.width + paddingHorizontalPx * 2 } ?: 0f,
        )
        // 高度只由当前这一行决定：上一行和下一句都不参与，换行滚动与预扩宽度都不会带动高度。
        // 只有当前行自己折成两行时高度才变，那是这句歌词本身需要的空间。
        val targetHeightPx = rowHeightPx

        // 窗口尺寸按**整篇歌词**的最大排版算一次：一首歌里窗口不动，宽高动效全在绘制里做。
        // 每换一句就改窗口大小，系统一定有一帧「宽是新的、位置是旧的」，
        // 表现出来就是面板朝尺寸变化的方向跳一下再回来，这个跳是压不住的。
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
        // 多给一点宽度余量：弹簧会过冲几个像素，窗口太紧会把过冲切平。
        val windowWidthPx = documentSize.width + with(density) { PanelOvershootRoom.toPx() }
        val windowHeightPx = documentSize.height
        SideEffect {
            onWindowSizeRequested?.invoke(
                windowWidthPx.roundToInt().coerceAtLeast(1),
                windowHeightPx.roundToInt().coerceAtLeast(1),
            )
        }

        // 只在这里取状态、只在绘制里读：颜色与尺寸变化不触发重组，动画每帧只让画布重绘。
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
        // 每帧都要用的路径与测量对象都复用，不在绘制里分配。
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
                    // 读一下帧时钟，让绘制在每帧都重算一次位置与滚动。
                    frameMs.longValue
                    val position = positionProvider()

                    // 面板比窗口窄时居中：窗口是为动画留的余量，视觉上只有面板这一块。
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

                    // 进度描边：沿着胶囊的圆角走一圈，主题色这一段是已播部分。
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
                    // 行程是一整行：旧行整行滚出上沿、新行整行从下沿升上来，
                    // 两行在窗口里交会，界外的部分被裁掉，因此看着像相邻两句在推着走。
                    val travel = max(
                        rowHeightPx,
                        switch?.let { it.result.size.height + paddingVerticalPx * 2 } ?: 0f,
                    )

                    // 裁到底板的圆角矩形：滚出去的一行不会在透明的圆角上留下方角。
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
 * 当前行轮询节拍。
 *
 * 只判断「有没有跨行」与「是不是快唱完了」两件事，一次二分查找的成本可以忽略；
 * 取 100ms 是为了让宽度预扩的起点别被节拍拖慢半拍。
 */
private const val FloatingLinePollMs = 100L

/** 窗口比版心多留的宽度：弹簧过冲几个像素，窗口太紧会把过冲切平。 */
internal val PanelOvershootRoom = 12.dp

/** 进度描边的粗细。 */
private val RingStrokeDp = 2.dp

/** 未播放那一段描边的透明度：看得见轨迹，又不会盖过歌词。 */
private const val RingTrackAlpha = 0.22f

/**
 * 宽度的弹簧：偏硬、略欠阻尼，几十毫秒就走完大段，只留一点点回弹。
 *
 * 前段快，所以预扩那些时间（280..700ms）足够它到位；欠阻尼那点是「弹簧感」的来源。
 * 过冲只有行程的百分之一二，而面板两侧还保留内边距，文字不会被它裁到。
 */
private val PanelWidthSpring = spring<Float>(dampingRatio = 0.8f, stiffness = 650f)

/** 高度的弹簧：高度只在当前行折行数变化时才动，用临界阻尼，不弹。 */
private val PanelHeightSpring = spring<Float>(dampingRatio = 1f, stiffness = 600f)

/** 轮询结果：当前行下标，以及是不是已经进入「快唱完」的预扩窗口。 */
private data class FloatingCursor(val index: Int, val nearEnd: Boolean)

/** 一次轮询要的判断：当前行是哪句、这一句离唱完还有多久。 */
private fun cursorAt(lines: List<LyricLine>, positionMs: Long): FloatingCursor {
    if (lines.isEmpty()) return FloatingCursor(-1, false)
    val index = currentLineIndex(lines, positionMs)
    val line = lines.getOrNull(index) ?: return FloatingCursor(index, false)
    val lead = preExpandLeadMs(line)
    val nearEnd = lead > 0L && positionMs >= line.endMs - lead
    return FloatingCursor(index, nearEnd)
}

/** 一行的排版结果；[index] 是它在整篇歌词里的下标，用来判断是不是真的换了行。 */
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

/** 一个需要上浮的词及其按视觉行拆开的字形矩形，均在行内局部坐标。 */
private class FloatingLiftWord(
    val startMs: Long,
    val endMs: Long,
    val segments: List<FloatingLiftSegment>,
)

/** 字形矩形与已到位时的上移矩形；后者在排版时算好，逐帧不再平移分配。 */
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

/** 当前帧该抬起的词：字形矩形、抬起高度与是否已到位。 */
private class FloatingWordLift(
    var rect: Rect,
    var liftedRect: Rect,
    var dyPx: Float,
    var settled: Boolean,
)

/** 整篇歌词排版后的最大尺寸（含内边距）；窗口就按它定，播放期间不再改。 */
private class DocumentSize(val width: Float, val height: Float)

/**
 * 量一遍整篇歌词，取最大的宽与高。
 *
 * 只有换歌、改样式、改屏宽时才会跑：换来的是「窗口在整个播放期间不动」，
 * 而窗口一旦在播放中改尺寸，系统必然有一帧尺寸与位置对不上（方向性闪跳）。
 * 单行排版结果不保留，占内存没必要，逐句排版时再量一次。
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
 * 量出当前这一行。
 *
 * 浮层只画一行，因此没有「上下文行」的量法：整篇歌词里只有当前行会进测量，
 * 换曲与拖动进度都不会把整篇排一遍。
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

/** 预先量出每个词的字形矩形；量宽只在排版变化时做一次，逐帧只算上浮高度。 */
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
 * 字重直接取模型里的档位，且只给系统字体真正带有的档位（400/500/700）：
 * 写 600 时系统字体没有这一档，会回落到 Medium，看起来就是不够粗。
 */
private fun textStyleOf(style: FloatingLyricsStyle): TextStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = style.textSizeSp.sp,
    fontWeight = FontWeight(style.fontWeight),
    textAlign = style.alignment.toTextAlign(),
)

/** 一行在窗口里的左边界：宽度在动画中，行要按对齐方式贴着当前宽度摆。 */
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
 * 画一行：先铺整行的未唱色，再点亮唱过的部分。
 *
 * 有逐字时间轴时按字符推位置（折行按视觉行分带，避免上一行尾部被横坐标裁掉），
 * 唱到的词再单独抬起来一点；没有时间轴时整行一起亮，不按水平比例猜唱到第几个字。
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

    // 缩放绕行的下沿中点：行像从底部长出来，与参考项目一致。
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

            // 先把没抬起来的字画掉，再把抬起来的词各画一遍。
            // 不这么做就会在原地留一份没上浮的字，看着像重影。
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

            // 已经到位的词位移相同，并成一次裁剪与一次重画。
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

/** 当前时刻该抬起一截的词；计算直接写入复用列表，避免逐帧分配对象。 */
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

/** 一行文字的底色与点亮层；上浮的词会被外层裁到自己的矩形里重画。 */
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
        // 行时长无效时无法推擦色：整行点亮，否则这一句会永远停在未唱色。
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
    // 透明端沿用同色相，避免擦色边缘插值到透明黑后比整行点亮发灰。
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
