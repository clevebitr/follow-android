package dev.follow.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.ImageThumbSmall
import dev.follow.music.core.LyricLine
import dev.follow.music.core.imageUrlFor
import dev.follow.music.core.Track
import dev.follow.music.core.formatClock
import dev.follow.music.core.formatDate
import dev.follow.music.core.formatListenDuration
import dev.follow.music.player.Playback
import dev.follow.music.player.RepeatMode
import dev.follow.music.ui.components.ClickableArtistNames
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.MetricCell
import dev.follow.music.ui.components.MetricRow
import dev.follow.music.ui.components.PlaybackSlider
import dev.follow.music.ui.components.PositionText
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.state.ArtistProfileState
import dev.follow.music.ui.state.QueuePanel
import dev.follow.music.ui.theme.FollowBackdrop
import dev.follow.music.ui.lyrics.AppleMusicLyrics
import dev.follow.music.ui.lyrics.LyricLayout
import dev.follow.music.ui.lyrics.LyricStyle
import dev.follow.music.ui.lyrics.measureLyricLayoutOffMain
import dev.follow.music.ui.lyrics.rememberLyricFontFamily
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.LyricLoadState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 播放页的前景色。
 *
 * 播放页压在背景遮罩上，没有外层 Surface 提供内容色：文字与图标统一取 onSurface，
 * 浅色与深色主题各自成立，不再固定使用白色。
 */
@Composable
private fun playerForeground(alpha: Float = 1f): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)

/** 播放页的三个视图：封面、歌词、统计。页面顺序即左右滑动的顺序。 */
private enum class PlayerTab(val label: String) {
    Cover("封面"),
    Lyrics("歌词"),
    Stats("统计"),
}

/** 切歌时用于文字淡入淡出的曲目展示快照；不含收听统计，避免 10s 保存到文件触发过渡。 */
// 切歌过渡只跟随曲目展示字段，不跟统计保存到文件
// agents see: .agents/memories/codes/ui-PlayerScreen.md#切歌时封面与曲名的过渡
@Immutable
private data class PlayerTrackInfo(
    val id: String?,
    val title: String,
    val artist: String,
    val artists: List<String>,
    val album: String,
)

/** 播放页展示与歌词排版需要的曲目快照：统计字段变化不会替换它。 */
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

/** 封面切换的稳定目标：只跟曲目 id 与封面地址变化。 */
@Immutable
private data class PlayerCoverKey(val id: String?, val coverUrl: String?)

private fun playerCoverTransition(): ContentTransform {
    val enter = fadeIn(
        animationSpec = tween(durationMillis = 280, delayMillis = 40, easing = FastOutSlowInEasing),
    ) + scaleIn(
        initialScale = 0.94f,
        animationSpec = spring(
            dampingRatio = FollowMotion.DEFAULT_SPATIAL_DAMPING,
            stiffness = FollowMotion.DEFAULT_SPATIAL_STIFFNESS,
        ),
    )
    val exit = fadeOut(
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
    )
    return enter togetherWith exit
}

private fun playerTextTransition(): ContentTransform {
    val enter = fadeIn(
        animationSpec = tween(durationMillis = 240, delayMillis = 60, easing = FastOutSlowInEasing),
    )
    val exit = fadeOut(
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
    )
    return enter togetherWith exit
}

/**
 * 播放页：封面、歌词、统计三页横向分页。
 *
 * 进入默认停在封面页，左上角始终是收起按钮；背景分两档：
 * 静态档用封面自身放大模糊再加主题色遮罩，流体档改用封面色相驱动的色场。
 * 页面只订阅播放事件，不订阅进度：进度由歌词与进度条各自在叶子节点读取。
 */
@Composable
fun PlayerScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
    onCoverBoundsChanged: (Rect) -> Unit = {},
    onPageChanged: (Int) -> Unit = {},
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
    requestedPage: Int? = null,
    /** 展开/收起过渡期间暂停控制面板的星尘律动，等过渡结束后再开始重绘。 */
    pauseRhythm: () -> Boolean = { false },
    /** 过渡期间暂停进度条订阅：每次进度刷新都会让滑块重组并触发语义检查。 */
    progressEnabled: () -> Boolean = { true },
    /** 展开过渡结束后才允许在幕后预组合歌词页，避免一次性开销落到展开动画的帧上。 */
    lyricsPrewarmSettled: () -> Boolean = { false },
    onDismissDragStart: () -> Unit = {},
    onDismissDragChange: (Float) -> Unit = {},
    onDismissDragEnd: (Float) -> Unit = {},
    onDismissDragCancel: () -> Unit = {},
) {
    val playback by state.playback.collectAsState()
    // 曲目展示快照按需重算：播放次数、收听时长等统计保存到文件不触发整页重组。
    val trackView by remember(state, playback.trackId) {
        derivedStateOf { playerTrackViewOf(state.displayedTrack(state.playback.value.trackId)) }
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

    // 拖动进度状态用容器对象持有，不在本层读值：拖动过程中只重组滑块叶子。
    val scrubbingState = remember { mutableStateOf(false) }
    val scrubFractionState = remember { mutableFloatStateOf(0f) }
    val coverAtTopState = remember { mutableStateOf(true) }
    val pagerState = rememberPagerState(
        initialPage = PlayerTab.Cover.ordinal,
        pageCount = { PlayerTab.entries.size },
    )
    val visitedPages = remember {
        List(PlayerTab.entries.size) { mutableStateOf(it == PlayerTab.Cover.ordinal) }
    }
    val scope = rememberCoroutineScope()
    val latestOnPageChanged = rememberUpdatedState(onPageChanged)

    // 每次重新进入都回到封面页；收起动画期间旧页仍保留，不必等它销毁才复位。
    LaunchedEffect(pagerState, state) {
        snapshotFlow { state.screen is Screen.Player }.collect { isPlayer ->
            if (isPlayer && pagerState.currentPage != PlayerTab.Cover.ordinal) {
                pagerState.scrollToPage(PlayerTab.Cover.ordinal)
            }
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
            latestOnPageChanged.value(page)
        }
    }
    LaunchedEffect(requestedPage) {
        val target = requestedPage ?: return@LaunchedEffect
        if (target in visitedPages.indices) visitedPages[target].value = true
        if (pagerState.currentPage != target) {
            // 收起时从统计页切到歌词页：直接瞬跳，不播翻页动画，
            // 否则统计页会在歌词页收起的过程中残留在旁边。
            pagerState.scrollToPage(target)
        }
    }

    val window = LocalWindowSize.current
    val durationMs = playback.durationMs
    val lyricOffset = trackView.lyricOffsetMs
    val latestDismissStart = rememberUpdatedState(onDismissDragStart)
    val latestDismissChange = rememberUpdatedState(onDismissDragChange)
    val latestDismissEnd = rememberUpdatedState(onDismissDragEnd)
    val latestDismissCancel = rememberUpdatedState(onDismissDragCancel)
    val density = LocalDensity.current
    // 歌词排版与内置字体的首次解包都提前放到后台：进入歌词页时只取现成结果，
    // 主线程不再为整份歌词做测量。宽度换算与歌词页的可用内容宽度一致。
    // 首屏歌词后台预热并幕后组合
    // agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#首屏歌词的预热与幕后组合
    val lyricFontFamily = rememberLyricFontFamily()
    val lyricStyle = remember(lyricFontFamily) {
        LyricStyle.Default.copy(fontFamily = lyricFontFamily)
    }
    val lyricLines = state.lyrics?.lines.orEmpty()
    val lyricViewportWidthPx = remember(window, density) {
        val contentWidth = minOf(window.width - 48.dp, window.playerMaxWidth).coerceAtLeast(0.dp)
        with(density) { contentWidth.roundToPx() }.coerceAtLeast(1)
    }
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val localeList = LocalLocaleList.current
    val layoutDirection = LocalLayoutDirection.current
    val premeasuredLyricLayout = remember { mutableStateOf<LyricLayout?>(null) }
    LaunchedEffect(
        lyricLines,
        lyricViewportWidthPx,
        lyricStyle,
        density,
        fontFamilyResolver,
        localeList,
        layoutDirection,
    ) {
        premeasuredLyricLayout.value = null
        if (lyricLines.isEmpty()) return@LaunchedEffect
        val measured = withContext(Dispatchers.Default) {
            measureLyricLayoutOffMain(
                fontFamilyResolver = fontFamilyResolver,
                localeList = localeList,
                lines = lyricLines,
                widthPx = lyricViewportWidthPx,
                density = density,
                layoutDirection = layoutDirection,
                style = lyricStyle,
            )
        }
        premeasuredLyricLayout.value = measured
    }
    // 排版在后台备好后，等展开过渡收尾再把歌词页在幕后组合出来：
    // 首次进入歌词页时只剩翻页位移，不再临时组合整页歌词行。
    LaunchedEffect(pagerState) {
        snapshotFlow { premeasuredLyricLayout.value != null && lyricsPrewarmSettled() }
            .distinctUntilChanged()
            .collect { ready ->
                if (ready) visitedPages[PlayerTab.Lyrics.ordinal].value = true
            }
    }
    val topDismissZonePx = WindowInsets.statusBars.getTop(density) + with(density) { 64.dp.toPx() }
    var playerRootTopPx by remember { mutableFloatStateOf(0f) }
    val lyricsAnchorState = remember { mutableFloatStateOf(0f) }
    var lyricsAnchorPx by lyricsAnchorState
    var pagerTopInPlayerPx by remember { mutableFloatStateOf(0f) }
    var pagerHeightPx by remember { mutableFloatStateOf(0f) }
    var panelHeightPx by remember { mutableFloatStateOf(0f) }
    // 歌词页的回调与排版读取器保持稳定引用：播放状态刷新导致播放页重组时，
    // 已经预组合好的歌词页可以整棵跳过，不重新组合几十行歌词。
    val premeasuredLayoutProvider: () -> LyricLayout? = remember {
        { premeasuredLyricLayout.value }
    }
    val lyricsAnchorSink: (Float) -> Unit = remember {
        { anchor ->
            if (anchor != lyricsAnchorState.floatValue) lyricsAnchorState.floatValue = anchor
        }
    }
    val lyricsPositionProvider: () -> Long = remember(durationMs, lyricOffset) {
        {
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

    // 封面页整页可下滑收起，其他页只认顶部区域，避免与歌词拖动和列表滚动冲突。
    val dismissModifier = Modifier.pointerInput(pagerState, topDismissZonePx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val currentTab = PlayerTab.entries[pagerState.currentPage]
            val allowed = when (currentTab) {
                PlayerTab.Cover -> coverAtTopState.value || down.position.y <= topDismissZonePx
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

    // 播放页没有外层 Surface 提供内容色，图标统一取 onSurface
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
            // 背景单独成层，过渡时只让背景透明度随容器进度变化，不影响上层文字与歌词。
            FollowBackdrop(
                style = state.appearance.backdrop,
                coverUrl = trackView.coverUrl ?: playback.coverUrl,
                paused = pauseRhythm,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropAlpha().coerceIn(0f, 1f) },
            ) {}

            // 播放页各块都在这一列里限宽居中：手机宽度下上限大于可用宽度，等于没加。
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = window.contentMaxWidth)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        // 固定顶栏高度：字体加载与元素显隐都不会推动下方封面页的目标位置。
                        .height(56.dp)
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
                        currentPage = { PlayerTab.entries[pagerState.currentPage] },
                        onSelect = { target ->
                            visitedPages[target.ordinal].value = true
                            scope.launch { pagerState.animateScrollToPage(target.ordinal) }
                        },
                    )

                    Spacer(Modifier.weight(1f))

                    PlayerTopMenu(state = state, trackId = trackView.id)
                }

                // 外层不加图层变换：位置读数不受缩放/平移反馈影响，避免手拖时抖动。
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
                    beyondViewportPageCount = PlayerTab.entries.lastIndex,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // 缩放居中只属于歌词页：封面页的共享封面变形依赖未变换的封面矩形。
                            val centered = if (pagerState.currentPage == PlayerTab.Lyrics.ordinal) {
                                lyricsCenterProgress().coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            if (centered > 0f && pagerHeightPx > 0f) {
                                val scaleTarget = lyricsScaleProvider().coerceIn(0f, 1f)
                                val scaleValue = 1f - (1f - scaleTarget) * centered
                                // 歌词页顶部与 pager 顶部对齐，当前行中心就是本地锚点。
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
                    val tab = PlayerTab.entries[page]
                    PlayerPageHost(pagerState = pagerState, tab = tab, visitedPages = visitedPages) { activeProvider ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            when (tab) {
                                PlayerTab.Cover -> CoverPanel(
                                    state = state,
                                    trackInfo = trackInfo,
                                    coverKey = coverKey,
                                    maxWidth = window.playerMaxWidth,
                                    hideCover = hideCover,
                                    detailsAlpha = coverDetailsAlpha,
                                    onCoverBoundsChanged = onCoverBoundsChanged,
                                    onCoverAtTopChanged = { atTop ->
                                        if (atTop != coverAtTopState.value) coverAtTopState.value = atTop
                                    },
                                )

                                PlayerTab.Lyrics -> {
                                    val lyrics = state.lyrics
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = window.playerMaxWidth)
                                            .fillMaxSize()
                                            // 上下边缘做 alpha 渐隐：用离屏合成把内容擦到透明，
                                            // 而不是盖一层背景色——盖色在亮色封面上会变成一道深色方框。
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
                                                        // 退出时把歌词裁剪到当前句附近的窄视口，避免缩到胶囊后看到相邻句。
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
                                        AppleMusicLyrics(
                                            lines = lyrics?.lines.orEmpty(),
                                            position = lyricsPositionProvider,
                                            isPlaying = playback.isPlaying && !scrubbingState.value,
                                            paused = !playback.isPlaying,
                                            onActiveAnchorChanged = lyricsAnchorSink,
                                            instantEntry = instantLyricsEntry,
                                            onSeek = lyricsSeekHandler,
                                            style = lyricStyle,
                                            litColor = playerForeground(),
                                            baseColor = playerForeground(),
                                            // 曲目与偏移共同决定时间轴规则，任一变化都要重新锚定插值时钟。
                                            positionKey = lyricsPositionKey,
                                            activeProvider = activeProvider,
                                            premeasuredLayout = premeasuredLayoutProvider,
                                            emptyContent = lyricsEmptyContent,
                                        )
                                    }
                                }

                                PlayerTab.Stats -> StatsInfoPanel(
                                    state = state,
                                    trackId = trackView.id,
                                    maxWidth = window.playerMaxWidth,
                                    activeProvider = activeProvider,
                                )
                            }
                        }
                    }
                }
                }

                playback.error?.let { message ->
                    PlaybackErrorBanner(
                        message = message,
                        onRetry = trackView.id?.let { trackId ->
                            {
                                state.trackById(trackId)?.let { current ->
                                    state.play(current, restart = true)
                                }
                            }
                        },
                        modifier = Modifier.widthIn(max = window.playerMaxWidth),
                    )
                }

                Box(
                    modifier = Modifier
                        .widthIn(max = window.playerMaxWidth)
                        .fillMaxWidth()
                        // 面板滑入只改图层位移：用 offset 逐帧改布局位置会让语义树边界持续变动，
                        // 开着无障碍服务时每帧的语义更新被节流成 10ms 级主线程卡顿。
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
                    Controls(
                        modifier = Modifier.fillMaxWidth(),
                        trackInfo = trackInfo,
                        isPlaying = playback.isPlaying,
                        isBuffering = playback.isBuffering,
                        durationMs = durationMs,
                        shuffle = playback.shuffle,
                        repeatMode = playback.repeatMode,
                        scrubbingState = scrubbingState,
                        scrubFractionState = scrubFractionState,
                        onScrub = { fraction ->
                            scrubbingState.value = true
                            scrubFractionState.value = fraction
                        },
                        onScrubFinished = {
                            scrubbingState.value = false
                            Playback.controller.seekTo((durationMs * scrubFractionState.value).toLong())
                        },
                        onOpenQueue = { state.openQueuePanel(QueuePanel.Sheet) },
                        rhythmEnabled = {
                            state.appearance.panelRhythmEnabled && !pauseRhythm()
                        },
                        rhythmIntensity = state.appearance.panelRhythmStrength,
                        progressEnabled = progressEnabled,
                    )
                }
            }
        }
    }
}

/** 播放失败的提示条：把错误原文放到界面上，而不是只写进日志。 */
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
 * 分页页面的懒添加与可见性隔离。
 *
 * 首次访问前只占位不组合内容，访问过后随分页常驻；
 * 可见性用轻量 provider 下传，翻页只触发读取它的叶子而不是整页。
 */
@Composable
private fun PlayerPageHost(
    pagerState: PagerState,
    tab: PlayerTab,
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

// 两个视图放分页里，切换器用固定宽度与颜色过渡，不加底衬
// agents see: .agents/memories/codes/ui-PlayerScreen.md#播放页的两个视图与偏移面板
/**
 * 歌词 / 信息的切换。
 *
 * 不加底衬：两个标签占固定宽度，选中项只换颜色并长出一条短横线，
 * 既不会因为背景色块显得重，也不会在切换时挤动相邻控件。
 */
@Composable
private fun TabSwitcher(
    currentPage: () -> PlayerTab,
    onSelect: (PlayerTab) -> Unit,
) {
    val current = currentPage()
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        PlayerTab.entries.forEach { entry ->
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
                    .clickable { onSelect(entry) }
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

// 封面页与统计页分工：封面页只放展示信息，曲目卡片、艺人与收听统计放到统计页
// agents see: .agents/memories/codes/ui-PlayerScreen.md#信息视图的跳转与排版
/**
 * 封面页：大封面、歌名、艺人与专辑入口。
 */
@Composable
private fun CoverPanel(
    state: FollowAppState,
    trackInfo: PlayerTrackInfo,
    coverKey: PlayerCoverKey,
    maxWidth: Dp,
    hideCover: () -> Boolean,
    detailsAlpha: () -> Float,
    onCoverBoundsChanged: (Rect) -> Unit,
    onCoverAtTopChanged: (Boolean) -> Unit,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.value == 0 }
            .distinctUntilChanged()
            .collect { atTop -> onCoverAtTopChanged(atTop) }
    }
    Column(
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxSize()
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))

        // 封面按比例取宽，但给一个绝对上限：宽屏上封面不该跟着列宽长成半屏。
        Box(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth(0.82f)
                .aspectRatio(1f)
                .onGloballyPositioned { coordinates ->
                    onCoverBoundsChanged(coordinates.boundsInRoot())
                }
                // 封面共享变形期间隐藏本页封面，由动画层的封面替代；布局与测量保持不变。
                .graphicsLayer { alpha = if (hideCover()) 0f else 1f },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = coverKey,
                transitionSpec = { playerCoverTransition().using(SizeTransform(clip = false)) },
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
                label = "player-cover-change",
            ) { shown ->
                CoverArt(
                    url = shown.coverUrl,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = FollowRadius.largeIncreased,
                    // 封面页的封面是大图，取原图而不是缩略图。
                    thumbnailSizePx = null,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // 收起时封面页只留封面作为缩放主体：文字随详情透明度退场，不被缩小中的容器带着走。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val alpha = detailsAlpha().coerceIn(0f, 1f)
                    this.alpha = alpha
                    translationY = (1f - alpha) * 8.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = trackInfo,
                transitionSpec = { playerTextTransition().using(SizeTransform(clip = false)) },
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
                label = "player-cover-track-info",
            ) { shown ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = shown.title.ifBlank { "未在播放" },
                        style = FollowTypeEmphasized.headlineSmall,
                        color = playerForeground(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    val trackArtists = shown.artists.map { ArtistRef(name = it) }
                    if (trackArtists.isNotEmpty()) {
                        ClickableArtistNames(
                            artists = trackArtists,
                            onSelect = { artist -> state.openArtist(artist.name, artist.id) },
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.titleSmall,
                            color = playerForeground(0.8f),
                            separatorColor = playerForeground(0.55f),
                            horizontalArrangement = Arrangement.Center,
                        )
                    }

                    if (shown.album.isNotBlank()) {
                        val albumName = shown.album
                        val primaryArtist = shown.artists.firstOrNull().orEmpty()
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(FollowRadius.medium))
                                .clickable { state.openAlbum(null, albumName, primaryArtist) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = albumName,
                                style = MaterialTheme.typography.bodySmall,
                                color = playerForeground(0.66f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "查看专辑",
                                tint = playerForeground(0.55f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(28.dp))
    }
}

/**
 * 统计页：曲目信息、艺人资料与收听统计。
 *
 * 编辑信息、匹配元数据与歌词偏移都收在右上角的菜单里，这里只读不改；
 * 各块用 [InfoCard] 承载，与趋势页、统计页共用同一种卡片容器。
 */
@Composable
private fun StatsInfoPanel(
    state: FollowAppState,
    trackId: String?,
    maxWidth: Dp,
    activeProvider: () -> Boolean,
) {
    // 统计页自身订阅曲库统计：只有真正可见时统计更新才重组这一页。
    val track = state.trackById(trackId)
    val cardColors = playerForeground(0.10f)
    val cardBorder = BorderStroke(1.dp, playerForeground(0.14f))
    val trackArtists = track?.artists.orEmpty().map { ArtistRef(name = it) }
    // 歌手资料按单个人检索：整串「A/B/C」在两家接口里都查不到。
    val primaryArtist = track?.artists?.firstOrNull().orEmpty()
    ArtistProfileLoader(primaryArtist, activeProvider) { state.loadArtistProfile(primaryArtist) }

    Column(
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))

        InfoCard(
            title = "曲目信息",
            containerColor = cardColors,
            contentColor = playerForeground(),
            border = cardBorder,
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoPair(
                    label = "时长",
                    value = formatDuration(track?.durationMs ?: 0L),
                    modifier = Modifier.weight(1f),
                )
                InfoPair(
                    label = "曲目编号",
                    value = track?.bvid ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoPair(
                    label = "歌词来源",
                    value = state.lyrics?.sourceLabel?.ifBlank { "—" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                InfoPair(
                    label = "元数据来源",
                    value = track?.metadataSource ?: "哔哩哔哩",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            InfoPair(
                label = "歌词偏移",
                value = formatOffsetLabel(track?.lyricOffsetMs ?: 0L),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(12.dp))

        InfoCard(
            title = "艺人",
            containerColor = cardColors,
            contentColor = playerForeground(),
            border = cardBorder,
        ) {
            ArtistSummary(
                artist = primaryArtist,
                source = track?.metadataSource,
                profileState = state.artistProfile,
                allArtists = trackArtists,
                onOpenArtist = { artist -> state.openArtist(artist.name, artist.id) },
                onOpenAllArtists = { state.openArtistPicker(trackArtists) },
            )
        }

        Spacer(Modifier.height(12.dp))

        InfoCard(
            title = "收听统计",
            containerColor = cardColors,
            contentColor = playerForeground(),
            border = cardBorder,
        ) {
            val firstPlayedAt = track?.firstPlayedAtMs ?: 0L
            MetricCell(
                value = if (firstPlayedAt > 0L) formatDate(firstPlayedAt) else "—",
                label = if (firstPlayedAt > 0L) {
                    "首次收听 · ${formatClock(firstPlayedAt)}"
                } else {
                    "还没有播放记录"
                },
                valueColor = playerForeground(),
                labelColor = playerForeground(0.62f),
            )

            Spacer(Modifier.height(14.dp))

            MetricRow {
                MetricCell(
                    value = formatListenDuration(track?.listenedMs ?: 0L),
                    label = "累计收听",
                    modifier = Modifier.weight(1f),
                    valueColor = playerForeground(),
                    labelColor = playerForeground(0.62f),
                )
                MetricCell(
                    value = "${track?.playCount ?: 0} 遍",
                    label = "播放次数",
                    modifier = Modifier.weight(1f),
                    valueColor = playerForeground(),
                    labelColor = playerForeground(0.62f),
                )
            }
        }

        Spacer(Modifier.height(28.dp))
    }
}

/** 统计页首次可见时才拉取歌手资料，切走期间不把请求带在后台。 */
@Composable
private fun ArtistProfileLoader(
    artist: String,
    activeProvider: () -> Boolean,
    load: () -> Unit,
) {
    val active = activeProvider()
    LaunchedEffect(artist, active) {
        if (active && artist.isNotBlank()) load()
    }
}

/** 信息视图里的一个字段：小字标签在上、数值在下，两列并排时不会互相挤压。 */
@Composable
private fun InfoPair(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(end = 8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = playerForeground(0.5f),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = playerForeground(0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 艺人卡片：头像、名称、别名、简介与作品数。
 *
 * 头像与简介来自网易云的歌手接口，取不到时改用 QQ 音乐的头像，
 * 都取不到才退回首字占位。演出一类数据没有可信来源，因此卡片不写这类占位文案。
 */
@Composable
private fun ArtistSummary(
    artist: String?,
    source: String?,
    profileState: ArtistProfileState,
    allArtists: List<ArtistRef>,
    onOpenArtist: (ArtistRef) -> Unit,
    onOpenAllArtists: () -> Unit,
) {
    val name = artist?.takeIf { it.isNotBlank() }
    val profile = profileState.profile?.takeIf { profileState.artistName == artist }
    val avatarUrl = profile?.avatarUrl

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FollowRadius.medium))
            .clickable(onClick = onOpenAllArtists)
            .padding(vertical = 2.dp),
    ) {
        if (avatarUrl != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(playerForeground(0.12f)),
            ) {
                AsyncImage(
                    model = imageUrlFor(avatarUrl, ImageThumbSmall),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Surface(
                shape = CircleShape,
                color = playerForeground(0.16f),
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = name?.take(1) ?: "—",
                        style = FollowTypeEmphasized.titleMedium,
                        color = playerForeground(),
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile?.name ?: name ?: "未知艺人",
                style = FollowTypeEmphasized.titleSmall,
                color = playerForeground(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = profile?.alias?.takeIf { it.isNotBlank() }
                    ?: "来自${source ?: "哔哩哔哩"}",
                style = MaterialTheme.typography.labelSmall,
                color = playerForeground(0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "查看艺术家",
            tint = playerForeground(0.55f),
            modifier = Modifier.size(18.dp),
        )
    }

    if (allArtists.size > 1) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "全部艺人",
            style = MaterialTheme.typography.labelSmall,
            color = playerForeground(0.5f),
        )
        Spacer(Modifier.height(4.dp))
        ClickableArtistNames(
            artists = allArtists,
            onSelect = onOpenArtist,
            style = MaterialTheme.typography.bodyMedium,
            color = playerForeground(0.85f),
            separatorColor = playerForeground(0.5f),
        )
    }

    when {
        profileState.loading -> {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "正在获取歌手资料…",
                style = MaterialTheme.typography.bodySmall,
                color = playerForeground(0.6f),
            )
        }

        profile?.hasBrief == true -> {
            Spacer(Modifier.height(12.dp))
            Text(
                text = profile.brief,
                style = MaterialTheme.typography.bodySmall,
                color = playerForeground(0.82f),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        }

        profileState.failure != null -> {
            Spacer(Modifier.height(12.dp))
            Text(
                text = profileState.failure,
                style = MaterialTheme.typography.bodySmall,
                color = playerForeground(0.6f),
            )
        }
    }

    if (profile != null && (profile.albumCount > 0 || profile.musicCount > 0)) {
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (profile.albumCount > 0) {
                Text(
                    text = "${profile.albumCount} 张专辑",
                    style = MaterialTheme.typography.labelSmall,
                    color = playerForeground(0.6f),
                )
            }
            if (profile.musicCount > 0) {
                Text(
                    text = "${profile.musicCount} 首单曲",
                    style = MaterialTheme.typography.labelSmall,
                    color = playerForeground(0.6f),
                )
            }
        }
    }

}

/**
 * 底部控制区。
 *
 * 层级按 M3E：主播放键最大、前后曲次之、随机与循环退到最弱；
 * 进度条与两端时间合并成一行，避免出现两行零散的小字。
 */
@Composable
private fun PlayerPlaybackSlider(
    durationMs: Long,
    scrubbingState: MutableState<Boolean>,
    scrubFractionState: MutableState<Float>,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    progressEnabled: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    PlaybackSlider(
        durationMs = durationMs,
        scrubbing = scrubbingState.value,
        scrubFraction = scrubFractionState.value,
        onScrub = onScrub,
        onScrubFinished = onScrubFinished,
        modifier = modifier,
        progressEnabled = progressEnabled,
        activeColor = playerForeground(),
        inactiveColor = playerForeground(0.28f),
        thumbColor = playerForeground(),
    )
}

/** 律动背景的独立小组：过渡期间关闭后重新开启只重组这一小块。 */
@Composable
private fun PanelRhythm(
    isPlaying: Boolean,
    intensity: Float,
    maskShape: RoundedCornerShape,
    enabled: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled()) return
    ControlPanelStardustBackground(
        isPlaying = isPlaying,
        intensity = intensity,
        maskShape = maskShape,
        modifier = modifier,
    )
}

@Composable
private fun Controls(
    modifier: Modifier = Modifier,
    trackInfo: PlayerTrackInfo,
    isPlaying: Boolean,
    isBuffering: Boolean,
    durationMs: Long,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    scrubbingState: MutableState<Boolean>,
    scrubFractionState: MutableState<Float>,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onOpenQueue: () -> Unit,
    rhythmEnabled: () -> Boolean,
    rhythmIntensity: Float,
    progressEnabled: () -> Boolean,
) {
    val panelShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 26.dp, bottomEnd = 26.dp)
    val panelColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
    val panelBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val layoutDirection = LocalLayoutDirection.current
    // 面板不能用带圆角的形状裁剪：圆角裁剪会在星尘每次重绘时生成一张软件蒙版。
    // 底色与描边直接画圆角路径，星尘则在离屏层里用 DstIn 蒙版收边。
    // agents see: .agents/memories/codes/ui-ControlPanelStardust.md#圆角裁剪会生成软件蒙版
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .drawWithCache {
                val panelPath = Path().apply {
                    addOutline(panelShape.createOutline(size, layoutDirection, this@drawWithCache))
                }
                val borderStroke = Stroke(width = 1.dp.toPx())
                onDrawWithContent {
                    drawPath(panelPath, panelColor)
                    drawContent()
                    drawPath(panelPath, panelBorderColor, style = borderStroke)
                }
            },
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PanelRhythm(
                isPlaying = isPlaying,
                intensity = rhythmIntensity,
                maskShape = panelShape,
                enabled = rhythmEnabled,
                modifier = Modifier.matchParentSize(),
            )
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    targetState = trackInfo,
                    transitionSpec = { playerTextTransition().using(SizeTransform(clip = false)) },
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                    label = "player-controls-track-info",
                ) { shown ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = shown.title.ifBlank { "未在播放" },
                            style = FollowTypeEmphasized.titleLarge,
                            color = playerForeground(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = shown.artist.ifBlank { "从链接导入开始" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = playerForeground(0.66f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 队列入口：与胶囊上的按钮打开同一个面板，只是这里用整屏面板。
                IconButton(onClick = onOpenQueue, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = "播放队列",
                        modifier = Modifier.size(22.dp),
                        tint = playerForeground(0.8f),
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PositionText(
                    color = playerForeground(0.7f),
                    modifier = Modifier.width(40.dp),
                    textAlign = TextAlign.End,
                )

                PlayerPlaybackSlider(
                    durationMs = durationMs,
                    scrubbingState = scrubbingState,
                    scrubFractionState = scrubFractionState,
                    onScrub = onScrub,
                    onScrubFinished = onScrubFinished,
                    progressEnabled = progressEnabled,
                    modifier = Modifier.weight(1f),
                )

                Text(
                    text = formatDuration(durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = playerForeground(0.7f),
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(40.dp),
                )
            }

            Spacer(Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = { Playback.controller.setShuffle(!shuffle) },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "随机",
                        modifier = Modifier.size(20.dp),
                        tint = if (shuffle) playerForeground() else playerForeground(0.55f),
                    )
                }

                IconButton(
                    onClick = { Playback.controller.previous() },
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "上一首",
                        modifier = Modifier.size(32.dp),
                        tint = playerForeground(),
                    )
                }

                FilledIconButton(
                    onClick = { Playback.controller.togglePlayPause() },
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = playerForeground(),
                        contentColor = MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.surface,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "暂停" else "播放",
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                IconButton(
                    onClick = { Playback.controller.next() },
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "下一首",
                        modifier = Modifier.size(32.dp),
                        tint = playerForeground(),
                    )
                }

                IconButton(
                    onClick = { Playback.controller.cycleRepeatMode() },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = if (repeatMode == RepeatMode.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "循环",
                        modifier = Modifier.size(20.dp),
                        tint = if (repeatMode == RepeatMode.Off) {
                            playerForeground(0.55f)
                        } else {
                            playerForeground()
                        },
                    )
                }
            }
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

/** 菜单项统一成「图标 + 文案」，避免菜单里有的带图标有的不带。 */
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

/** 偏移量的统一写法：正数补加号，毫秒与秒各给一次，便于对照歌词源。 */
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

/** 歌词行数，空歌词按 0 行计；供提示文案判断是否已有歌词。 */
internal fun lyricLineCount(lines: List<LyricLine>?): Int = lines?.size ?: 0
