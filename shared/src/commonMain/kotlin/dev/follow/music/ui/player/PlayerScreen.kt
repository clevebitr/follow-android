package dev.follow.music.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.follow.music.core.LyricLine
import dev.follow.music.core.Track
import dev.follow.music.player.Playback
import dev.follow.music.ui.state.QueuePanel
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.FollowBackdrop
import dev.follow.music.ui.lyrics.AppleMusicLyrics
import dev.follow.music.ui.lyrics.LyricLayout
import dev.follow.music.ui.lyrics.LyricStyle
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.LyricLoadState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.LocalWindowSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import dev.follow.music.ui.state.loadLyrics
import dev.follow.music.ui.state.openLyricOffsetPanel
import dev.follow.music.ui.state.openLyricSearch
import dev.follow.music.ui.state.openPlaylistPicker
import dev.follow.music.ui.state.openEditTrack
import dev.follow.music.ui.state.openMatch
import dev.follow.music.ui.state.play
import dev.follow.music.ui.state.toggleQueueShuffle
import dev.follow.music.ui.state.openQueuePanel

/**
 * 播放页的前景色。
 *
 * 播放页叠在背景遮罩上，没有外层 Surface 提供内容色，因此文字与图标统一取
 * `onSurface`，在浅色与深色主题下都适用。
 */
@Composable
internal fun playerForeground(alpha: Float = 1f): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)

/** 切歌时用于文字淡入淡出的曲目展示快照，不含收听统计。 */
// 切歌过渡只跟随曲目展示字段
// agents see: .agents/memories/codes/ui-PlayerScreen.md#切歌时封面与曲名的过渡
@Immutable
internal data class PlayerTrackInfo(
    val id: String?,
    val title: String,
    val artist: String,
    val artists: List<String>,
    val album: String,
)

/** 播放页展示与歌词排版使用的曲目快照；统计字段变化时不更新。 */
@Immutable
private data class PlayerTrackView(
    val id: String?,
    val title: String,
    val artist: String,
    val artists: List<String>,
    val album: String,
    val coverUrl: String?,
    val lyricOffsetMs: Long,
)

private fun playerTrackViewOf(track: Track?): PlayerTrackView =
    if (track == null) {
        PlayerTrackView(null, "", "", emptyList(), "", null, 0L)
    } else {
        PlayerTrackView(
            id = track.id,
            title = track.title,
            artist = track.displayArtist,
            artists = track.artists,
            album = track.album,
            coverUrl = track.coverUrl,
            lyricOffsetMs = track.lyricOffsetMs,
        )
    }

/** 顶栏固定高度：显隐与字体加载不得改变它，否则封面目标位置会跟着移动。 */
private val PlayerTopBarHeight = 56.dp

/** 顶部把手的占用高度，下滑判定区要覆盖到把手底部。 */
private val PlayerHandleHeight = 12.dp

/** 封面切换动画的目标键，只在曲目 id 或封面地址变化时改变。 */
@Immutable
internal data class PlayerCoverKey(val id: String?, val coverUrl: String?)

/**
 * 播放页容器相对全屏的视口变换。
 *
 * 根坐标点按 `offset + 点 * scale` 映射到容器里的同相对位置，
 * 供需要随容器一起收进胶囊的元素复用。
 */
@Immutable
data class PlayerViewportTransform(
    val scaleX: Float,
    val scaleY: Float,
    val offsetX: Float,
    val offsetY: Float,
) {
    companion object {
        val Identity = PlayerViewportTransform(1f, 1f, 0f, 0f)
    }
}

/**
 * 播放页：封面与歌词两页横向分页。
 *
 * 进入时默认停在封面页，左上角始终是收起按钮。背景分两档：静态档用封面放大
 * 模糊后叠加主题色遮罩，流体档用由封面色相驱动的色场。页面只订阅播放事件，
 * 不订阅进度，进度由歌词与进度条在各自叶子节点读取。
 */
@Composable
fun PlayerScreen(
    state: FollowAppState,
    coverPagerState: PagerState,
    modifier: Modifier = Modifier,
    onCoverBoundsChanged: (Rect) -> Unit = {},
    onPageChanged: (PlayerPage) -> Unit = {},
    hideCover: () -> Boolean = { false },
    backdropAlpha: () -> Float = { 1f },
    chromeAlpha: () -> Float = { 1f },
    coverDetailsAlpha: () -> Float = chromeAlpha,
    instantLyricsEntry: Boolean = false,
    panelProgress: () -> Float = { 1f },
    lyricsCenterProgress: () -> Float = { 0f },
    lyricsScaleProvider: () -> Float = { 1f },
    containerCenterYProvider: () -> Float = { 0f },
    onRequestCollapse: () -> Unit = {},
    /** 展开与收起过渡期间暂停控制面板的星尘律动，过渡结束后恢复。 */
    pauseRhythm: () -> Boolean = { false },
    /** 过渡期间暂停进度条订阅，避免每次进度刷新触发滑块重组与语义检查。 */
    progressEnabled: () -> Boolean = { true },
    /** 展开过渡结束后才允许提前组合歌词页，避免一次性开销落在展开动画的帧上。 */
    lyricsPrewarmSettled: () -> Boolean = { false },
    /** 歌词页预组合与测量完成时通知外层，隐藏准备阶段据此决定何时开始展开。 */
    lyricStyle: LyricStyle,
    premeasuredLyricLayout: State<LyricLayout?>,
    /** 当前容器视口变换，把手在过渡期间按它跟随容器缩放移动。 */
    viewportTransform: () -> PlayerViewportTransform = { PlayerViewportTransform.Identity },
    onDismissDragStart: () -> Unit = {},
    onDismissDragChange: (Float) -> Unit = {},
    onDismissDragEnd: (Float) -> Unit = {},
    onDismissDragCancel: () -> Unit = {},
) {
    // 播放快照按字段分开收集，并只在真正使用的地方读取：
    // 点歌后的缓冲、时长与播放事件不会重组整张播放页。
    // agents see: .agents/memories/codes/ui-PlayerScreen.md#播放快照的字段级订阅
    val playbackTrackId = remember(state) {
        state.playback.map { it.trackId }.distinctUntilChanged()
    }.collectAsState(state.playback.value.trackId)
    // 曲目展示快照按需重算：播放次数、收听时长等统计写入文件时不会触发整页重组。
    val trackView by remember(state) {
        derivedStateOf { playerTrackViewOf(state.displayedTrack(playbackTrackId.value)) }
    }
    val trackInfo = remember(
        trackView.id,
        trackView.title,
        trackView.artist,
        trackView.artists,
        trackView.album,
    ) {
        PlayerTrackInfo(
            id = trackView.id,
            title = trackView.title,
            artist = trackView.artist,
            artists = trackView.artists,
            album = trackView.album,
        )
    }
    val coverKey = remember(trackView.id, trackView.coverUrl) {
        PlayerCoverKey(id = trackView.id, coverUrl = trackView.coverUrl)
    }

    // 拖动进度状态由容器对象持有，不在本层读取值；拖动过程中只重组滑块叶子。
    val scrubbingState = remember { mutableStateOf(false) }
    val scrubFractionState = remember { mutableFloatStateOf(0f) }
    val pagerState = rememberPagerState(
        initialPage = PlayerPage.Cover.ordinal,
        pageCount = { PlayerPage.entries.size },
    )
    val visitedPages = remember {
        List(PlayerPage.entries.size) { mutableStateOf(it == PlayerPage.Cover.ordinal) }
    }
    val scope = rememberCoroutineScope()
    val latestOnPageChanged = rememberUpdatedState(onPageChanged)

    // 每次进入播放页都回到封面页；复位不依赖旧页面销毁，收起动画期间也能执行。
    LaunchedEffect(pagerState, state) {
        snapshotFlow { state.screen is Screen.Player }.collect { isPlayer ->
            if (isPlayer && pagerState.currentPage != PlayerPage.Cover.ordinal) {
                pagerState.scrollToPage(PlayerPage.Cover.ordinal)
            }
        }
    }
    LaunchedEffect(coverPagerState, state) {
        snapshotFlow { state.screen is Screen.Player }.collect { isPlayer ->
            val front = coverPagerState.currentPage == CoverFrontPage &&
                coverPagerState.currentPageOffsetFraction == 0f
            if (isPlayer && !front) coverPagerState.scrollToPage(CoverFrontPage)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage }.collect { page ->
            if (page in visitedPages.indices) visitedPages[page].value = true
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (page in visitedPages.indices) visitedPages[page].value = true
            PlayerPage.entries.getOrNull(page)?.let { latestOnPageChanged.value(it) }
        }
    }

    val window = LocalWindowSize.current
    // 时长与封面只交给需要它们的子层读取，不在播放页根组合订阅。
    val playbackDuration = remember(state) {
        state.playback.map { it.durationMs }.distinctUntilChanged()
    }.collectAsState(state.playback.value.durationMs)
    val playbackCover = remember(state) {
        state.playback.map { it.coverUrl }.distinctUntilChanged()
    }.collectAsState(state.playback.value.coverUrl)
    val lyricOffset = trackView.lyricOffsetMs
    val latestDismissStart = rememberUpdatedState(onDismissDragStart)
    val latestDismissChange = rememberUpdatedState(onDismissDragChange)
    val latestDismissEnd = rememberUpdatedState(onDismissDragEnd)
    val latestDismissCancel = rememberUpdatedState(onDismissDragCancel)
    val density = LocalDensity.current
    // 首屏歌词的预热与预组合
    // agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#首屏歌词的预热与幕后组合
    // 排版在后台完成后，展开过渡结束再把歌词页预先组合出来，
    // 首次进入歌词页时只剩翻页位移，不临时组合整页歌词行；
    // 展开动画期间不组合，避免这几十毫秒的首次组合落在动画帧上。
    LaunchedEffect(pagerState) {
        snapshotFlow { premeasuredLyricLayout.value != null && lyricsPrewarmSettled() }
            .distinctUntilChanged()
            .collect { ready ->
                if (!ready) return@collect
                // 歌词页首次组合要几十毫秒，等展开收尾的最后一帧过去再组合，不落在动画帧上
                delay(LyricsPrewarmDelayMs)
                visitedPages[PlayerPage.Lyrics.ordinal].value = true
            }
    }
    val topDismissZonePx =
        WindowInsets.statusBars.getTop(density) +
            with(density) { (PlayerTopBarHeight + PlayerHandleHeight + 8.dp).toPx() }
    var playerRootTopPx by remember { mutableFloatStateOf(0f) }
    val lyricsAnchorState = remember { mutableFloatStateOf(0f) }
    var lyricsAnchorPx by lyricsAnchorState
    var pagerTopInPlayerPx by remember { mutableFloatStateOf(0f) }
    var pagerHeightPx by remember { mutableFloatStateOf(0f) }
    var panelHeightPx by remember { mutableFloatStateOf(0f) }
    // 歌词页的回调与排版读取器保持稳定引用，播放状态刷新导致播放页重组时，
    // 已组合好的歌词页可以整棵跳过，不重新组合几十行歌词。
    val premeasuredLayoutProvider: () -> LyricLayout? = remember {
        { premeasuredLyricLayout.value }
    }
    val lyricsAnchorSink: (Float) -> Unit = remember {
        { anchor ->
            if (anchor != lyricsAnchorState.floatValue) lyricsAnchorState.floatValue = anchor
        }
    }
    val lyricsPositionProvider: () -> Long = remember(lyricOffset, playbackDuration) {
        {
            val durationMs = playbackDuration.value
            if (scrubbingState.value) {
                (durationMs * scrubFractionState.value).toLong() - lyricOffset
            } else {
                Playback.controller.progress.value.positionMs - lyricOffset
            }
        }
    }
    val lyricsSeekHandler: (Long) -> Unit = remember(lyricOffset) {
        { target -> Playback.controller.seekTo(target + lyricOffset) }
    }
    val lyricsEmptyContent: @Composable () -> Unit = remember {
        {
            LyricPlaceholder(
                loadState = state.lyricState,
                onSearch = { state.openLyricSearch() },
                onReload = {
                    state.displayedTrack(state.playback.value.trackId)
                        ?.let { state.loadLyrics(it) }
                },
            )
        }
    }
    val lyricsPositionKey = remember(trackView.id, lyricOffset) { trackView.id to lyricOffset }

    // 封面页整页可下滑收起；卡片页从顶部把手下滑时先把卡片页跟手拉回封面，再把剩余位移交给收起进度。
    val dismissModifier = Modifier.pointerInput(pagerState, topDismissZonePx) {
        fun coverPagerAtFront(): Boolean =
            coverPagerState.currentPage == CoverFrontPage &&
                kotlin.math.abs(coverPagerState.currentPageOffsetFraction) < 0.001f

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val currentTab = PlayerPage.entries[pagerState.currentPage]
            val onCoverCardsPage = currentTab == PlayerPage.Cover && !coverPagerAtFront()
            if (onCoverCardsPage && down.position.y <= topDismissZonePx) {
                var started = false
                var released = false
                var dismissStarted = false
                var accumulatedDownPx = 0f
                var pagerMovedDownPx = 0f
                var velocityDownPxPerSec = 0f
                var lastY = down.position.y
                var lastUptime = down.uptimeMillis
                val pageSizePx = coverPagerState.layoutInfo.pageSize.toFloat().let { size ->
                    if (size > 0f) size else pagerHeightPx
                }.coerceAtLeast(1f)

                fun handoffToDismiss(fingerDownPx: Float) {
                    if (dismissStarted) return
                    dismissStarted = true
                    latestDismissStart.value()
                    accumulatedDownPx = fingerDownPx.coerceAtLeast(0f)
                    latestDismissChange.value(accumulatedDownPx)
                    if (!coverPagerAtFront()) {
                        scope.launch {
                            coverPagerState.animateScrollToPage(
                                page = CoverFrontPage,
                                animationSpec = tween(
                                    durationMillis = CoverReturnSnapMs,
                                    easing = EmphasizedEasing,
                                ),
                            )
                        }
                    }
                }

                fun applyDownDelta(deltaY: Float) {
                    if (dismissStarted) {
                        accumulatedDownPx = (accumulatedDownPx + deltaY).coerceAtLeast(0f)
                        latestDismissChange.value(accumulatedDownPx)
                        return
                    }
                    val remainingPage = (pageSizePx - pagerMovedDownPx).coerceAtLeast(0f)
                    if (deltaY > 0f && remainingPage <= pageSizePx * CoverReturnHandoffFraction) {
                        handoffToDismiss(deltaY)
                        return
                    }
                    val consumed = coverPagerState.dispatchRawDelta(-deltaY * CoverReturnDragGain)
                    val movedDown = -consumed
                    pagerMovedDownPx += movedDown
                    if (deltaY > 0f) {
                        val fingerConsumed = movedDown / CoverReturnDragGain
                        val leftoverFinger = (deltaY - fingerConsumed).coerceAtLeast(0f)
                        val remainingAfter = (pageSizePx - pagerMovedDownPx).coerceAtLeast(0f)
                        if (remainingAfter <= 0.01f && leftoverFinger > 0.01f) {
                            handoffToDismiss(leftoverFinger)
                        }
                    }
                }

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!started) {
                        if (!change.pressed) break
                        val travel = change.position - down.position
                        if (travel.getDistance() > viewConfiguration.touchSlop) {
                            if (travel.y > 0f && kotlin.math.abs(travel.y) > kotlin.math.abs(travel.x)) {
                                started = true
                                change.consume()
                                applyDownDelta(travel.y)
                                lastY = change.position.y
                                lastUptime = change.uptimeMillis
                            } else {
                                break
                            }
                        }
                    } else {
                        change.consume()
                        if (!change.pressed) {
                            released = true
                            break
                        }
                        val dtMs = (change.uptimeMillis - lastUptime).coerceAtLeast(1L)
                        val deltaY = change.position.y - lastY
                        velocityDownPxPerSec = velocityDownPxPerSec * 0.6f + (deltaY * 1000f / dtMs) * 0.4f
                        applyDownDelta(deltaY)
                        lastY = change.position.y
                        lastUptime = change.uptimeMillis
                    }
                }
                when {
                    started && dismissStarted && released -> latestDismissEnd.value(velocityDownPxPerSec)
                    started && dismissStarted -> latestDismissCancel.value()
                    started -> {
                        val settleToFront = velocityDownPxPerSec >= CoverPageSettleVelocityPxPerSec ||
                            (velocityDownPxPerSec > -CoverPageSettleVelocityPxPerSec &&
                                pagerMovedDownPx >= pageSizePx * CoverReturnSettleFraction)
                        val target = if (settleToFront) CoverFrontPage else CoverCardsPage
                        scope.launch {
                            coverPagerState.animateScrollToPage(
                                page = target,
                                animationSpec = spring(
                                    dampingRatio = 0.86f,
                                    stiffness = 420f,
                                ),
                            )
                        }
                    }
                }
                return@awaitEachGesture
            }
            val allowed = when (currentTab) {
                PlayerPage.Cover -> !onCoverCardsPage
                else -> down.position.y <= topDismissZonePx
            }
            if (!allowed) return@awaitEachGesture

            var started = false
            var released = false
            var velocityDownPxPerSec = 0f
            var lastY = down.position.y
            var lastUptime = down.uptimeMillis
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!started) {
                    if (!change.pressed) break
                    val travel = change.position - down.position
                    if (travel.getDistance() > viewConfiguration.touchSlop) {
                        if (travel.y > 0f && kotlin.math.abs(travel.y) > kotlin.math.abs(travel.x)) {
                            started = true
                            change.consume()
                            latestDismissStart.value()
                            latestDismissChange.value(travel.y)
                            lastY = change.position.y
                            lastUptime = change.uptimeMillis
                        } else {
                            break
                        }
                    }
                } else {
                    change.consume()
                    if (!change.pressed) {
                        released = true
                        latestDismissEnd.value(velocityDownPxPerSec)
                        break
                    }
                    val dtMs = (change.uptimeMillis - lastUptime).coerceAtLeast(1L)
                    val deltaY = change.position.y - lastY
                    velocityDownPxPerSec = velocityDownPxPerSec * 0.6f + (deltaY * 1000f / dtMs) * 0.4f
                    latestDismissChange.value((change.position.y - down.position.y).coerceAtLeast(0f))
                    lastY = change.position.y
                    lastUptime = change.uptimeMillis
                }
            }
            if (started && !released) latestDismissCancel.value()
        }
    }
    // 播放页内容色统一取 onSurface
    // agents see: .agents/memories/codes/ui-PlayerScreen.md#播放页的内容色
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(
            modifier = modifier
                .then(dismissModifier)
                .fillMaxSize()
                .onGloballyPositioned { coordinates ->
                    val top = coordinates.positionInRoot().y
                    if (top != playerRootTopPx) playerRootTopPx = top
                },
        ) {
            // 背景单独成层，过渡时只有背景透明度随容器进度变化，不影响上层文字与歌词。
            FollowBackdrop(
                style = state.appearance.backdrop,
                coverUrl = trackView.coverUrl ?: playbackCover.value,
                paused = pauseRhythm,
                rhythmEnabled = { state.appearance.backdropRhythmEnabled && !pauseRhythm() },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropAlpha().coerceIn(0f, 1f) },
            ) {}

            // 播放页各块在这一列里限宽居中；手机宽度下宽度上限大于可用宽度，实际不生效。
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 顶部区域统一避开状态栏：把手在最上方，下面一行是收起按钮、分页切换器与更多菜单。
                Column(
                    modifier = Modifier
                        .widthIn(max = window.contentMaxWidth)
                        .fillMaxWidth()
                        .statusBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 顶部把手提示可下滑退出：手势由根布局的下滑检测统一处理，这里只做视觉提示。
                    PlayerTopHandle(
                        chromeAlpha = chromeAlpha,
                        viewportTransform = viewportTransform,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PlayerHandleHeight),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 固定顶栏高度，避免字体加载与元素显隐推动下方封面页的目标位置。
                            .height(PlayerTopBarHeight)
                            .padding(start = 6.dp, end = 6.dp, top = 8.dp)
                            .graphicsLayer {
                                val alpha = chromeAlpha().coerceIn(0f, 1f)
                                this.alpha = alpha
                                translationY = -(1f - alpha) * 10.dp.toPx()
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onRequestCollapse) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "收起播放页")
                        }

                        Spacer(Modifier.weight(1f))

                        TabSwitcher(
                            currentPage = { PlayerPage.entries[pagerState.currentPage] },
                            onSelect = { target ->
                                visitedPages[target.ordinal].value = true
                                scope.launch { pagerState.animateScrollToPage(target.ordinal) }
                            },
                        )

                        Spacer(Modifier.weight(1f))

                        PlayerTopMenu(state = state, trackId = trackView.id)
                    }
                }

                // 外层不加图层变换，位置读数不受缩放与平移影响，避免拖动时抖动。
                Box(
                    modifier = Modifier
                        .widthIn(max = window.contentMaxWidth)
                        .fillMaxWidth()
                        .weight(1f)
                        .onGloballyPositioned { coordinates ->
                            pagerTopInPlayerPx = coordinates.positionInRoot().y - playerRootTopPx
                            pagerHeightPx = coordinates.size.height.toFloat()
                        },
                ) {
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = PlayerPage.entries.lastIndex,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                // 缩放居中只作用于歌词页；封面页的共享封面变形依赖未变换的封面矩形。
                                val centered = if (pagerState.currentPage == PlayerPage.Lyrics.ordinal) {
                                    lyricsCenterProgress().coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                if (centered > 0f && pagerHeightPx > 0f) {
                                    val scaleTarget = lyricsScaleProvider().coerceIn(0f, 1f)
                                    val scaleValue = 1f - (1f - scaleTarget) * centered
                                    // 歌词页顶部与 pager 顶部对齐，当前行中心即本地锚点。
                                    val localAnchorY = lyricsAnchorPx
                                    val pivotFraction = (localAnchorY / pagerHeightPx).coerceIn(0f, 1f)
                                    transformOrigin = TransformOrigin(0.5f, pivotFraction)
                                    scaleX = scaleValue
                                    scaleY = scaleValue
                                    val targetLocalY = containerCenterYProvider() - pagerTopInPlayerPx
                                    translationY = (targetLocalY - localAnchorY) * centered
                                } else {
                                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationY = 0f
                                }
                            },
                        verticalAlignment = Alignment.Top,
                    ) { page ->
                        val tab = PlayerPage.entries[page]
                        PlayerPageHost(pagerState = pagerState, tab = tab, visitedPages = visitedPages) { activeProvider ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                when (tab) {
                                    PlayerPage.Cover -> CoverPanel(
                                        state = state,
                                        pageState = coverPagerState,
                                        trackInfo = trackInfo,
                                        coverKey = coverKey,
                                        trackId = trackView.id,
                                        maxWidth = window.playerMaxWidth,
                                        hideCover = hideCover,
                                        detailsAlpha = coverDetailsAlpha,
                                        activeProvider = activeProvider,
                                        loadGate = progressEnabled,
                                        onCoverBoundsChanged = onCoverBoundsChanged,
                                    )

                                    PlayerPage.Lyrics -> {
                                        val lyrics = state.lyrics
                                        Box(
                                            modifier = Modifier
                                                .widthIn(max = window.playerMaxWidth)
                                                .fillMaxSize()
                                                // 上下边缘做 alpha 渐隐：用离屏合成把内容擦成透明，
                                                // 不覆盖背景色，避免在亮色封面上出现深色方框。
                                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                                .drawWithCache {
                                                    val fadeTop = 72.dp.toPx()
                                                    val fadeBottom = 108.dp.toPx()
                                                    val fadeBrush = Brush.verticalGradient(
                                                        0f to Color.Transparent,
                                                        (fadeTop / size.height).coerceIn(0f, 0.45f) to Color.Black,
                                                        (1f - fadeBottom / size.height).coerceIn(0.55f, 1f) to Color.Black,
                                                        1f to Color.Transparent,
                                                    )
                                                    onDrawWithContent {
                                                        val centered = lyricsCenterProgress().coerceIn(0f, 1f)
                                                        if (centered > 0f) {
                                                            // 退出时把歌词裁剪到当前句附近的窄范围，避免收起后看到相邻句。
                                                            val halfBand = with(density) { 30.sp.toPx() }
                                                            val top = (0f * (1f - centered) + (lyricsAnchorPx - halfBand) * centered)
                                                                .coerceIn(0f, size.height)
                                                            val bottom = (size.height * (1f - centered) + (lyricsAnchorPx + halfBand) * centered)
                                                                .coerceIn(0f, size.height)
                                                            clipRect(top = top, bottom = bottom) {
                                                                this@onDrawWithContent.drawContent()
                                                            }
                                                        } else {
                                                            drawContent()
                                                        }
                                                        drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
                                                    }
                                                },
                                        ) {
                                            LyricsPlaybackHost(state, scrubbingState) { playing, pausedNow ->
                                                AppleMusicLyrics(
                                                    lines = lyrics?.lines.orEmpty(),
                                                    position = lyricsPositionProvider,
                                                    isPlaying = playing,
                                                    paused = pausedNow,
                                                    onActiveAnchorChanged = lyricsAnchorSink,
                                                    instantEntry = instantLyricsEntry,
                                                    onSeek = lyricsSeekHandler,
                                                    style = lyricStyle,
                                                    litColor = playerForeground(),
                                                    baseColor = playerForeground(),
                                                    // 曲目与偏移共同决定时间轴规则，任一变化都需要重新锚定插值时钟。
                                                    positionKey = lyricsPositionKey,
                                                    activeProvider = activeProvider,
                                                    premeasuredLayout = premeasuredLayoutProvider,
                                                    emptyContent = lyricsEmptyContent,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }

                PlaybackErrorBannerHost(
                    state = state,
                    trackId = trackView.id,
                    modifier = Modifier.widthIn(max = window.playerMaxWidth),
                )

                Box(
                    modifier = Modifier
                        .widthIn(max = window.playerMaxWidth)
                        .fillMaxWidth()
                        // 面板滑入只改图层位移：用 offset 逐帧修改布局位置会让语义树边界持续变化，
                        // 启用无障碍服务时每帧的语义更新会节流到约 10ms，造成主线程卡顿。
                        .graphicsLayer {
                            val progress = panelProgress().coerceIn(0f, 1f)
                            val travel = if (panelHeightPx > 0f) {
                                panelHeightPx + 12.dp.toPx()
                            } else {
                                220.dp.toPx()
                            }
                            translationY = (1f - progress) * travel
                        }
                        .onSizeChanged { size ->
                            panelHeightPx = size.height.toFloat()
                        },
                ) {
                    PlayerControlsHost(
                        state = state,
                        trackInfo = trackInfo,
                        scrubbingState = scrubbingState,
                        scrubFractionState = scrubFractionState,
                        onOpenQueue = { state.openQueuePanel(QueuePanel.Sheet) },
                        rhythmEnabled = {
                            state.appearance.panelRhythmEnabled && !pauseRhythm()
                        },
                        rhythmIntensity = state.appearance.panelRhythmStrength,
                        progressEnabled = progressEnabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 只把播放/暂停变化传给歌词页的宿主，避免播放状态变化重组整张播放页。 */
@Composable
private fun LyricsPlaybackHost(
    state: FollowAppState,
    scrubbingState: MutableState<Boolean>,
    content: @Composable (isPlaying: Boolean, paused: Boolean) -> Unit,
) {
    val playing by remember(state) {
        state.playback.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsState(state.playback.value.isPlaying)
    content(playing && !scrubbingState.value, !playing)
}

/** 播放失败提示：只订阅错误字段，不随其他播放状态变化重组。 */
@Composable
private fun PlaybackErrorBannerHost(
    state: FollowAppState,
    trackId: String?,
    modifier: Modifier = Modifier,
) {
    val error by remember(state) {
        state.playback.map { it.error }.distinctUntilChanged()
    }.collectAsState(state.playback.value.error)
    error?.let { message ->
        PlaybackErrorBanner(
            message = message,
            onRetry = trackId?.let { id ->
                {
                    state.trackById(id)?.let { current ->
                        state.play(current, restart = true)
                    }
                }
            },
            modifier = modifier,
        )
    }
}

/** 控制面板的播放订阅隔离在子层，播放状态变化只重组控制条本身。 */
@Composable
private fun PlayerControlsHost(
    state: FollowAppState,
    trackInfo: PlayerTrackInfo,
    scrubbingState: MutableState<Boolean>,
    scrubFractionState: MutableState<Float>,
    onOpenQueue: () -> Unit,
    rhythmEnabled: () -> Boolean,
    rhythmIntensity: Float,
    progressEnabled: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val playback by state.playback.collectAsState()
    Controls(
        modifier = modifier,
        trackInfo = trackInfo,
        isPlaying = playback.isPlaying,
        isBuffering = playback.isBuffering,
        durationMs = playback.durationMs,
        shuffle = state.queueShuffle,
        repeatMode = playback.repeatMode,
        scrubbingState = scrubbingState,
        scrubFractionState = scrubFractionState,
        onScrub = { fraction ->
            scrubbingState.value = true
            scrubFractionState.value = fraction
        },
        onScrubFinished = {
            scrubbingState.value = false
            Playback.controller.seekTo((playback.durationMs * scrubFractionState.value).toLong())
        },
        onToggleShuffle = { state.toggleQueueShuffle() },
        onOpenQueue = onOpenQueue,
        rhythmEnabled = rhythmEnabled,
        rhythmIntensity = rhythmIntensity,
        progressEnabled = progressEnabled,
    )
}

/** 播放失败的提示条，直接显示错误原文。 */
@Composable
private fun PlaybackErrorBanner(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
        shape = RoundedCornerShape(FollowRadius.large),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onRetry) {
                    Text(
                        text = "重试",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

/**
 * 播放页顶部把手：下滑退出的视觉提示，手势由根布局的下滑检测处理。
 *
 * 按容器视口变换缩放与位移，跟封面一样随容器收进胶囊；不能只按手指位移平移，
 * 否则会滑到尚未淡出的顶栏元素上。位置状态只在本组合里写入，避免首次测量
 * 触发整张播放页重组。
 */
@Composable
private fun PlayerTopHandle(
    chromeAlpha: () -> Float,
    viewportTransform: () -> PlayerViewportTransform,
    modifier: Modifier = Modifier,
) {
    var handleBounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                if (bounds != handleBounds) handleBounds = bounds
            }
            .graphicsLayer {
                alpha = chromeAlpha().coerceIn(0f, 1f)
                val viewport = viewportTransform()
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = viewport.scaleX
                scaleY = viewport.scaleY
                translationX = viewport.offsetX + handleBounds.left * viewport.scaleX - handleBounds.left
                translationY = viewport.offsetY + handleBounds.top * viewport.scaleY - handleBounds.top
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .background(playerForeground(0.32f), CapsuleShape),
        )
    }
}

/**
 * 分页页面的懒添加与可见性隔离。
 *
 * 首次访问前只占位、不组合内容，访问过后随分页常驻。可见性通过轻量回调下传，
 * 翻页只触发读取它的叶子，而不是整页。
 */
@Composable
private fun PlayerPageHost(
    pagerState: PagerState,
    tab: PlayerPage,
    visitedPages: List<MutableState<Boolean>>,
    content: @Composable (activeProvider: () -> Boolean) -> Unit,
) {
    if (!visitedPages[tab.ordinal].value) return
    val index = tab.ordinal
    val activeProvider: () -> Boolean = remember(pagerState, index) {
        { pagerState.currentPage == index || pagerState.targetPage == index }
    }
    content(activeProvider)
}

@Composable
private fun PlayerTopMenu(
    state: FollowAppState,
    trackId: String?,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
        }
        PlayerMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            state = state,
            trackId = trackId,
        )
    }
}

// 切换器用固定宽度与颜色过渡，不加底衬
// agents see: .agents/memories/codes/ui-PlayerScreen.md#播放页的两个视图与偏移面板
/**
 * 播放页分页切换器。
 *
 * 不加底衬：各标签占固定宽度，选中项只改变颜色并显示一条短横线，
 * 不会出现背景色块，切换时也不会挤动相邻控件。
 */
@Composable
private fun TabSwitcher(
    currentPage: () -> PlayerPage,
    onSelect: (PlayerPage) -> Unit,
) {
    val current = currentPage()
    Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PlayerPage.entries.forEach { entry ->
            val selected = entry == current
            val contentColor by animateColorAsState(
                targetValue = if (selected) playerForeground() else playerForeground(0.55f),
                animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
                label = "tab-color",
            )
            val indicatorWidth by animateDpAsState(
                targetValue = if (selected) 16.dp else 0.dp,
                animationSpec = spring(
                    dampingRatio = FollowMotion.FAST_SPATIAL_DAMPING,
                    stiffness = FollowMotion.FAST_SPATIAL_STIFFNESS,
                ),
                label = "tab-indicator",
            )

            Column(
                modifier = Modifier
                    .width(52.dp)
                    .clip(RoundedCornerShape(FollowRadius.medium))
                    .selectable(
                        selected = selected,
                        onClick = { onSelect(entry) },
                        role = Role.Tab,
                    )
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                )
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .width(indicatorWidth)
                        .height(2.dp)
                        .clip(CapsuleShape)
                        .background(playerForeground()),
                )
            }
        }
    }
}

@Composable
private fun LyricPlaceholder(
    loadState: LyricLoadState,
    onSearch: () -> Unit,
    onReload: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        when (loadState) {
            is LyricLoadState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.dp,
                    color = playerForeground(0.8f),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "正在匹配歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = playerForeground(0.7f),
                )
            }

            is LyricLoadState.Failure -> {
                Text(
                    text = loadState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = playerForeground(0.75f),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButtonWhite("重新匹配", onReload)
                    TextButtonWhite("手动搜索", onSearch)
                }
            }

            else -> {
                Text(
                    text = "没有歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = playerForeground(0.7f),
                )
                Spacer(Modifier.height(10.dp))
                TextButtonWhite("手动搜索", onSearch)
            }
        }
    }
}

@Composable
private fun TextButtonWhite(text: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) {
        Text(text, color = playerForeground(), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PlayerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    state: FollowAppState,
    trackId: String?,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        val hasTrack = trackId != null
        MenuItem(
            icon = Icons.Rounded.LibraryMusic,
            label = "搜索并更换歌词",
            onClick = {
                onDismiss()
                state.openLyricSearch()
            },
        )
        MenuItem(
            icon = Icons.Rounded.Timer,
            label = "歌词偏移…",
            enabled = hasTrack,
            onClick = {
                onDismiss()
                state.openLyricOffsetPanel()
            },
        )
        MenuItem(
            icon = Icons.Rounded.Edit,
            label = "编辑歌曲信息",
            enabled = hasTrack,
            onClick = {
                trackId?.let { state.trackById(it) }?.let { state.openEditTrack(it) }
                onDismiss()
            },
        )
        MenuItem(
            icon = Icons.Rounded.TravelExplore,
            label = "匹配元数据",
            enabled = hasTrack,
            onClick = {
                trackId?.let { state.trackById(it) }?.let { state.openMatch(it) }
                onDismiss()
            },
        )
        MenuItem(
            icon = Icons.Rounded.PlaylistAdd,
            label = "加入歌单",
            enabled = hasTrack,
            onClick = {
                trackId?.let { state.trackById(it) }?.let { state.openPlaylistPicker(it) }
                onDismiss()
            },
        )
    }
}

/** 菜单项统一为图标加文案，保持菜单项样式一致。 */
@Composable
private fun MenuItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
        },
        enabled = enabled,
        onClick = onClick,
    )
}

/** 歌词偏移的显示格式：正数带加号，同时给出秒与毫秒，便于对照歌词源。 */
internal fun formatOffsetLabel(offsetMs: Long): String {
    if (offsetMs == 0L) return "0 ms"
    val sign = if (offsetMs > 0) "+" else "−"
    val absolute = kotlin.math.abs(offsetMs)
    val seconds = absolute / 1000.0
    return "$sign${formatSeconds(seconds)} 秒（$sign$absolute ms）"
}

private fun formatSeconds(seconds: Double): String {
    val rounded = kotlin.math.round(seconds * 100.0) / 100.0
    val whole = rounded.toInt()
    val fraction = ((rounded - whole) * 100).toInt()
    return if (fraction == 0) "$whole" else "$whole.${fraction.toString().padStart(2, '0')}"
}

/** 歌词行数，空歌词按 0 行计。 */
internal fun lyricLineCount(lines: List<LyricLine>?): Int = lines?.size ?: 0

/** 展开动画收尾后等多久再预组合歌词页，避免首次组合的耗时紧贴最后一帧。 */
private const val LyricsPrewarmDelayMs = 700L

/** 卡片页把手回弹吸附的速度阈值：低于此速度按拖动比例决定吸附到封面页或卡片页。 */
private const val CoverPageSettleVelocityPxPerSec = 450f

/** 卡片页下滑返回封面的拖动增益：手指少滑一段即可把卡片页拉回封面。 */
private const val CoverReturnDragGain = 1.35f

/** 卡片页距封面剩余不足该比例时，提前吸附并把手势交给收起进度。 */
private const val CoverReturnHandoffFraction = 0.15f

/** 卡片页提前吸附回封面的时长，避免交接时出现明显等待。 */
private const val CoverReturnSnapMs = 90

/** 松手时卡片页已下拉超过该比例即吸附回封面页。 */
private const val CoverReturnSettleFraction = 0.32f
