package dev.follow.music
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.core.currentLineIndex
import dev.follow.music.player.Playback
import dev.follow.music.ui.components.CapsuleProgressBackground
import dev.follow.music.ui.components.CapsuleProgressFillAlpha
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.trackCoverTransition
import dev.follow.music.ui.components.trackTextTransition
import dev.follow.music.ui.lyrics.CapsuleLyricPeek
import dev.follow.music.ui.player.CapsuleBezelAlpha
import dev.follow.music.ui.player.CapsuleBorderAlpha
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.LocalWindowSize
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Immutable

/** 胶囊切歌过渡的展示快照：只随展示字段变化，保存统计数据时不触发更新。 */
@Immutable
private data class MiniTrackInfo(
    val id: String?,
    val title: String,
    val artist: String,
)

@Immutable
private data class MiniCoverKey(
    val id: String?,
    val coverUrl: String?,
)

@Composable
private fun selectMiniPlaying(state: FollowAppState): Boolean {
    val flow = remember(state) { state.playback.map { it.isPlaying }.distinctUntilChanged() }
    val isPlaying by flow.collectAsState(state.playback.value.isPlaying)
    return isPlaying
}

/** 把渐显总进度映射到指定子阶段，区间外取 0 或 1。 */
private fun revealPhase(reveal: Float, start: Float, end: Float): Float =
    ((reveal.coerceIn(0f, 1f) - start) / (end - start)).coerceIn(0f, 1f)

// 迷你播放条只显示当前曲目与播放键
// agents see: .agents/memories/codes/ui-App.md#迷你播放条的信息来源
/**
 * 迷你播放条。
 *
 * 与导航栏同宽的悬浮胶囊，自身不铺底色，只描一圈淡色边框。
 * 已播放部分用低透明度的填充，未播放部分透出下方的列表，
 * 因此它叠在内容之上，不使用整行填色的背景。
 */
@Composable
internal fun MiniPlayer(
    state: FollowAppState,
    trackId: String?,
    title: String,
    artist: String,
    coverUrl: String?,
    queueOpen: Boolean,
    hideCapsule: () -> Boolean,
    capsuleProgressPaint: () -> Boolean,
    lyricPeekActive: Boolean,
    lyricPeekAmount: () -> Float,
    lyricPeekLanded: () -> Boolean,
    capsuleElementReveal: () -> Float,
    capsuleProgressReveal: () -> Float,
    onCapsuleBoundsChanged: (Rect) -> Unit,
    onCapsuleCoverBoundsChanged: (Rect) -> Unit,
    onOpenDragStart: () -> Unit,
    onOpenDragChange: (Float) -> Unit,
    onOpenDragEnd: (Float) -> Unit,
    onOpenDragCancel: () -> Unit,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenFullQueue: () -> Unit,
    queueContent: @Composable () -> Unit,
) {
    val window = LocalWindowSize.current
    // 胶囊只订阅播放与暂停状态；缓冲、时长与切歌回调在手势和进度绘制中实时读取，
    // 否则冷启动播放时的几次快照变化会在入场途中触发重组与语义检查。
    val isPlaying = selectMiniPlaying(state)

    // 折叠时为胶囊形状，展开时同一块矩形增高，圆角保持不变，从胶囊变为圆角面板。
    val height by animateDpAsState(
        targetValue = if (queueOpen) MiniPlayerExpandedHeight else MiniPlayerCollapsedHeight,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "mini-height",
    )
    val shape = RoundedCornerShape(MiniPlayerCorner)
    val innerShape = RoundedCornerShape(MiniPlayerCorner - MiniPlayerBezel)

    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var scrubCanceled by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val bubbleGapPx = remember(density) { with(density) { ScrubBubbleGap.roundToPx() } }
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val latestOnOpen = rememberUpdatedState(onOpen)
    val latestHideCapsule = rememberUpdatedState(hideCapsule)
    val latestOpenDragStart = rememberUpdatedState(onOpenDragStart)
    val latestOpenDragChange = rememberUpdatedState(onOpenDragChange)
    val latestOpenDragEnd = rememberUpdatedState(onOpenDragEnd)
    val latestOpenDragCancel = rememberUpdatedState(onOpenDragCancel)
    val cancelThresholdPx = with(density) { ScrubCancelThreshold.toPx() }
    val bezelPx = with(density) { MiniPlayerBezel.toPx() }
    val scrubEnabled = !queueOpen && title.isNotBlank()
    val miniInfo = remember(trackId, title, artist) { MiniTrackInfo(trackId, title, artist) }
    val miniCover = remember(trackId, coverUrl) { MiniCoverKey(trackId, coverUrl) }

    Box(
        modifier = Modifier
            .widthIn(max = window.barsMaxWidth)
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)
            // 过渡动画在覆盖层中绘制同一个胶囊，真实胶囊先隐藏以避免重影。
            .graphicsLayer { alpha = if (hideCapsule()) 0f else 1f },
    ) {
        // 长按拖动调整进度，松手提交，不暂停播放
        // agents see: .agents/memories/codes/ui-App.md#长按胶囊调整播放进度
        // 双层胶囊：外壳使用半透明亮色包边，内层铺底色，中间留出可见的边框宽度。
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = CapsuleBezelAlpha),
            shape = shape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = CapsuleBorderAlpha)),
            shadowElevation = if (queueOpen) 8.dp else 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .onGloballyPositioned { coordinates ->
                    onCapsuleBoundsChanged(coordinates.boundsInRoot())
                }
                .pointerInput(trackId, scrubEnabled) {
                    // 点击与长按拖动合并在同一手势中：Surface 的 clickable 位于内层，
                    // 外层手势消费抬手事件无法阻止它，因此不通过 onClick 委托点击。
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (latestHideCapsule.value()) return@awaitEachGesture
                        // 播放键、队列键等子按钮已消费按下事件，不由胶囊处理。
                        if (down.isConsumed) return@awaitEachGesture
                        val press = PressInteraction.Press(down.position - Offset(bezelPx, bezelPx))
                        interactionSource.tryEmit(press)
                        var pressActive = true

                        try {
                            // 等待长按超时或抬手，超时返回 null 时才进入进度调整。
                            val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: return@withTimeoutOrNull false
                                    if (change.isConsumed) return@withTimeoutOrNull false
                                    if (!change.pressed) {
                                        change.consume()
                                        interactionSource.tryEmit(PressInteraction.Release(press))
                                        pressActive = false
                                        latestOnOpen.value()
                                        return@withTimeoutOrNull false
                                    }
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        return@withTimeoutOrNull false
                                    }
                                }
                                @Suppress("UNREACHABLE_CODE")
                                false
                            }
                            if (settled != null) return@awaitEachGesture

                            interactionSource.tryEmit(PressInteraction.Release(press))
                            pressActive = false
                            val total = state.playback.value.durationMs
                            if (!scrubEnabled || total <= 0L) return@awaitEachGesture
                            val startFraction =
                                (Playback.controller.progress.value.positionMs.toFloat() / total)
                                    .coerceIn(0f, 1f)
                            scrubFraction = startFraction
                            scrubCanceled = false
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)

                            val widthPx = size.width.coerceAtLeast(1).toFloat()
                            var cancelHapticNotified = false
                            var interrupted = false
                            var target: Float? = null
                            var canceled = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    interrupted = true
                                    break
                                }
                                change.consume()
                                val travel = change.position - down.position
                                scrubFraction = (startFraction + travel.x / widthPx).coerceIn(0f, 1f)
                                val nowCanceled = travel.y < -cancelThresholdPx
                                scrubCanceled = nowCanceled
                                if (nowCanceled && !cancelHapticNotified) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                cancelHapticNotified = nowCanceled
                                if (!change.pressed) {
                                    target = scrubFraction
                                    canceled = nowCanceled
                                    break
                                }
                            }
                            if (!interrupted && target != null && !canceled) {
                                Playback.controller.seekTo((target * total).toLong().coerceIn(0L, total))
                            }
                        } finally {
                            // 手势被取消（换曲或切换页面）时也要收尾，避免气泡残留在界面上。
                            if (pressActive) interactionSource.tryEmit(PressInteraction.Cancel(press))
                            scrubFraction = null
                            scrubCanceled = false
                        }
                    }
                },
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = innerShape,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(MiniPlayerBezel),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .indication(interactionSource, LocalIndication.current),
                ) {
                    // 强调色进度铺满整块区域：折叠时作为胶囊底色，展开后只在露出的边角可见。
                    // 过渡期间真实胶囊虽然隐藏，仍需同步进度，否则交接的第一帧会显示旧进度。
                    CapsuleProgressHost(
                        durationProvider = { state.playback.value.durationMs },
                        scrubFraction = scrubFraction,
                        scrubDimmed = scrubCanceled,
                        innerShape = innerShape,
                        hideCapsule = hideCapsule,
                        paintEnabled = capsuleProgressPaint,
                        reveal = capsuleProgressReveal,
                        modifier = Modifier.matchParentSize(),
                    )

                    Column(
                        modifier = Modifier.graphicsLayer {
                            alpha = if (lyricPeekActive) {
                                (1f - lyricPeekAmount()).coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                        },
                    ) {
                        // 折叠行高度固定，展开时上半部分保持原样。
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(MiniPlayerRowHeight)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // 封面外框与手势保持在固定容器上，仅内部封面在切歌时做淡变。
                            // 过渡状态只依赖展示快照
                            // agents see: .agents/memories/codes/ui-App.md#迷你播放条的信息来源
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .onGloballyPositioned { coordinates ->
                                        onCapsuleCoverBoundsChanged(coordinates.boundsInRoot())
                                    }
                                    .pointerInput(trackId) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            if (latestHideCapsule.value()) return@awaitEachGesture
                                            var started = false
                                            var released = false
                                            var upPx = 0f
                                            var velocityUpPxPerSec = 0f
                                            var lastY = down.position.y
                                            var lastUptime = down.uptimeMillis
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!started) {
                                                    if (!change.pressed) break
                                                    val travel = change.position - down.position
                                                    if (travel.getDistance() > viewConfiguration.touchSlop) {
                                                        if (travel.y < 0f && abs(travel.y) > abs(travel.x)) {
                                                            started = true
                                                            change.consume()
                                                            latestOpenDragStart.value()
                                                            upPx = (-travel.y).coerceAtLeast(0f)
                                                            latestOpenDragChange.value(upPx)
                                                            lastY = change.position.y
                                                            lastUptime = change.uptimeMillis
                                                        } else {
                                                            break
                                                        }
                                                    } else if (
                                                        change.uptimeMillis - down.uptimeMillis >=
                                                        viewConfiguration.longPressTimeoutMillis
                                                    ) {
                                                        // 长按进入进度调整，不作为上滑展开处理。
                                                        break
                                                    }
                                                } else {
                                                    change.consume()
                                                    if (!change.pressed) {
                                                        released = true
                                                        latestOpenDragEnd.value(velocityUpPxPerSec)
                                                        break
                                                    }
                                                    val dtMs = (change.uptimeMillis - lastUptime).coerceAtLeast(1L)
                                                    val deltaUp = lastY - change.position.y
                                                    velocityUpPxPerSec = velocityUpPxPerSec * 0.6f +
                                                        (deltaUp * 1000f / dtMs) * 0.4f
                                                    upPx = (down.position.y - change.position.y).coerceAtLeast(0f)
                                                    latestOpenDragChange.value(upPx)
                                                    lastY = change.position.y
                                                    lastUptime = change.uptimeMillis
                                                }
                                            }
                                            if (started && !released) {
                                                latestOpenDragCancel.value()
                                            }
                                        }
                                    },
                            ) {
                                AnimatedContent(
                                    targetState = miniCover,
                                    transitionSpec = { trackCoverTransition().using(SizeTransform(clip = false)) },
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                    label = "mini-cover-change",
                                ) { shown ->
                                    CoverArt(
                                        url = shown.coverUrl,
                                        modifier = Modifier.fillMaxSize(),
                                        cornerRadius = FollowRadius.medium,
                                    )
                                }
                            }

                            Spacer(Modifier.width(12.dp))

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .graphicsLayer {
                                        val r = revealPhase(capsuleElementReveal(), 0.12f, 0.78f)
                                        alpha = r
                                        translationY = (1f - r) * 6.dp.toPx()
                                    },
                            ) {
                                AnimatedContent(
                                    targetState = miniInfo,
                                    transitionSpec = { trackTextTransition().using(SizeTransform(clip = false)) },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterStart,
                                    label = "mini-info-change",
                                ) { shown ->
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = shown.title.ifBlank { "未在播放" },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = shown.artist.ifBlank { " " },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.width(4.dp))

                            // 队列入口：点击展开胶囊，再次点击收回。
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    alpha = revealPhase(capsuleElementReveal(), 0.3f, 1f)
                                },
                            ) {
                                CapsuleButton(
                                    onClick = onToggleQueue,
                                    size = 44.dp,
                                    containerColor = Color.Transparent,
                                    contentColor = if (queueOpen) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QueueMusic,
                                        contentDescription = if (queueOpen) "收起播放队列" else "播放队列",
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.width(2.dp))

                            Box(
                                modifier = Modifier.graphicsLayer {
                                    alpha = revealPhase(capsuleElementReveal(), 0.3f, 1f)
                                },
                            ) {
                                CapsuleButton(
                                    onClick = onToggle,
                                    size = 48.dp,
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) {
                                            Icons.Rounded.Pause
                                        } else {
                                            Icons.Rounded.PlayArrow
                                        },
                                        contentDescription = if (isPlaying) "暂停" else "播放",
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }

                        // 展开区域：队列在其中滚动，右下角提供「全部」入口。
                        AnimatedVisibility(
                            visible = queueOpen,
                            enter = fadeIn(tween(140, delayMillis = 60)),
                            exit = fadeOut(tween(90)),
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "播放队列",
                                        style = FollowTypeEmphasized.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = onOpenFullQueue) { Text("全部") }
                                }

                                // 展开区单独使用一层实色背景，避免胶囊的进度底色透出，使列表显示发脏。
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(FollowRadius.large),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(vertical = 6.dp, horizontal = 6.dp),
                                    ) {
                                        queueContent()
                                    }
                                }
                            }
                        }
                    }
                    if (lyricPeekActive) {
                        CapsuleLyricPeek(
                            state = state,
                            peekLanded = lyricPeekLanded,
                            amount = lyricPeekAmount,
                            onOpen = onOpen,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        // 气泡必须放在胶囊外部，因为内层 Surface 会把内容裁剪到自身形状内。
        scrubFraction?.let { fraction ->
            val total = state.playback.value.durationMs
            val targetMs = (fraction * total).toLong().coerceIn(0L, total)
            val lines = state.lyrics?.lines.orEmpty()
            val offsetMs = state.trackById(state.playback.value.trackId)?.lyricOffsetMs ?: 0L
            val currentIndex = currentLineIndex(lines, (targetMs - offsetMs).coerceAtLeast(0L))
            val window = ScrubLyricWindow(
                currentIndex = currentIndex,
                lines = if (currentIndex < 0) {
                    emptyList()
                } else {
                    buildList {
                        for (index in (currentIndex - 1)..(currentIndex + 1)) {
                            val line = lines.getOrNull(index) ?: continue
                            add(
                                ScrubLyricLine(
                                    index = index,
                                    text = line.text.ifBlank { "…" },
                                    translation = line.translation?.takeIf { it.isNotBlank() },
                                    active = index == currentIndex,
                                    past = index < currentIndex,
                                ),
                            )
                        }
                    }
                },
            )
            ScrubBubble(
                window = window,
                timeText = formatDuration(targetMs),
                canceled = scrubCanceled,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    // 气泡显示在胶囊上方，但测量高度按 0 上报，避免父容器计入气泡高度而撑高胶囊。
                    // 位置在放置阶段按自身高度上移，不必回写状态。
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, 0) {
                            placeable.placeRelative(0, -(placeable.height + bubbleGapPx))
                        }
                    },
            )
        }
    }
}

/**
 * 迷你播放条的进度底色宿主：把隐藏状态的读取放在这个小组合中，
 * 过渡结束后隐藏标记翻转只重组这一小块，不会让整条胶囊重组。
 */
@Composable
private fun CapsuleProgressHost(
    durationProvider: () -> Long,
    scrubFraction: Float?,
    scrubDimmed: Boolean,
    innerShape: RoundedCornerShape,
    hideCapsule: () -> Boolean,
    paintEnabled: () -> Boolean,
    reveal: () -> Float,
    modifier: Modifier = Modifier,
) {
    // 收起动画每帧都会更新进度，隐藏标记只在交接阈值翻转一次。
    // 用派生状态只在布尔值变化时重组，避免把逐帧进度读进组合。
    val latestHideCapsule = rememberUpdatedState(hideCapsule)
    val capsuleHidden by remember { derivedStateOf { latestHideCapsule.value() } }
    CompositionLocalProvider(
        LocalTabContentVisible provides (LocalTabContentVisible.current || capsuleHidden),
    ) {
        CapsuleProgressBackground(
            durationProvider = durationProvider,
            color = MaterialTheme.colorScheme.primary.copy(alpha = CapsuleProgressFillAlpha),
            scrubFraction = scrubFraction,
            scrubDimmed = scrubDimmed,
            reveal = reveal,
            paintEnabled = paintEnabled,
            modifier = modifier.clip(innerShape),
        )
    }
}

// 最小触控区会超出胶囊范围
// agents see: .agents/memories/codes/ui-App.md#迷你播放条的按钮与包边
/**
 * 胶囊内的圆形按钮，尺寸由调用方决定，不受 Material 3 最小触控区限制。
 */
@Composable
private fun CapsuleButton(
    onClick: () -> Unit,
    size: Dp,
    containerColor: Color,
    contentColor: Color,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

/** 双层胶囊的包边宽度，内层圆角相应减去该宽度。 */
internal val MiniPlayerBezel: Dp = 4.dp

/** 迷你播放条折叠时的外胶囊高度，比导航栏更高，为内部元素留出放大空间。 */
internal val MiniPlayerCollapsedHeight: Dp = 80.dp

/** 折叠行高度：外胶囊高度减去上下两侧的包边宽度。 */
private val MiniPlayerRowHeight: Dp = MiniPlayerCollapsedHeight - MiniPlayerBezel * 2

/** 展开后的外胶囊高度，队列区可显示三行多一点。 */
private val MiniPlayerExpandedHeight: Dp = 340.dp

/** 下滑拖动时，拖动进度的前 1/4 用于完成歌词视口高度居中。 */
internal const val LyricsCenterLeadFactor = 4f

/** 胶囊上滑与播放页下滑的拖动行程为屏幕高度的 0.4 倍，拖完可将容器展开到全屏或收拢回胶囊。 */
internal const val OpenDragRangeFraction = 0.4f

/** 松手时判断展开或收起是否完成的进度阈值与速度阈值。 */
internal const val OpenDragCompleteProgress = 0.28f
internal const val DismissCompleteProgress = 0.72f
internal const val DragCompleteVelocityPxPerSec = 900f

/** 胶囊圆角：折叠时等于外胶囊高度的一半，展开后仍保持圆角面板。 */
internal val MiniPlayerCorner: Dp = 40.dp
