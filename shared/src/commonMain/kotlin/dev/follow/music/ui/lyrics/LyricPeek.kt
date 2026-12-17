package dev.follow.music.ui.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.follow.music.core.LyricLine
import dev.follow.music.player.Playback
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.LocalWindowSize
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 歌词页退出时等比缩小的下限，胶囊预览也以这一比例与视口交接。 */
internal const val LyricsMinScale = 0.55f

/** 对唱歌手小标签左右留白。 */
internal val LyricSpeakerChipPadding = 8.dp

/** 当前行超出胶囊高度时的适配收缩时长；起点与视口 0.55 倍对齐。 */
private const val PeekFitScaleMs = 220

/** 胶囊预览当前行完整内容：与视口共用排版口径。 */
internal class LyricPeekRowContent(
    val mainIndex: Int,
    val startMs: Long,
    /** 基线字重布局，用于确认加粗不会改变折行数。 */
    val layout: TextLayoutResult,
    /** 当前句点亮布局：加粗后折行数不变时用加粗，否则回退基线。 */
    val displayLayout: TextLayoutResult,
    val translation: TextLayoutResult?,
    val speakerLayout: TextLayoutResult?,
    val backingLayout: TextLayoutResult?,
    val alignRight: Boolean,
    val textTopPx: Float,
    val translationGapPx: Float,
    val backingGapPx: Float,
    val backingLeftPx: Float,
    /** 主句（含标签与译文）高度，不含副行。 */
    val contentHeightPx: Float,
    /** 当前行完整块高度，含翻译/副行展开后的空间；不含行后间距。 */
    val blockHeightPx: Float,
    val lineGapPx: Float,
    val widthPx: Int,
)

/**
 * 测量当前行完整内容。
 *
 * 宽度与样式必须保持视口原始口径，不能再以缩放后的字号重排：
 * 折行位置、像素取整与字体度量任何一项不同都会在连续动画中露出跳变。
 */
internal fun measureLyricPeekRow(
    measurer: TextMeasurer,
    lines: List<LyricLine>,
    mainIndex: Int,
    backingIndex: Int,
    rightAlignedSpeakers: Set<String>,
    widthPx: Int,
    density: Density,
    style: LyricStyle,
): LyricPeekRowContent? {
    val line = lines.getOrNull(mainIndex) ?: return null
    val backingLine = lines.getOrNull(backingIndex)
    val alignRight = rightAlignedSpeakers.contains(line.speaker)
    val kit = LyricRowMeasurer(measurer, style, widthPx, density)
    val parts = kit.measureRow(line, backingLine, alignRight)
    val displayLayout = kit.measureActiveVariant(line, parts.layout, alignRight) ?: parts.layout
    val startMs = if (backingLine == null) {
        line.startMs
    } else {
        minOf(line.startMs, backingLine.startMs)
    }
    return LyricPeekRowContent(
        mainIndex = mainIndex,
        startMs = startMs,
        layout = parts.layout,
        displayLayout = displayLayout,
        translation = parts.translation,
        speakerLayout = parts.speakerLayout,
        backingLayout = parts.backingLayout,
        alignRight = alignRight,
        textTopPx = parts.textTopPx,
        translationGapPx = kit.translationGapPx,
        backingGapPx = kit.backingGapPx,
        backingLeftPx = parts.backingLeftPx,
        contentHeightPx = parts.contentHeightPx,
        blockHeightPx = parts.contentHeightPx + parts.backingOpenHeightPx,
        lineGapPx = kit.gapPx,
        widthPx = widthPx,
    )
}

/** 胶囊单行换句的纵向行程：既要拉开相邻行，也要让旧行完全越过裁剪上沿。 */
internal fun lyricPeekSwitchDistance(
    availableHeightPx: Float,
    oldHeightPx: Float,
    newHeightPx: Float,
    gapPx: Float,
): Float {
    val lineSpacing = oldHeightPx / 2f + gapPx + newHeightPx / 2f
    val exitSpacing = availableHeightPx / 2f + maxOf(oldHeightPx, newHeightPx) / 2f + gapPx
    return maxOf(lineSpacing, exitSpacing).coerceAtLeast(0f)
}

/** 先按视口排版，再等比缩到胶囊可用区域内；横向与高度同时约束。 */
internal fun lyricPeekFitScale(
    availableWidthPx: Float,
    availableHeightPx: Float,
    contentWidthPx: Float,
    contentHeightPx: Float,
): Float {
    var scale = LyricsMinScale
    if (contentWidthPx > 0f && availableWidthPx > 0f) {
        scale = minOf(scale, availableWidthPx / contentWidthPx)
    }
    if (contentHeightPx > 0f && availableHeightPx > 0f) {
        scale = minOf(scale, availableHeightPx / contentHeightPx)
    }
    return scale.coerceAtLeast(0f)
}

private class PeekEntry(
    val id: Long,
    val content: LyricPeekRowContent,
    val fitScale: Float,
    val baseCenterY: Float,
    initialScreenY: Float,
    initialSpec: LyricSpringSpec,
    initialScale: Float,
) {
    val spring = LyricSpring(initialScreenY, initialSpec)
    val screenY = mutableFloatStateOf(initialScreenY)
    val scale = Animatable(initialScale)
}

/**
 * 胶囊预览的纵向轨道。
 *
 * 每行保留自己的绝对轨道位置与弹簧；换句只改目标，保留旧行当前速度，
 * 与歌词页逐行位置弹簧的口径一致。弹簧到位后只留下当前行，避免静止时露出相邻句。
 */
private class PeekTrack {
    val entries = mutableStateListOf<PeekEntry>()
    var active: PeekEntry? = null
    private var nextId = 0L

    fun installInitial(
        content: LyricPeekRowContent,
        fitScale: Float,
        landed: Boolean,
    ): PeekEntry {
        val entry = PeekEntry(
            id = nextId++,
            content = content,
            fitScale = fitScale,
            baseCenterY = 0f,
            initialScreenY = 0f,
            initialSpec = lyricScrollSpringSpec(isSeek = false, isInterlude = false, intervalMs = null),
            initialScale = if (landed) fitScale else LyricsMinScale,
        )
        entry.spring.snapTo(0f)
        entries += entry
        active = entry
        return entry
    }

    fun switchTo(
        content: LyricPeekRowContent,
        fitScale: Float,
        availableHeightPx: Float,
        spec: LyricSpringSpec,
        isSeek: Boolean,
        maxVelocity: Float,
    ): PeekEntry? {
        val old = active ?: return null
        if (old.content.mainIndex == content.mainIndex) return old
        val forward = content.mainIndex > old.content.mainIndex
        val direction = if (forward) 1f else -1f
        // 落地收缩仍在进行时旧行仍按当前较大的缩放绘制，行程要按它计算才能退干净。
        val oldScale = maxOf(old.fitScale, old.scale.value)
        val oldHeightScaled = old.content.blockHeightPx * oldScale
        val newHeightScaled = content.blockHeightPx * fitScale
        val gapScaled = old.content.lineGapPx * ((oldScale + fitScale) / 2f)
        // 胶囊同时只显示当前行：旧行必须完全越过裁剪上/下沿，不能只按视口相邻行中心距移动，
        // 否则旧句会停在胶囊上沿仍露出一截，等弹簧到位被裁掉时显得突然消失。
        val spacing = lyricPeekSwitchDistance(
            availableHeightPx = availableHeightPx,
            oldHeightPx = oldHeightScaled,
            newHeightPx = newHeightScaled,
            gapPx = gapScaled,
        )
        val newBase = old.baseCenterY + direction * spacing
        // 连续快速换句后，若目标行在此前轨道里还留着旧副本，先移除避免同一句出现两次。
        entries.removeAll { it !== old && it.content.mainIndex == content.mainIndex }
        val newEntry = PeekEntry(
            id = nextId++,
            content = content,
            fitScale = fitScale,
            baseCenterY = newBase,
            initialScreenY = newBase - old.baseCenterY,
            initialSpec = spec,
            initialScale = fitScale,
        )
        entries += newEntry
        active = newEntry
        val targetBase = newBase
        for (entry in entries.toList()) {
            entry.spring.updateParams(spec)
            val target = entry.baseCenterY - targetBase
            entry.spring.setTargetPosition(
                targetPosition = target,
                clampAtTarget = isSeek,
                maxVelocity = maxVelocity,
            )
        }
        // 早期换句遗留在裁剪范围之外的旧行不必继续参与弹簧推进。
        entries.removeAll { entry ->
            if (entry === old || entry === newEntry) {
                false
            } else {
                val height = entry.content.blockHeightPx * entry.fitScale
                val gap = entry.content.lineGapPx * entry.fitScale
                abs(entry.baseCenterY - targetBase) > availableHeightPx / 2f + height / 2f + gap
            }
        }
        return newEntry
    }

    fun pruneSettled() {
        val current = active ?: return
        if (entries.size <= 1) return
        entries.removeAll { it !== current && it.spring.arrived() }
    }
}

internal fun DrawScope.drawLyricPeekRow(
    content: LyricPeekRowContent,
    litColor: Color,
    baseColor: Color,
    speakerChipPaddingPx: Float,
) {
    val mainTop = content.textTopPx
    content.speakerLayout?.let { speaker ->
        val chipHeight = speaker.size.height.toFloat()
        val chipWidth = speaker.size.width + speakerChipPaddingPx * 2f
        val chipLeft = if (content.alignRight) {
            (content.widthPx - chipWidth).coerceAtLeast(0f)
        } else {
            0f
        }
        drawRoundRect(
            color = litColor.copy(alpha = 0.12f),
            topLeft = Offset(chipLeft, 0f),
            size = Size(chipWidth, chipHeight),
            cornerRadius = CornerRadius(chipHeight / 2f, chipHeight / 2f),
        )
        drawText(
            textLayoutResult = speaker,
            color = litColor.copy(alpha = 0.78f),
            topLeft = Offset(chipLeft + speakerChipPaddingPx, 0f),
        )
    }

    val textTop = mainTop
    drawText(
        textLayoutResult = content.displayLayout,
        color = baseColor.copy(alpha = 0.4f),
        topLeft = Offset(0f, textTop),
    )
    drawText(
        textLayoutResult = content.displayLayout,
        color = litColor,
        topLeft = Offset(0f, textTop),
    )

    content.translation?.let { translationLayout ->
        drawText(
            textLayoutResult = translationLayout,
            color = baseColor.copy(alpha = 0.86f),
            topLeft = Offset(
                x = 0f,
                y = textTop + content.layout.size.height.toFloat() + content.translationGapPx,
            ),
        )
    }

    content.backingLayout?.let { backing ->
        val backingTop = content.contentHeightPx + content.backingGapPx
        drawText(
            textLayoutResult = backing,
            color = baseColor.copy(alpha = 0.42f),
            topLeft = Offset(content.backingLeftPx, backingTop),
        )
        drawText(
            textLayoutResult = backing,
            color = litColor.copy(alpha = 0.76f),
            topLeft = Offset(content.backingLeftPx, backingTop),
        )
    }
}

// 胶囊歌词预览复用视口排版与滚动弹簧，不启用视口蒙版
// agents see: .agents/memories/codes/ui-PlayerScreen.md#胶囊上的歌词预览
/**
 * 收起后直接叠在现有胶囊上的歌词展示：隐藏正常控件与元素，展示当前行完整内容，
 * 1 秒后随正常胶囊元素交叉淡入淡出。触摸由这层接管，点按或上滑立刻重开播放页。
 *
 * 当前行先在视口原始宽度与字号下完成折行、对齐、加粗回退和标签/译文/副行排版，
 * 再整体等比缩放居中；横向始终以视口内容框为坐标，右对齐行不会被按文字宽度重新居中。
 * 换句不用整块滑入滑出，而在裁剪区域内用视口同款纵向位置弹簧滚动；
 * 换句目标中途更新时保留当前位置与速度，弹簧到位后只留下当前行。
 */
@Composable
internal fun CapsuleLyricPeek(
    state: FollowAppState,
    peekLanded: () -> Boolean,
    amount: () -> Float,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback by state.playback.collectAsState()
    val fontFamily = rememberLyricFontFamily()
    val style = remember(fontFamily) { LyricStyle.Default.copy(fontFamily = fontFamily) }
    val latestOnOpen = rememberUpdatedState(onOpen)
    val window = LocalWindowSize.current
    val density = LocalDensity.current
    val lyricViewportWidthPx = remember(window, density) {
        val contentWidth = minOf(
            (window.width - 48.dp).coerceAtLeast(0.dp),
            window.playerMaxWidth,
        )
        with(density) { contentWidth.roundToPx() }.coerceAtLeast(1)
    }
    val trackInfo = state.displayedTrack(playback)
    val offsetMs = trackInfo?.lyricOffsetMs ?: 0L
    val lines = state.lyrics?.lines
        ?.takeIf { state.lyricsTrackId == trackInfo?.id }
        .orEmpty()
    val rightAlignedSpeakers = remember(lines) { duetRightAlignedSpeakers(lines) }
    val groupedEntries = remember(lines) { groupLyricEntries(lines) }
    val smoothPosition = rememberSmoothPosition(
        position = { Playback.controller.progress.value.positionMs - offsetMs },
        isPlaying = playback.isPlaying,
        anchorKey = trackInfo?.id to offsetMs,
    )
    val selectedIndex by remember(lines) {
        derivedStateOf {
            val index = currentLyricMainLineIndex(lines, smoothPosition.value)
            var display = index
            while (display > 0 && lines.getOrNull(display)?.text.isNullOrBlank()) display--
            display
        }
    }
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val rowContent = remember(
        selectedIndex,
        lines,
        rightAlignedSpeakers,
        groupedEntries,
        lyricViewportWidthPx,
        density,
        style,
    ) {
        if (selectedIndex !in lines.indices) {
            null
        } else {
            val backingIndex = groupedEntries.firstOrNull { it.first == selectedIndex }?.second ?: -1
            measureLyricPeekRow(
                measurer = measurer,
                lines = lines,
                mainIndex = selectedIndex,
                backingIndex = backingIndex,
                rightAlignedSpeakers = rightAlignedSpeakers,
                widthPx = lyricViewportWidthPx,
                density = density,
                style = style,
            )
        }
    }
    val litColor = MaterialTheme.colorScheme.onSurface
    val baseColor = MaterialTheme.colorScheme.onSurface
    val speakerChipPaddingPx = remember(density) { with(density) { LyricSpeakerChipPadding.toPx() } }
    val peakTrack = remember { PeekTrack() }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    val scaleScope = rememberCoroutineScope()
    val landedNow = peekLanded()
    var landed by remember { mutableStateOf(landedNow) }
    val latestLanded = rememberUpdatedState(landed)
    val latestPlaying = rememberUpdatedState(playback.isPlaying)

    LaunchedEffect(landedNow) {
        if (!landedNow) return@LaunchedEffect
        landed = true
        for (entry in peakTrack.entries) {
            val target = entry.fitScale
            if (abs(entry.scale.value - target) > 0.001f) {
                scaleScope.launch {
                    entry.scale.animateTo(
                        targetValue = target,
                        animationSpec = tween(
                            durationMillis = PeekFitScaleMs,
                            easing = EmphasizedEasing,
                        ),
                    )
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var opened = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) {
                            if (!opened) latestOnOpen.value()
                            break
                        }
                        val travel = change.position - down.position
                        if (!opened && travel.y < 0f && abs(travel.y) > abs(travel.x) &&
                            travel.getDistance() > viewConfiguration.touchSlop
                        ) {
                            opened = true
                            latestOnOpen.value()
                        }
                    }
                }
            }
            .graphicsLayer { alpha = amount().coerceIn(0f, 1f) },
        contentAlignment = Alignment.Center,
    ) {
        val availableWidthPx = constraints.maxWidth.toFloat()
        val availableHeightPx = constraints.maxHeight.toFloat()

        LaunchedEffect(
            rowContent,
            availableWidthPx,
            availableHeightPx,
            lyricViewportWidthPx,
            density,
        ) {
            val row = rowContent ?: return@LaunchedEffect
            val fitScale = lyricPeekFitScale(
                availableWidthPx = availableWidthPx,
                availableHeightPx = availableHeightPx,
                contentWidthPx = row.widthPx.toFloat(),
                contentHeightPx = row.blockHeightPx,
            )
            val old = peakTrack.active
            if (old == null) {
                peakTrack.installInitial(row, fitScale, latestLanded.value)
            } else if (old.content.mainIndex != row.mainIndex) {
                val forward = row.mainIndex > old.content.mainIndex
                val jump = row.mainIndex - old.content.mainIndex
                val skipsNonBlank = jump > 1 &&
                    (old.content.mainIndex + 1 until row.mainIndex).any { index ->
                        val skipped = lines.getOrNull(index)
                        skipped != null && !skipped.isBacking && !skipped.text.isNullOrBlank()
                    }
                val isSeek = !forward || skipsNonBlank || !latestPlaying.value
                val intervalMs = (row.startMs - old.content.startMs).takeIf { forward && it > 0L }
                val spec = lyricScrollSpringSpec(
                    isSeek = isSeek,
                    isInterlude = false,
                    intervalMs = intervalMs,
                )
                val maxVelocity = if (isSeek) availableHeightPx * 5f else Float.POSITIVE_INFINITY
                peakTrack.switchTo(
                    content = row,
                    fitScale = fitScale,
                    availableHeightPx = availableHeightPx,
                    spec = spec,
                    isSeek = isSeek,
                    maxVelocity = maxVelocity,
                )
            }
            wake.trySend(Unit)
        }

        LaunchedEffect(peakTrack) {
            var lastFrameNanos = 0L
            while (true) {
                val moving = peakTrack.entries.any { !it.spring.arrived() }
                if (!moving) {
                    peakTrack.pruneSettled()
                    wake.receive()
                    lastFrameNanos = 0L
                    continue
                }
                var frameNanos = 0L
                withFrameNanos { frameNanos = it }
                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                    continue
                }
                val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                lastFrameNanos = frameNanos
                for (entry in peakTrack.entries) {
                    if (entry.spring.arrived()) continue
                    entry.spring.update(dtSec)
                    entry.screenY.floatValue = entry.spring.position
                }
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                for (entry in peakTrack.entries) {
                    val scaleValue = entry.scale.value
                    if (scaleValue <= 0.001f) continue
                    val content = entry.content
                    val scaledWidth = content.widthPx * scaleValue
                    val scaledHeight = content.blockHeightPx * scaleValue
                    val left = (size.width - scaledWidth) / 2f
                    val top = size.height / 2f + entry.screenY.floatValue - scaledHeight / 2f
                    translate(left = left, top = top) {
                        scale(scaleX = scaleValue, scaleY = scaleValue, pivot = Offset.Zero) {
                            drawLyricPeekRow(
                                content = content,
                                litColor = litColor,
                                baseColor = baseColor,
                                speakerChipPaddingPx = speakerChipPaddingPx,
                            )
                        }
                    }
                }
            }
        }
    }
}
