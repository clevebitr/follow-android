package dev.follow.music.ui.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.follow.music.core.FloatingLyricsMotion
import dev.follow.music.core.LyricLine
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Apple Music 风格的逐字歌词。
 *
 * 三层视觉约定：当前行不透明、非当前行按距离衰减并按远近分级模糊、换行时整块按弹簧上移，
 * 当前行稳定停在视口上部三分之一处。
 *
 * 擦色只对带词级时间轴的行生效：有词级时间轴时按字符推进，没有时整行随行首一次性点亮，
 * 不使用下一行的起始时间反推当前唱到哪个字。唱到的词按轻微欠阻尼弹簧上浮，
 * 尾音逐字符强调与辉光已按需求移除。
 *
 * 前奏与间奏的圆点行插在当前句下方：圆点出现时不滚动已唱句，只在下方展开高度
 * 将后续歌词向下推，下一句开始时空间收起并滑到焦点。
 *
 * 圆括号包裹的和声/对唱副行排在主行下方，主行成为当前行时展开滑入、离开后收起淡出。
 *
 * 手动拖动带惯性，停手后恢复自动跟随。
 */
// 折行歌词按视觉行分带裁剪擦色
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#逐字擦色的绘制约束
// 间奏圆点按间隔时间编排呼吸与点亮
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#前奏与间奏的等待圆点
// 上浮的词须遮掉原位置再平移重画
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#词级上浮的遮罩重画
// 动效值在图层块里读，不触发整窗重组
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#动效值只写图层属性
// 歌词页字重由内置可变字体的 wght 轴控制，不再重复绘制仿粗体
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#内置可变字体与字重
// 逐行位置弹簧保留速度并按延迟入队
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#逐行位置弹簧与入场动效
// 和声副行排在主行下方并展开占位
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#对唱和声副行的分组
// 拖动松手后的惯性滚动按帧衰减
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#拖动惯性与回弹
// 缩放弹簧不叠加阶梯延迟，句尾词级上浮平滑回落
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#缩放同步与句尾回落
// 句尾羽化铺在边界前方，重叠行继续高亮
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#句尾擦色与重叠行高亮
// 大跳转整列慢弹簧，不逐行错峰
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#拖进度条大跳转的整列滚动
// 首屏歌词后台预热并幕后组合
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#首屏歌词的预热与幕后组合
// 歌词测量器不得跨线程复用
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#首屏歌词的预热与幕后组合
// 渲染带外跳过绘制并入单层图层
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#渲染带剔除与单层图层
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
    /** 播放器是否处于暂停（不含拖动进度条）；暂停时非当前行会轻微放大。 */
    paused: Boolean = !isPlaying,
    /** 当前行稳定后的中心纵坐标（相对本组件顶部）；退出时用于把歌词视口高度居中。 */
    onActiveAnchorChanged: (Float) -> Unit = {},
    /** 进入组合时直接落到当前句，不播整列滑入动画；收起中途切页时用。 */
    instantEntry: Boolean = false,
    /** 页面是否处于可见状态；切到其他页时停止歌词时钟与弹簧帧循环。 */
    activeProvider: () -> Boolean = { true },
    /** 进入页面前已在后台算好的排版；内容与尺寸对不上时返回 null 并回退到主线程测量。 */
    premeasuredLayout: () -> LyricLayout? = { null },
    emptyContent: (@Composable () -> Unit)? = null,
) {
    if (lines.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            emptyContent?.invoke()
        }
        return
    }

    val lyricFontFamily = rememberLyricFontFamily()
    val resolvedStyle = remember(style, lyricFontFamily) {
        if (style.fontFamily == null) style.copy(fontFamily = lyricFontFamily) else style
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val density = LocalDensity.current
        val viewportWidthPx = constraints.maxWidth
        val viewportHeightPx = constraints.maxHeight.toFloat()

        val measurer = rememberTextMeasurer(cacheSize = 4)
        val layout = remember(lines, viewportWidthPx, resolvedStyle, density) {
            // 后台预热结果只读且与本次输入完全一致时直接复用，
            // 避免首次进入歌词页时在主线程解包字体并逐行排版。
            premeasuredLayout()?.takeIf { cached ->
                cached.widthPx == viewportWidthPx &&
                    cached.lines == lines &&
                    cached.style == resolvedStyle &&
                    cached.density == density
            } ?: LyricLayout.measure(
                measurer = measurer,
                lines = lines,
                widthPx = viewportWidthPx,
                density = density,
                style = resolvedStyle,
            )
        }

        val topSpacerPx = viewportHeightPx * resolvedStyle.alignFraction
        val bottomSpacerPx = viewportHeightPx - topSpacerPx
        val maxScrollPx = (topSpacerPx + layout.contentHeightPx + bottomSpacerPx - viewportHeightPx)
            .coerceAtLeast(0f)
        val backingGapPx = with(density) { resolvedStyle.backingGap.toPx() }

        val smoothPosition by rememberSmoothPosition(
            position = position,
            isPlaying = isPlaying,
            anchorKey = positionKey,
            active = activeProvider,
        )
        val activeRowIndex by remember(layout) {
            derivedStateOf { layout.rowAtTime(smoothPosition) }
        }

        val scroll = remember { Animatable(0f) }
        var autoFollow by remember { mutableStateOf(true) }
        var dragging by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        fun scrollForRow(row: LyricLayout.RowSpec): Float {
            val anchor = viewportHeightPx * resolvedStyle.alignFraction
            val desired = topSpacerPx + row.topPx + row.contentHeightPx / 2f - anchor
            return desired.coerceIn(0f, maxScrollPx)
        }

        fun scrollFor(rowIndex: Int): Float {
            val row = layout.rows.getOrNull(rowIndex) ?: return 0f
            // 间奏圆点插在当前句下方时不改变焦点：已唱句留在原位，由圆点将后续歌词向下推；
            // 前奏没有已唱句可留，仍让圆点停在焦点位置并让首行下移。
            if (row.isGap && row.gap?.isIntro == false) {
                val previous = layout.rows.getOrNull(rowIndex - 1)
                if (previous != null && !previous.isGap) return scrollForRow(previous)
            }
            return scrollForRow(row)
        }

        val rowContentTopsPx = remember(layout) { layout.rows.map { it.topPx } }
        val rowHeightsPx = remember(layout) { layout.rows.map { it.heightPx } }
        val rowScreenBases = remember(layout, topSpacerPx) {
            layout.rows.map { topSpacerPx + it.topPx }
        }
        // 每行是否曾经进入高亮：幕后预组合不会真正显示，第一次可见时按当时的播放位置重写。
        val everHighlighted = remember(layout) {
            List(layout.rows.size) { mutableStateOf(false) }
        }
        fun activeIntervalMsAt(rowIndex: Int): Long? {
            val row = layout.rows.getOrNull(rowIndex)
            if (row == null || row.isGap) return null
            var previous = rowIndex - 1
            while (previous >= 0 && layout.rows[previous].isGap) previous--
            val previousRow = layout.rows.getOrNull(previous) ?: return null
            return (row.startMs - previousRow.startMs).takeIf { it > 0L }
        }
        val latestAnchorCallback = rememberUpdatedState(onActiveAnchorChanged)
        LaunchedEffect(activeRowIndex, layout, viewportHeightPx, topSpacerPx, maxScrollPx) {
            val row = layout.rows.getOrNull(activeRowIndex) ?: return@LaunchedEffect
            val center = rowScreenBases[activeRowIndex] +
                row.contentHeightPx / 2f -
                scrollFor(activeRowIndex)
            latestAnchorCallback.value(center)
        }
        val activeIsGap = layout.rows.getOrNull(activeRowIndex)?.isGap == true
        val activeIntervalMs = remember(activeRowIndex, layout) {
            activeIntervalMsAt(activeRowIndex)
        }
        val scrollEase = remember { CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f) }
        val renderTopPx = -viewportHeightPx * LyricSpringRenderOverscanFraction
        val renderBottomPx = viewportHeightPx * (1f + LyricSpringRenderOverscanFraction)

        fun entryStartY(index: Int, activeRow: Int): Float {
            val targetScroll = scrollFor(activeRow)
            val initialY = viewportHeightPx * 2f
            val activeFinalY = rowScreenBases.getOrNull(activeRow)?.minus(targetScroll) ?: 0f
            val drop = initialY - activeFinalY
            val finalY = rowScreenBases[index] - targetScroll
            val spacedStart = finalY + drop
            // 已经在视口上方很远的行直接停在终点，避免滑入途中横穿视口。
            return if (spacedStart < 0f) finalY else spacedStart
        }

        // 每行独立持有屏幕纵坐标的弹簧：换行时按阶梯延迟更新目标并保留既有速度；
        // 切歌或首次出词时整列从视口下方滑入（保持行间距整体上移，不能全部堆在同一点）。
        val rowMotions = remember(layout, viewportHeightPx) {
            val spec = lyricScrollSpringSpec(isSeek = true, isInterlude = false, intervalMs = null)
            val targetScroll = scrollFor(activeRowIndex)
            if (instantEntry) {
                // 收起中途才进入组合时直接停在当前句，整列滑入会把无关歌词带进收起裁切带。
                List(layout.rows.size) { index ->
                    val y = rowScreenBases[index] - targetScroll
                    LyricRowMotion(y, spec, y in renderTopPx..renderBottomPx)
                }
            } else {
                List(layout.rows.size) { index ->
                    val y = entryStartY(index, activeRowIndex)
                    LyricRowMotion(y, spec, y in renderTopPx..renderBottomPx)
                }
            }
        }
        val wakeSprings = remember(layout, viewportHeightPx) { Channel<Unit>(Channel.CONFLATED) }
        val firstPass = remember(layout, viewportHeightPx) { booleanArrayOf(true) }

        fun snapRowsTo(scrollValue: Float) {
            for ((index, motion) in rowMotions.withIndex()) {
                val y = rowScreenBases[index] - scrollValue
                motion.spring.snapTo(y)
                motion.screenY.floatValue = y
                motion.visible.value = y >= renderTopPx && y <= renderBottomPx
            }
        }

        suspend fun seedEntry(rowIndex: Int) {
            val targetScroll = scrollFor(rowIndex)
            for ((index, motion) in rowMotions.withIndex()) {
                val y = if (instantEntry) {
                    rowScreenBases[index] - targetScroll
                } else {
                    entryStartY(index, rowIndex)
                }
                motion.spring.snapTo(y)
                motion.screenY.floatValue = y
                motion.visible.value = y >= renderTopPx && y <= renderBottomPx
            }
            scroll.snapTo(targetScroll)
        }

        suspend fun applyScrollTarget(rowIndex: Int, forceInitial: Boolean = false) {
            val target = scrollFor(rowIndex)
            val initialPass = forceInitial || firstPass[0]
            val jumpDistance = abs(target - scroll.value)
            val isSeek = initialPass || !isPlaying || jumpDistance > viewportHeightPx * 0.6f
            firstPass[0] = false
            // 极端跨度直接到位，避免速度限位后要滚十几秒；常规跳转仍走限速弹簧。
            if (!initialPass && jumpDistance > viewportHeightPx * LyricSnapJumpScreens) {
                scroll.snapTo(target)
                snapRowsTo(target)
                return
            }
            val spec = lyricScrollSpringSpec(
                isSeek = isSeek,
                isInterlude = layout.rows.getOrNull(rowIndex)?.isGap == true,
                intervalMs = activeIntervalMsAt(rowIndex),
            )
            val seekMaxVelocity = viewportHeightPx * LyricSeekMaxVelocityScreens
            val delays = if (isSeek) {
                null
            } else {
                staggerDelaysMs(
                    rowCount = rowMotions.size,
                    activeRowIndex = rowIndex,
                    rowTopsPx = rowContentTopsPx,
                    rowHeightsPx = rowHeightsPx,
                    scrollTargetPx = target,
                    topSpacerPx = topSpacerPx,
                )
            }
            for ((index, motion) in rowMotions.withIndex()) {
                motion.spring.updateParams(spec)
                // 暂停拖动或大跳转时所有行共用同一段慢弹簧、不逐行错峰，像整列一起滑过去；
                // 普通换行才按行错峰，焦点之后的待唱句因此会滞后再弹上来。
                val delay = delays?.get(index) ?: 0L
                motion.spring.setTargetPosition(
                    targetPosition = rowScreenBases[index] - target,
                    delayMs = delay,
                    // 大跳转时弹簧带着高速度，夹停目标并加最大速度限位，
                    // 长距离滚动先稳速后指数减速，不冲过头也不会快到看不清。
                    clampAtTarget = isSeek,
                    maxVelocity = if (isSeek) seekMaxVelocity else Float.POSITIVE_INFINITY,
                )
            }
            // 主滚动量只服务点击命中与跳转幅度判断，逐行位置由各自的弹簧推进。
            scroll.snapTo(target)
            wakeSprings.trySend(Unit)
        }

        val entryGuardRow = remember(layout, viewportHeightPx) { intArrayOf(-1) }
        LaunchedEffect(
            activeRowIndex,
            autoFollow,
            layout,
            viewportHeightPx,
            maxScrollPx,
            isPlaying,
            activeIsGap,
            activeIntervalMs,
            topSpacerPx,
            instantEntry,
        ) {
            if (!autoFollow) return@LaunchedEffect
            if (firstPass[0]) {
                // 幕后预组合时页面还不可见：等第一次可见再按当时的播放位置播种入场，
                // 否则整列滑入会在幕后提前播完，真正滑入时反而没有动效。
                awaitVisible(activeProvider)
                val pos = position()
                val rowIndex = layout.rowAtTime(pos)
                for (index in layout.rows.indices) {
                    val row = layout.rows[index]
                    val highlighted = !row.isGap &&
                        (index == rowIndex || (pos >= row.startMs && pos <= row.endMs))
                    everHighlighted[index].value = highlighted
                }
                seedEntry(rowIndex)
                applyScrollTarget(rowIndex, forceInitial = true)
                entryGuardRow[0] = rowIndex
                return@LaunchedEffect
            }
            if (activeRowIndex == entryGuardRow[0]) {
                // 首次播种后 activeRowIndex 追到同一行会再触发一次，跳过以免覆盖入场弹簧参数。
                entryGuardRow[0] = -1
                return@LaunchedEffect
            }
            entryGuardRow[0] = -1
            applyScrollTarget(activeRowIndex)
        }

        // 播放推进到新行或重新播放时交回自动跟随；暂停期间不主动把视口拉回焦点。
        LaunchedEffect(activeRowIndex, isPlaying) {
            if (!isPlaying || dragging) return@LaunchedEffect
            if (!autoFollow) autoFollow = true
        }

        // 帧循环只推进仍在运动的行；全部到位后挂起，等待下一次目标更新再唤醒。
        LyricSpringFrameLoop(
            activeProvider = activeProvider,
            layout = layout,
            viewportHeightPx = viewportHeightPx,
            rowMotions = rowMotions,
            wakeSprings = wakeSprings,
            renderTopPx = renderTopPx,
            renderBottomPx = renderBottomPx,
        )

        // 当前行加粗；折行数与基线不一致时退回基线字重，保证行高不跳动。
        val activeTextLayout = remember(activeRowIndex, layout) {
            layout.activeVariant(measurer, activeRowIndex, resolvedStyle)
        }

        // 圆点与和声副行平时都不占高度：成为当前行时展开，离开后再收起，
        // 歌词之间始终连贯，只有间奏或副行出现时才临时开辟空间。
        val rowExpand = remember(layout) { Animatable(0f) }
        var expandedRow by remember(layout) { mutableStateOf(-1) }
        // 直接切到下一个带副行的行时，旧副行转入独立收起动画再卸载，
        // 否则旧行随 expandedRow 切换直接消失，男声对唱句会凭空消失。
        val collapseExpand = remember(layout) { Animatable(0f) }
        var collapsingRow by remember(layout) { mutableStateOf(-1) }

        fun openHeightAt(rowIndex: Int): Float {
            val spec = layout.rows.getOrNull(rowIndex) ?: return 0f
            return if (spec.isGap) spec.openHeightPx else spec.backingOpenHeightPx
        }

        /** 某个行号上方已展开行占用的纵向位移；行偏移与副行绘制都要加上这份位移。 */
        fun expandedShiftBefore(rowIndex: Int): Float {
            var shift = 0f
            if (expandedRow >= 0 && rowIndex > expandedRow) {
                shift += rowExpand.value * openHeightAt(expandedRow)
            }
            if (collapsingRow >= 0 && rowIndex > collapsingRow) {
                shift += collapseExpand.value * openHeightAt(collapsingRow)
            }
            return shift
        }

        LaunchedEffect(activeRowIndex, layout) {
            // 预组合期间页面不可见，圆点与副行的展开动画要等第一次可见再开始。
            val awaiting = !activeProvider()
            if (awaiting) awaitVisible(activeProvider)
            val rowIndex = if (awaiting) layout.rowAtTime(position()) else activeRowIndex
            val row = layout.rows.getOrNull(rowIndex)
            val expands = row != null && (row.isGap || row.hasBacking)
            val previous = expandedRow
            if (expands) {
                if (previous != rowIndex) {
                    if (previous >= 0 && rowExpand.value > 0.005f) {
                        collapsingRow = previous
                        collapseExpand.snapTo(rowExpand.value)
                    }
                    expandedRow = rowIndex
                    rowExpand.snapTo(0f)
                }
                rowExpand.animateTo(targetValue = 1f, animationSpec = RowExpandSpring)
            } else if (previous >= 0) {
                rowExpand.animateTo(targetValue = 0f, animationSpec = RowExpandSpring)
            }
        }

        LaunchedEffect(collapsingRow, layout) {
            val outgoing = collapsingRow
            if (outgoing < 0) return@LaunchedEffect
            if (collapseExpand.value <= 0.001f) {
                collapsingRow = -1
                return@LaunchedEffect
            }
            collapseExpand.animateTo(targetValue = 0f, animationSpec = RowExpandSpring)
            if (collapsingRow == outgoing) collapsingRow = -1
        }

        val dragLongPressMs = LyricDragLongPressMs
        val latestIsPlaying = rememberUpdatedState(isPlaying)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(layout, maxScrollPx, topSpacerPx, viewportHeightPx) {
                    detectTapGestures { offset ->
                        val y = offset.y + scroll.value - topSpacerPx
                        layout.rowAtY(y)?.let { rowIndex ->
                            val row = layout.rows[rowIndex]
                            onSeek(row.gap?.endMs ?: lines[row.lineIndex].startMs)
                        }
                    }
                }
                .pointerInput(layout, maxScrollPx, topSpacerPx, viewportHeightPx) {
                    var velocityPxPerSec = 0f
                    var lastUptimeMs = 0L
                    var dragStartUptimeMs = 0L
                    var dragGeneration = 0
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragging = true
                            autoFollow = false
                            velocityPxPerSec = 0f
                            lastUptimeMs = 0L
                            dragStartUptimeMs = 0L
                            dragGeneration++
                        },
                        onDragEnd = {
                            dragging = false
                            val flingVelocity = velocityPxPerSec
                            val longDrag = dragStartUptimeMs > 0L && lastUptimeMs > 0L &&
                                lastUptimeMs - dragStartUptimeMs >= dragLongPressMs
                            val generation = dragGeneration
                            scope.launch {
                                if (abs(flingVelocity) > FlingMinVelocityPxPerSec) {
                                    flingScroll(scroll, flingVelocity, maxScrollPx) { value ->
                                        snapRowsTo(value)
                                    }
                                }
                                delay(resolvedStyle.resumeFollowDelayMs)
                                // 暂停时与长时间按住拖动后不把视口拉回焦点；
                                // 只有播放中的短暂滑动才恢复自动跟随。
                                if (!longDrag && latestIsPlaying.value && !dragging &&
                                    dragGeneration == generation
                                ) {
                                    autoFollow = true
                                }
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            val generation = dragGeneration
                            scope.launch {
                                delay(resolvedStyle.resumeFollowDelayMs)
                                if (latestIsPlaying.value && !dragging && dragGeneration == generation) {
                                    autoFollow = true
                                }
                            }
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        val uptimeMs = change.uptimeMillis
                        if (dragStartUptimeMs == 0L) dragStartUptimeMs = uptimeMs
                        if (lastUptimeMs > 0L) {
                            val dtMs = (uptimeMs - lastUptimeMs).coerceAtLeast(1L)
                            // 手指拖动方向与滚动量相反：手指下拖时内容跟着下移、滚动量变小。
                            val instant = -dragAmount * 1000f / dtMs
                            velocityPxPerSec = velocityPxPerSec * 0.6f + instant * 0.4f
                        }
                        lastUptimeMs = uptimeMs
                        scope.launch {
                            val next = (scroll.value - dragAmount).coerceIn(0f, maxScrollPx)
                            scroll.snapTo(next)
                            snapRowsTo(next)
                        }
                    }
                },
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                for (rowIndex in 0 until layout.rows.size) {
                    val row = layout.rows[rowIndex]
                    val isFocused = rowIndex == activeRowIndex
                    // 重叠行（对唱、叠句）仍在自己的时间区间内就继续高亮擦色。
                    val singing by remember(rowIndex, layout) {
                        derivedStateOf {
                            !row.isGap && smoothPosition >= row.startMs && smoothPosition <= row.endMs
                        }
                    }
                    val isHighlighted = isFocused || singing
                    val isPast = rowIndex < activeRowIndex && !isHighlighted
                    val rowDistance = abs(rowIndex - activeRowIndex)
                    val distance = if (isHighlighted) 0 else if (isPast) -1 else 1

                    val wasHighlighted = everHighlighted[rowIndex]
                    SideEffect {
                        if (isHighlighted && !wasHighlighted.value) wasHighlighted.value = true
                    }
                    // 离开高亮时冻结上浮进度，回落从画面上的当前位置开始，不再随播放时间继续升高。
                    var pastPositionMs by remember(rowIndex, layout) { mutableLongStateOf(row.endMs) }
                    LaunchedEffect(isPast) {
                        if (isPast) pastPositionMs = smoothPosition
                    }

                    val motion = rowMotions[rowIndex]
                    // 展开位移并入图层平移：与行位置同一套绘制阶段开销，不触发整列重排。
                    val rowScreenY: () -> Float = {
                        motion.screenY.floatValue + expandedShiftBefore(rowIndex)
                    }

                    val gap = row.gap
                    if (gap != null) {
                        // 圆点只在对应间隔内可见；展开高度由所在行的动画负责开辟。
                        val dotsAlpha = animateFloatAsState(
                            targetValue = if (isFocused) 1f else 0f,
                            animationSpec = tween(durationMillis = 400, easing = scrollEase),
                            label = "lyric-dots-alpha",
                        )
                        val dotsTime: () -> Long = remember(isFocused) {
                            if (isFocused) ({ smoothPosition }) else ({ 0L })
                        }
                        LyricDotsRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(with(density) { row.openHeightPx.toDp() }),
                            gap = gap,
                            active = isFocused,
                            alpha = { dotsAlpha.value },
                            contentHeightPx = row.contentHeightPx,
                            style = resolvedStyle,
                            color = litColor,
                            timeProvider = dotsTime,
                            screenY = rowScreenY,
                            visible = { motion.visible.value },
                        )
                        continue
                    }

                    val textLayout = row.layout ?: continue
                    val line = lines[row.lineIndex]

                    val alphaTarget = when {
                        dragging -> resolvedStyle.scrubbingAlpha
                        isFocused -> 1f
                        isHighlighted -> 0.85f
                        isPast -> resolvedStyle.pastAlpha
                        else -> resolvedStyle.futureAlpha
                    }
                    val scaleTarget = when {
                        isHighlighted -> 1f
                        paused -> resolvedStyle.pausedInactiveScale
                        else -> resolvedStyle.inactiveScale
                    }
                    // 按离当前行的距离分级模糊：相邻行更轻、越远越模糊。
                    val blurTarget = when {
                        dragging || isHighlighted -> 0f
                        else -> resolvedStyle.inactiveBlur.value * (rowDistance.coerceAtMost(3) / 3f)
                    }

                    // 进入高亮沿用 0.4s ease，离开高亮按 AMLL 的亮度层交叉淡出改为 0.45s ease-out。
                    val alphaSpec = if (isHighlighted || dragging) {
                        tween<Float>(durationMillis = 400, easing = scrollEase)
                    } else {
                        tween<Float>(durationMillis = LyricInactiveFadeMs, easing = LyricInactiveEase)
                    }
                    val alpha = animateFloatAsState(
                        targetValue = alphaTarget,
                        animationSpec = alphaSpec,
                        label = "lyric-alpha",
                    )
                    val blurRadius = animateFloatAsState(
                        targetValue = blurTarget,
                        animationSpec = tween(durationMillis = 400, easing = scrollEase),
                        label = "lyric-blur",
                    )
                    // 缩放与 AMLL 一致不叠加阶梯延迟：所有行同一帧启动，同一弹簧保留速度。
                    val scale = animateFloatAsState(
                        targetValue = scaleTarget,
                        animationSpec = spring(
                            dampingRatio = LyricScaleSpringSpec.dampingRatio,
                            stiffness = LyricScaleSpringSpec.stiffness,
                        ),
                        // 缩放值是 0~1 归一化后的，对应 AMLL 在 0~100 刻度上的 0.01 到位阈值；
                        // 传 0f 会让弹簧时长估算除零、动画直接丢失，传默认 0.01 又会消耗一半行程。
                        visibilityThreshold = LyricFloatVisibilityThreshold,
                        label = "lyric-scale",
                    )
                    // 翻译行随当前行联动淡入，延后一点起步避免早于主行出现。
                    val translationAlpha = animateFloatAsState(
                        targetValue = when {
                            dragging -> 0.5f
                            isFocused -> 0.86f
                            isHighlighted -> 0.72f
                            isPast -> 0.46f
                            else -> 0.32f
                        },
                        animationSpec = tween(
                            durationMillis = 240,
                            delayMillis = if (isHighlighted) 140 else 0,
                            easing = LinearOutSlowInEasing,
                        ),
                        label = "lyric-translation-alpha",
                    )

                    val charTimes = remember(line) { charProgressTimes(line) }

                    // 只有高亮行需要逐帧读位置，其余行给常量，避免整份歌词随进度重组。
                    val timeProvider: () -> Long = remember(isHighlighted) {
                        if (isHighlighted) ({ smoothPosition }) else ({ 0L })
                    }

                    // 句尾离开高亮后，唱到的词按同一进度平滑回落到原位，而不是整行瞬间抬高。
                    val floatSettle = animateFloatAsState(
                        targetValue = if (isPast) 0f else 1f,
                        animationSpec = tween(
                            durationMillis = LyricFloatSettleMs,
                            easing = FastOutSlowInEasing,
                        ),
                        visibilityThreshold = LyricFloatVisibilityThreshold,
                        label = "lyric-float-settle",
                    )

                    LyricLineRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(with(density) { row.heightPx.toDp() }),
                        screenY = rowScreenY,
                        line = line,
                        textLayout = if (isFocused) (activeTextLayout ?: textLayout) else textLayout,
                        translationLayout = row.translation,
                        speakerLayout = row.speakerLayout,
                        textTopPx = row.textTopPx,
                        alignRight = row.alignRight,
                        active = isHighlighted,
                        past = isPast,
                        distance = distance,
                        alpha = { alpha.value },
                        scale = { scale.value },
                        blurRadius = { blurRadius.value },
                        translationAlpha = { translationAlpha.value },
                        floatSettle = { if (wasHighlighted.value) floatSettle.value else 0f },
                        pastPositionMs = pastPositionMs,
                        style = resolvedStyle,
                        litColor = litColor,
                        baseColor = baseColor,
                        charTimes = charTimes,
                        timeProvider = timeProvider,
                        visible = { motion.visible.value },
                    )

                    // 和声/对唱副行：主行成为当前行时滑入展开，离开后收起淡出。
                    val backingLine = lines.getOrNull(row.backingLineIndex)
                    val backingLayout = row.backingLayout
                    val isExpandedBacking = rowIndex == expandedRow
                    val isCollapsingBacking = rowIndex == collapsingRow
                    if ((isExpandedBacking || isCollapsingBacking) &&
                        backingLine != null && backingLayout != null
                    ) {
                        val backingExpand: () -> Float = if (isExpandedBacking) {
                            { rowExpand.value }
                        } else {
                            { collapseExpand.value }
                        }
                        val backingTime: () -> Long = remember(isHighlighted) {
                            if (isHighlighted) ({ smoothPosition }) else ({ 0L })
                        }
                        LyricBackingRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val y = motion.screenY.floatValue +
                                        expandedShiftBefore(rowIndex) +
                                        row.contentHeightPx + backingGapPx
                                    translationY = y
                                    this.alpha = if (y >= renderTopPx && y <= renderBottomPx) 1f else 0f
                                }
                                .height(with(density) { backingLayout.size.height.toDp() }),
                            line = backingLine,
                            layout = backingLayout,
                            leftPx = row.backingLeftPx,
                            active = isHighlighted,
                            expand = backingExpand,
                            style = resolvedStyle,
                            litColor = litColor,
                            baseColor = baseColor,
                            timeProvider = backingTime,
                        )
                    }
                }
            }
        }
    }
}

/** 页面尚在幕后时挂起，直到第一次变为可见。 */
private suspend fun awaitVisible(activeProvider: () -> Boolean) {
    if (!activeProvider()) {
        snapshotFlow { activeProvider() }.first { it }
    }
}

/**
 * 歌词行弹簧的帧循环。
 *
 * 把可见性读在独立组合作用域：切到其他页时只停掉这一小层循环，
 * 不把整页歌词行重新组合一遍。
 */
@Composable
private fun LyricSpringFrameLoop(
    activeProvider: () -> Boolean,
    layout: LyricLayout,
    viewportHeightPx: Float,
    rowMotions: List<LyricRowMotion>,
    wakeSprings: Channel<Unit>,
    renderTopPx: Float,
    renderBottomPx: Float,
) {
    val latestActive = rememberUpdatedState(activeProvider)
    LaunchedEffect(layout, viewportHeightPx) {
        // 可见性按快照流监听，不在组合期读分页状态；切页只停帧循环，不重组歌词行。
        snapshotFlow { latestActive.value() }
            .distinctUntilChanged()
            .collectLatest { active ->
                if (!active) return@collectLatest
                var lastFrameNanos = 0L
                while (true) {
                    val anyMoving = rowMotions.any { !it.spring.arrived() }
                    if (!anyMoving) {
                        wakeSprings.tryReceive()
                        wakeSprings.receive()
                        lastFrameNanos = 0L
                        continue
                    }
                    var frameNanos = 0L
                    withFrameNanos { frameNanos = it }
                    if (lastFrameNanos == 0L) {
                        lastFrameNanos = frameNanos
                        continue
                    }
                    val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                        .coerceIn(0f, LyricSpringMaxFrameDeltaSec)
                    lastFrameNanos = frameNanos
                    for (motion in rowMotions) {
                        if (motion.spring.arrived()) continue
                        motion.spring.update(dtSec)
                        val screenY = motion.spring.position
                        // 视野外的行只推进弹簧不写图层状态，避免一百多行同时刷新 RenderNode；
                        // 到位时补写一次，保证重新滚入视野前状态就是终值。
                        // 已画在视野内的行却跳出去时也要补写新位置，
                        // 否则跳过写入会让该行停在旧屏幕位置，快速跳转时大量歌词叠在顶/底部。
                        val drawnY = motion.screenY.floatValue
                        val visibleNext = screenY >= renderTopPx && screenY <= renderBottomPx
                        val visibleDrawn = drawnY >= renderTopPx && drawnY <= renderBottomPx
                        if (visibleNext != motion.visible.value) {
                            motion.visible.value = visibleNext
                        }
                        if ((visibleNext || visibleDrawn || motion.spring.arrived()) &&
                            abs(drawnY - screenY) > 0.01f
                        ) {
                            motion.screenY.floatValue = screenY
                        }
                    }
                }
            }
    }
}

/**
 * 前奏与间奏的等待圆点：三颗圆点的视觉状态全部由间隔时间推出，每帧现算。
 *
 * 圆点行平时不占高度，所在行成为当前行时由外层动画开辟空间，下一句开始后再收起。
 */
@Composable
private fun LyricDotsRow(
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

        // 呼吸放大绕中心向两侧溢出，左侧先留出溢出量与一点余量，避免放大时撞到边缘被裁。
        val left = totalWidth * (INTERLUDE_DOTS_MAX_SCALE - 1f) / 2f +
            fontSizePx * INTERLUDE_DOTS_LEADING_EM

        // 呼吸与退场缩放都绕圆点块的中心，不绕行首，否则圆点会左右漂移。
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
 * 和声/对唱副行：小字号、右对齐，按自己的时间轴擦色，词级上浮幅度按 AMLL 翻倍。
 *
 * 展开进度同时驱动透明度与轻微上滑，空间由外层行偏移预留。
 */
@Composable
private fun LyricBackingRow(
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
                    // 没有词级时间时整行亮色不能瞬间盖上：按句首后的一小段缓入，
                    // 男声对唱句是从淡底滑入高亮，而不是突然出现。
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
 * 单行歌词的绘制：先铺未唱的底色，再按演唱进度叠一层亮色。
 *
 * 亮色的范围来自 [CharSweep]；没有可用的字符时间表时整行点亮。
 * 当前行唱到的词按 AMLL 的 float 曲线轻微上浮；
 * 抬起或变形的部分都要先把原位置遮掉，否则会留下重影。
 */
@Composable
private fun LyricLineRow(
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
    /** 句尾离开高亮后词级上浮的回落进度：1 为仍在高处，0 为已回到原位。 */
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
    // 已唱行与高亮行共用同一个底字亮度：底字先按 0.4 画上去，再叠不透明的亮色。
    // 已唱行不能把底字提到 1.0，否则底字与亮色各画一遍，抗锯齿边缘叠加会发白变粗，
    // 切行瞬间整行会闪一下亮白。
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

    // 整行的 2dp 微抬也走弹簧：直接跳过去看不出移动，只像行距错了一下。
    val rowLift = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(
            dampingRatio = FollowLyricSpring.dampingRatio,
            stiffness = FollowLyricSpring.stiffness,
        ),
        label = "lyric-row-lift",
    )

    val rowModifier = modifier.graphicsLayer {
        // 动画值都在图层块里读：弹簧每帧只更新图层属性，不会重组整窗歌词。
        // 行位置、展开位移与视野外剔除并入同一层，避免每行挂两层 RenderNode。
        translationY = screenY() - rowLift.value * 2.dp.toPx()
        this.alpha = if (visible()) alpha() else 0f
        scaleX = scale()
        scaleY = scale()
        // 右对齐行的当前行放大以右边缘为锚点向左扩展，不能从左边框向右超出。
        transformOrigin = TransformOrigin(if (alignRight) 1f else 0f, 0.35f)

        // 模糊也写进同一图层，半径变化只换 RenderEffect；低版本系统会自动忽略。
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
            // 渲染带外的行整层透明，直接跳过文字记录；进入视野再按需生成显示列表。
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
                    // 已唱过的行整行点亮；与演出行末帧走同一条擦色绘制路径，
                    // 避免实心直写与渐变刷子的栅格差异在切换瞬间闪一下。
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
                        // 这里不读 timeProvider，避免时间每帧推进都让这一行失效重画。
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

/** 当前行点亮层：底字、逐字擦色与词级上浮都在这里合并绘制。 */
private fun DrawScope.drawActiveLineLayer(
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

    // 擦色范围与分带每帧只算一次：上浮遮罩会把这段内容重画多遍。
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
private class LyricDrawScratch {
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
private class WordLiftRect(
    var rect: Rect,
    var dyPx: Float,
    var settled: Boolean,
)

/** 一个词按视觉行拆开的字形矩形；上浮只改高度，矩形本身在排版固定后不变。 */
private class WordLiftGeometry(
    val startMs: Long,
    val endMs: Long,
    val rects: List<Rect>,
)

/**
 * 量出当前行每个词的字形矩形。
 *
 * 一个词折到两个视觉行上时按视觉行拆开，各自平移，才不会把整块矩形一起扯上去。
 * 只有排版与歌词变化时才重算，逐帧上浮只按矩形高度平移。
 */
private fun wordLiftGeometry(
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
 * 当前时刻该抬起的词。
 *
 * 上浮高度按 AMLL 的 word float 曲线：整词时长内 ease-out 升到 0.05em 后停在高处，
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
 * 把抬起的词从原位置裁掉，再在抬起的位置重画一遍。
 *
 * 不先遮住原位置的话，原地会留一份没抬起的字，看起来像重影。
 * 已到位的词位移相同，并成一次裁剪与一次重画。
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
 * 按视觉行分带绘制已唱部分。
 *
 * 已唱完的视觉行整行填色；正在唱的视觉行再加一道右边界裁剪，
 * 边界处用横向渐变羽化，避免出现硬边。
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
    // 边界之后向前羽化：擦过的部分保持全亮，前方渐隐，句尾边界越过最后一个字时整行自然亮满。
    val featherRight = (right + featherPx).coerceAtMost(width)
    val brush = sweepBrush(edgePx = right, color = color, featherPx = featherPx, widthPx = width)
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

/** 擦色渐变：边界之前为纯色，边界之后羽化到透明；羽化蒙版铺在边界前方。 */
private fun sweepBrush(
    edgePx: Float,
    color: Color,
    featherPx: Float,
    widthPx: Float,
): Brush {
    val width = widthPx.coerceAtLeast(1f)
    val edgeStop = (edgePx / width).coerceIn(0f, 1f)
    val rightStop = ((edgePx + featherPx) / width).coerceIn(0f, 1f)

    return if (rightStop <= edgeStop + 1e-4f) {
        Brush.horizontalGradient(
            0f to color,
            1f to color,
            startX = 0f,
            endX = width,
        )
    } else {
        Brush.horizontalGradient(
            0f to color,
            edgeStop to color,
            // 透明端沿用同色相，避免插值时朝透明黑偏色造成擦色比整行高亮发灰。
            rightStop to color.copy(alpha = 0f),
            startX = 0f,
            endX = width,
        )
    }
}

/** 拖动松手后的惯性滚动：按帧衰减速度，越界即停。 */
private suspend fun flingScroll(
    scroll: Animatable<Float, AnimationVector1D>,
    initialVelocityPxPerSec: Float,
    maxScrollPx: Float,
    onStep: suspend (Float) -> Unit,
) {
    var velocity = initialVelocityPxPerSec
    var lastNanos = -1L
    withFrameNanos { lastNanos = it }

    while (abs(velocity) > FlingStopVelocityPxPerSec) {
        var frameNanos = 0L
        withFrameNanos { frameNanos = it }
        val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastNanos = frameNanos
        if (dtSec <= 0f) continue

        val raw = scroll.value + velocity * dtSec
        val clamped = raw.coerceIn(0f, maxScrollPx)
        scroll.snapTo(clamped)
        onStep(clamped)
        if (clamped != raw) break
        velocity *= FlingDecayPerFrame.pow(dtSec * 60f)
    }
}

private object FollowLyricSpring {
    const val dampingRatio = 0.86f
    const val stiffness = 220f
}

/** 间隔/副行展开与收起的弹簧：临界阻尼，不弹，免得歌词行跟着颤一下。 */
private val RowExpandSpring = spring<Float>(dampingRatio = 1f, stiffness = 240f)

/** 副行滑入滑出的位移。 */
private val BackingSlideDp = 10.dp

/** 副行整行高亮从时间到时缓入的时长。 */
private const val BackingLitFadeMs = 260

/** 大跳转滚动时的最大速度：每秒钟最多滚动多少个视口高度。 */
private const val LyricSeekMaxVelocityScreens = 5f

/** 超过这个屏数的跳转直接到位，避免速度限位后滚动过久。 */
private const val LyricSnapJumpScreens = 9f

/**
 * 归一化到 0~1 的浮点弹簧到位阈值。
 *
 * 对应 AMLL 在 0~100 刻度上的 0.01；必须大于 0，Compose 弹簧用它做归一化除数。
 */
private const val LyricFloatVisibilityThreshold = 0.0001f

/** 手动按住拖动超过这个时长就视为浏览而非短暂滑动，松手后不自动拉回焦点。 */
private const val LyricDragLongPressMs = 450L

/** 句尾离开高亮时的亮度淡出时长，对齐 AMLL 亮度层的 0.45s 交叉淡出。 */
private const val LyricInactiveFadeMs = 450

/** 句尾词级上浮回落的时长。 */
private const val LyricFloatSettleMs = 450

/** CSS ease-out：离开高亮时亮度先快后慢地落下去。 */
private val LyricInactiveEase = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/** 单帧最大步长，页面挂起后恢复时不把弹簧步长一次性算成数秒。 */
private const val LyricSpringMaxFrameDeltaSec = 0.1f

/** 视口上下各多远的行仍需刷新图层状态：留半屏缓冲，避免行刚进视野就出现旧位置。 */
private const val LyricSpringRenderOverscanFraction = 0.5f

/** 每行独立的屏幕纵坐标弹簧与对应的图层状态。 */
private class LyricRowMotion(
    initialScreenY: Float,
    spec: LyricSpringSpec,
    initialVisible: Boolean,
) {
    val spring = LyricSpring(initialScreenY, spec)
    val screenY = mutableFloatStateOf(initialScreenY)
    /** 行是否落在渲染带内；只在跨越边界时改写，供绘制层跳过带外行的文字记录。 */
    val visible = mutableStateOf(initialVisible)
}

private const val FlingMinVelocityPxPerSec = 250f
private const val FlingStopVelocityPxPerSec = 60f
private const val FlingDecayPerFrame = 0.95f

