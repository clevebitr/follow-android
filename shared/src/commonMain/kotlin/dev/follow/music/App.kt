package dev.follow.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.follow.music.core.AppLog
import dev.follow.music.core.QueueMode
import dev.follow.music.core.continueListeningTrack
import dev.follow.music.core.playableOnly
import dev.follow.music.core.playlistCoverOf
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.player.Playback
import dev.follow.music.ui.artist.AlbumDetailScreen
import dev.follow.music.ui.artist.ArtistDetailScreen
import dev.follow.music.ui.components.ExpandCoverMorph
import dev.follow.music.ui.components.ExpandMorphLayer
import dev.follow.music.ui.components.ExpandOrigins
import dev.follow.music.ui.components.ExpandSource
import dev.follow.music.ui.components.FloatingNavBar
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.components.FollowSheetTopShape
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalExpandOrigins
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.MediaActionSheet
import dev.follow.music.ui.components.MediaSheetAction
import dev.follow.music.ui.components.MiniQueueMaxRows
import dev.follow.music.ui.components.NoticeBar
import dev.follow.music.ui.components.PlayerCoverMorph
import dev.follow.music.ui.components.ProgressRevealEasing
import dev.follow.music.ui.components.ProgressRevealMs
import dev.follow.music.ui.components.QueueList
import dev.follow.music.ui.components.SheetColumn
import dev.follow.music.ui.components.SheetQueueMaxRows
import dev.follow.music.ui.components.expandMorphSourceAlpha
import dev.follow.music.ui.components.tabIndexOf
import dev.follow.music.ui.floating.FloatingLyricsStyleScreen
import dev.follow.music.ui.library.ImportMusicSheet
import dev.follow.music.ui.library.IncomingPushSheet
import dev.follow.music.ui.library.PushPanelSheet
import dev.follow.music.ui.library.LibraryScreen
import dev.follow.music.ui.library.PlaylistDetailScreen
import dev.follow.music.ui.library.PlaylistExportSheet
import dev.follow.music.ui.library.PlaylistNameDialog
import dev.follow.music.ui.lyrics.LyricLayout
import dev.follow.music.ui.lyrics.LyricStyle
import dev.follow.music.ui.lyrics.LyricsMinScale
import dev.follow.music.ui.lyrics.currentLyricMainLineIndex
import dev.follow.music.ui.lyrics.measureLyricLayoutOffMain
import dev.follow.music.ui.lyrics.rememberLyricFontFamily
import dev.follow.music.ui.onboarding.OnboardingScreen
import dev.follow.music.ui.platform.PlatformBackHandler
import dev.follow.music.ui.player.CoverFrontPage
import dev.follow.music.ui.player.LyricOffsetSheet
import dev.follow.music.ui.player.LyricSearchSheet
import dev.follow.music.ui.player.MetadataMatchSheet
import dev.follow.music.ui.player.PlayerExpandTransition
import dev.follow.music.ui.player.PlayerPage
import dev.follow.music.ui.player.PlayerScreen
import dev.follow.music.ui.player.PlayerViewportTransform
import dev.follow.music.ui.player.PlaylistPickerSheet
import dev.follow.music.ui.player.rememberCoverPagerState
import dev.follow.music.ui.player.TrackEditDialog
import dev.follow.music.ui.link.LanLinkAnchor
import dev.follow.music.ui.link.LanLinkIslandHost
import dev.follow.music.ui.link.LocalLanLinkAnchor
import dev.follow.music.ui.link.LocalLinkCapsuleActive
import dev.follow.music.ui.link.LinkPairDialog
import dev.follow.music.ui.settings.SettingsScreen
import dev.follow.music.ui.state.AppState
import dev.follow.music.ui.state.DetailPage
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.QueuePanel
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.state.back
import dev.follow.music.ui.state.closeEditTrack
import dev.follow.music.ui.state.closeLinkPanel
import dev.follow.music.ui.state.closeLyricOffsetPanel
import dev.follow.music.ui.state.closeLyricSearch
import dev.follow.music.ui.state.closeMatch
import dev.follow.music.ui.state.closePlaylistDialog
import dev.follow.music.ui.state.closeQueuePanel
import dev.follow.music.ui.state.commitQueueOrder
import dev.follow.music.ui.state.dislikeRadioTrack
import dev.follow.music.ui.state.dismissArtistPicker
import dev.follow.music.ui.state.dismissImportSheet
import dev.follow.music.ui.state.finishOnboarding
import dev.follow.music.ui.state.hideFromQueue
import dev.follow.music.ui.state.importSharedPlaylist
import dev.follow.music.ui.state.leavePlayer
import dev.follow.music.ui.state.loadLyrics
import dev.follow.music.ui.state.moveQueueItem
import dev.follow.music.ui.state.navigateTo
import dev.follow.music.ui.state.openQueuePanel
import dev.follow.music.ui.state.pickArtist
import dev.follow.music.ui.state.play
import dev.follow.music.ui.state.playlistById
import dev.follow.music.ui.state.refreshStorage
import dev.follow.music.ui.state.regenerateQueue
import dev.follow.music.ui.state.restoreQueue
import dev.follow.music.ui.state.savePlaylistName
import dev.follow.music.ui.state.setQueueMode
import dev.follow.music.ui.state.submitInput
import dev.follow.music.ui.state.upcomingQueue
import dev.follow.music.ui.state.updatePlaylistDescription
import dev.follow.music.ui.state.updatePlaylistName
import dev.follow.music.ui.stats.StatsWall
import dev.follow.music.ui.theme.AmbientBackdrop
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.debug.PerformanceOverlay
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.WindowSize
import dev.follow.music.ui.theme.rememberArtworkPalette
import dev.follow.music.ui.theme.windowSizeOf
import dev.follow.music.ui.trends.TrendsScreen
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用根组合。
 *
 * 主题种子色跟随当前封面变化，因此主题宿主放在本组合内部。
 * 播放页是全屏页面，其余四个分区共用底部导航与迷你播放条。
 * 播放进度不在此层读取：位置每 120 毫秒更新一次，会导致整棵组合树重组。
 */
@Composable
fun App(
    sharedText: String? = null,
    onSharedTextConsumed: () -> Unit = {},
    sharedPlaylistText: String? = null,
    onSharedPlaylistTextConsumed: () -> Unit = {},
    openPlayerRequest: Boolean = false,
    onOpenPlayerConsumed: () -> Unit = {},
) {
    // 状态取自进程级单例，分享入口与桌面入口共用同一份曲库，不分别保存。
    val state = remember { AppState.get() }
    // 根组合只订阅展示字段；缓冲、时长、播放/暂停由迷你条与播放页各自读取。
    // 否则冷启动播放时连续几次快照变化会重组根组合，打断胶囊入场动画。
    val displayFlow = remember(state) {
        state.playback
            .map { PlaybackDisplay(it.trackId, it.title, it.artist, it.coverUrl) }
            .distinctUntilChanged()
    }
    val displayPlayback by displayFlow.collectAsState(
        PlaybackDisplay(
            trackId = state.playback.value.trackId,
            title = state.playback.value.title,
            artist = state.playback.value.artist,
            coverUrl = state.playback.value.coverUrl,
        ),
    )

    // 底部两条控件的实测高度；只由提示条组合订阅，变化时不重组根组合的盒子内容。
    val bottomBarsInset = remember { mutableStateOf<Dp>(NavBarOnlyHeight) }

    // 应用内提示，外观与胶囊控件一致，自动消失且不占用页面布局。
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state) {
        state.notices.collect { message -> notice = message }
    }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(NOTICE_DURATION_MS)
        notice = null
    }

    // 曲库记录是元数据的最终依据，播放快照只作后备：用户改过标题后，
    // 即使播放器元数据尚未回写，界面也显示新标题。只订阅展示字段，
    // 避免保存播放统计替换整份曲库时，根组合在展开动画中途重组。
    val trackDisplay by remember(state, displayPlayback.trackId) {
        derivedStateOf {
            val current = state.displayedTrack(displayPlayback.trackId)
            if (current == null) {
                null
            } else {
                TrackDisplay(
                    id = current.id,
                    title = current.title,
                    artist = current.displayArtist,
                    coverUrl = current.coverUrl,
                )
            }
        }
    }

    // 每个封面只取色一次：种子色交给主题，色相通过 CompositionLocal 交给流体背景。
    // 取色与主题状态放在 AppThemeHost 内部，换封面取色时不会重组整个根组合。

    // 断点在根处读取一次窗口信息，各页面通过 CompositionLocal 获取。
    // 不依赖测量后回填，首帧即使用正确档位，避免先按手机宽度排版再重排。
    val container = LocalWindowInfo.current.containerDpSize
    val window = remember(container) { windowSizeOf(container) }

    // 歌词页内置的可变字体体积较大，启动后在后台解包并解析。
    // 播放页展开前预热歌词排版时可直接命中字体缓存，避免在动画帧上等待字体加载。
    val lyricFontFamily = rememberLyricFontFamily()
    val lyricFontResolver = LocalFontFamilyResolver.current
    LaunchedEffect(Unit) {
        // 先完成首帧绘制，再在后台解包字体，避免冷启动首屏同时占用主线程与磁盘。
        withFrameNanos { }
        withContext(Dispatchers.Default) {
            runCatching { lyricFontResolver.preload(lyricFontFamily) }
        }
    }

    // 歌词排版在根组合就随歌词状态开始后台测量：点歌后与播放页首次组合并行，
    // 不用等播放页组合完成后再启动测量，从而缩短隐藏准备阶段。
    val lyricStyle = remember(lyricFontFamily) {
        LyricStyle.Default.copy(fontFamily = lyricFontFamily)
    }
    val lyricDensity = LocalDensity.current
    val lyricLocaleList = LocalLocaleList.current
    val lyricLayoutDirection = LocalLayoutDirection.current
    val lyricViewportWidthPx = remember(window, lyricDensity) {
        val contentWidth = minOf(window.width - 48.dp, window.playerMaxWidth).coerceAtLeast(0.dp)
        with(lyricDensity) { contentWidth.roundToPx() }.coerceAtLeast(1)
    }
    val premeasuredLyricLayout = remember { mutableStateOf<LyricLayout?>(null) }
    LaunchedEffect(
        lyricViewportWidthPx,
        lyricStyle,
        lyricDensity,
        lyricFontResolver,
        lyricLocaleList,
        lyricLayoutDirection,
    ) {
        // 在副作用中订阅歌词快照：不把歌词状态读进根组合，避免歌词到达触发整页重组。
        snapshotFlow { state.lyrics }.collectLatest { document ->
            val lines = document?.lines.orEmpty()
            premeasuredLyricLayout.value = null
            if (lines.isEmpty()) return@collectLatest
            val measured = withContext(Dispatchers.Default) {
                measureLyricLayoutOffMain(
                    fontFamilyResolver = lyricFontResolver,
                    localeList = lyricLocaleList,
                    lines = lines,
                    widthPx = lyricViewportWidthPx,
                    density = lyricDensity,
                    layoutDirection = lyricLayoutDirection,
                    style = lyricStyle,
                )
            }
            premeasuredLyricLayout.value = measured
        }
    }

    // 分享文本、歌单文件与通知入口要等曲库读入后再处理，否则导入结果会被随后读回的旧曲库覆盖。
    LaunchedEffect(sharedText, state.bootLoaded) {
        val text = sharedText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (!state.bootLoaded) return@LaunchedEffect
        state.submitInput(text)
        onSharedTextConsumed()
    }

    // 由「打开方式」传入的歌单 JSON 直接按歌单分享导入，不走链接解析。
    LaunchedEffect(sharedPlaylistText, state.bootLoaded) {
        val text = sharedPlaylistText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (!state.bootLoaded) return@LaunchedEffect
        state.importSharedPlaylist(text)
        onSharedPlaylistTextConsumed()
    }

    LaunchedEffect(openPlayerRequest, state.bootLoaded) {
        if (!openPlayerRequest || !state.bootLoaded) return@LaunchedEffect
        state.navigateTo(Screen.Player)
        onOpenPlayerConsumed()
    }

    // 歌词归属与当前曲目不一致时补取，从后台恢复与自动切歌都依赖这条路径。
    // 曲库异步读入后展示曲目才出现，键中要带上展示曲目 id，否则启动时正在播放的歌不会补取歌词。
    val displayedTrackId = trackDisplay?.id
    LaunchedEffect(displayPlayback.trackId, displayedTrackId) {
        val currentId = displayedTrackId ?: return@LaunchedEffect
        if (state.lyricsTrackId != currentId) {
            state.displayedTrack(displayPlayback.trackId)?.let { state.loadLyrics(it) }
        }
    }

    LaunchedEffect(state.screen) {
        if (state.screen is Screen.Settings) state.refreshStorage()
    }

    // 上次开启悬浮歌词且权限仍有效时，随应用启动恢复。
    // 等启动数据读入后再判断，否则读取完成前开关默认为关闭，浮层不会自动启动。
    LaunchedEffect(state.bootLoaded) {
        if (!state.bootLoaded) return@LaunchedEffect
        if (state.floatingLyrics.enabled && FloatingLyricsHost.overlayPermissionGranted()) {
            FloatingLyricsHost.start()
        }
    }

    val overlayVisible = state.search.visible || state.edit.visible ||
        state.match.visible || state.playlistDialog.visible || state.offsetPanel.visible ||
        state.importSession.visible || state.queuePanel != QueuePanel.Hidden

    val detailTop = state.detailStack.lastOrNull()
    // 退出动画期间保留上一页，否则滑出过程会显示空白。
    val lastDetail = remember { mutableStateOf<DetailPage?>(null) }
    LaunchedEffect(detailTop) { if (detailTop != null) lastDetail.value = detailTop }
    val detailToShow = detailTop ?: lastDetail.value

    // 播放页从胶囊展开并共享封面变形
    // agents see: .agents/memories/codes/ui-PlayerScreen.md#胶囊展开与封面共享变形
    val playerVisible = state.screen is Screen.Player
    // 冷启动先让播放页在隐藏状态下完成首次组合与测量，再让胶囊入场并展开。
    // 首次布局开销不落在动画帧上
    // agents see: .agents/memories/codes/ui-App.md#冷启动先准备播放页再放胶囊入场
    var playerPreparing by remember { mutableStateOf(false) }
    // 胶囊入场由单独动画驱动：先隐藏并组合好迷你条，播放页准备好后再滑入，
    // 避免首次组合与测量落在入场动画的帧上。
    var capsulePresent by remember { mutableStateOf(trackDisplay != null) }
    // 入场动画总是从零开始：播放快照在首帧前已经回填，从 1 开始会直接跳过入场
    val capsuleEnter = remember { Animatable(0f) }
    // 入场按帧推进并把单帧步长封顶：冷启动首帧常常比整个入场时长还长，
    // 时间驱动的 tween 会在头一两帧直接跳到终点，看起来像胶囊凭空出现。
    // agents see: .agents/memories/codes/ui-App.md#冷启动胶囊入场的按帧推进
    val capsuleEnterJob = remember { mutableStateOf<Job?>(null) }
    suspend fun playCapsuleEnter() {
        // 同一时刻只跑一段入场：冷启动入场还没走完就点歌展开时，等前一段跑完再继续。
        // 跑两段会让两个协程轮流把进度写回小值，胶囊抖动且迟迟不到位。
        val running = capsuleEnterJob.value
        if (running != null && running.isActive) {
            running.join()
            return
        }
        val self = currentCoroutineContext()[Job]
        capsuleEnterJob.value = self
        try {
            var linear = 0f
            var lastFrameNs = 0L
            var frames = 0
            while (linear < 1f && frames < CapsuleEnterMaxFrames) {
                val frameNs = withFrameNanos { it }
                if (lastFrameNs != 0L) {
                    val stepMs = ((frameNs - lastFrameNs) / 1_000_000L)
                        .coerceIn(0L, CapsuleEnterMaxFrameMs)
                    // 步长是浮点除法：整数除法会把每帧步长舍成 0，进度永远停在起点
                    linear = (linear + stepMs.toFloat() / CapsuleEnterMs).coerceAtMost(1f)
                    capsuleEnter.snapTo(EmphasizedEasing.transform(linear))
                }
                lastFrameNs = frameNs
                frames++
            }
            capsuleEnter.snapTo(1f)
        } finally {
            if (capsuleEnterJob.value === self) capsuleEnterJob.value = null
        }
    }
    LaunchedEffect(trackDisplay != null) {
        val present = trackDisplay != null
        capsulePresent = present
        if (!present) {
            if (capsuleEnter.value != 0f) capsuleEnter.snapTo(0f)
        } else if (!playerVisible && capsuleEnter.value < 0.999f) {
            // 先让首帧布局落定，再开始入场
            withFrameNanos { }
            playCapsuleEnter()
        }
    }
    var keepPlayer by remember { mutableStateOf(playerVisible) }
    var playerTransitionActive by remember { mutableStateOf(false) }
    val playerProgress = remember { Animatable(0f) }
    val ambientReady = remember { mutableStateOf(false) }
    var playerPage by remember { mutableStateOf(PlayerPage.Cover) }
    val coverPagerState = rememberCoverPagerState()
    var capsuleBounds by remember { mutableStateOf<Rect?>(null) }
    var capsuleCoverBounds by remember { mutableStateOf<Rect?>(null) }
    var playerCoverBounds by remember { mutableStateOf<Rect?>(null) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val dragProgress = remember { mutableFloatStateOf(-1f) }
    val panelProgress = remember { Animatable(0f) }
    val chromeProgress = remember { Animatable(0f) }
    val lyricsCenterProgress = remember { Animatable(0f) }
    val coverContentProgress = remember { Animatable(1f) }
    var closingPlayer by remember { mutableStateOf(false) }
    var dismissDragActive by remember { mutableStateOf(false) }
    var returningToCoverForCollapse by remember { mutableStateOf(false) }
    val transitionScope = rememberCoroutineScope()
    val openingJob = remember { mutableStateOf<Job?>(null) }

    // 从歌词页收起后，先在现有胶囊上只显示 1 秒当前歌词，再渐显控件与元素。
    // 预览在收起开始时跟随播放位置
    // agents see: .agents/memories/codes/ui-PlayerScreen.md#胶囊上的歌词预览
    var capsuleLyricPeekActive by remember { mutableStateOf(false) }
    val capsuleLyricPeekAmount = remember { Animatable(0f) }
    val capsuleLyricPeekJob = remember { mutableStateOf<Job?>(null) }

    // 胶囊到位后播放进度擦入与控件渐显
    // agents see: .agents/memories/codes/ui-App.md#胶囊落地显影与进度交接
    // 封面收起到位后才开始渐显；歌词预览则在 1 秒后随进度条一起渐显。
    val capsuleElementReveal = remember { Animatable(1f) }
    val capsuleProgressReveal = remember { Animatable(1f) }
    val capsuleLandingJob = remember { mutableStateOf<Job?>(null) }

    val progressProvider: () -> Float = {
        val dragged = dragProgress.floatValue
        if (dragged >= 0f) dragged else playerProgress.value
    }
    // 把手的坐标映射与容器矩形同源，收起或展开时与容器一起缩放移动。
    val viewportTransformProvider: () -> PlayerViewportTransform = {
        val source = capsuleBounds?.offsetBy(rootOrigin)
        val width = rootSize.width.toFloat()
        val height = rootSize.height.toFloat()
        if (source == null || width <= 0f || height <= 0f) {
            PlayerViewportTransform.Identity
        } else {
            val rect = dev.follow.music.ui.player.playerContainerRect(
                source = source,
                width = width,
                height = height,
                progress = progressProvider(),
            )
            PlayerViewportTransform(
                scaleX = rect.width / width,
                scaleY = rect.height / height,
                offsetX = rect.left,
                offsetY = rect.top,
            )
        }
    }
    val backdropAlphaProvider: () -> Float = {
        if (playerTransitionActive) progressProvider().coerceIn(0f, 1f) else 1f
    }
    val containerCenterYProvider: () -> Float = {
        val source = capsuleBounds?.offsetBy(rootOrigin)
        val width = rootSize.width.toFloat()
        val height = rootSize.height.toFloat()
        if (source == null || width <= 0f || height <= 0f) {
            height / 2f
        } else {
            dev.follow.music.ui.player.playerContainerRect(
                source = source,
                width = width,
                height = height,
                progress = progressProvider(),
            ).center.y
        }
    }
    val lyricsScaleProvider: () -> Float = {
        val source = capsuleBounds?.offsetBy(rootOrigin)
        val width = rootSize.width.toFloat()
        val height = rootSize.height.toFloat()
        if (source == null || width <= 0f || height <= 0f) {
            1f
        } else {
            val containerHeight = dev.follow.music.ui.player.playerContainerRect(
                source = source,
                width = width,
                height = height,
                progress = progressProvider(),
            ).height
            (containerHeight / height).coerceIn(LyricsMinScale, 1f)
        }
    }
    val dragRangePx: () -> Float = {
        (rootSize.height * OpenDragRangeFraction).coerceAtLeast(1f)
    }

    // 顶栏与面板动画都到位后才启动星尘律动，避免展开第一帧进行粒子初始化与画布绘制。
    val playerChromeSettledState = remember {
        derivedStateOf { !playerTransitionActive && chromeProgress.value >= 0.999f }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { playerChromeSettledState.value }.collect { settled ->
            if (settled) {
                delay(AmbientStartDelayMs)
                ambientReady.value = true
            } else {
                ambientReady.value = false
            }
        }
    }

    // 下滑拖动时面板、顶部 UI 与歌词居中直接由拖动进度计算，所有元素同时跟随。
    // 松手后再把这些值交给 Animatable 收尾，避免从旧值突然跳变。
    val effectivePanelProgress: () -> Float = {
        if (dismissDragActive) progressProvider() else panelProgress.value
    }
    val effectiveChromeProgress: () -> Float = {
        if (dismissDragActive) progressProvider() else chromeProgress.value
    }
    // 封面页文字在收起开始时立即隐藏，避免缩小中的封面残留无关元素。
    // 回弹时与顶栏一起渐显，因此不能只跟随 chromeProgress。
    val coverDetailsAlpha: () -> Float = {
        minOf(effectiveChromeProgress().coerceIn(0f, 1f), coverContentProgress.value.coerceIn(0f, 1f))
    }
    val effectiveLyricsCenterProgress: () -> Float = {
        // 封面页不参与歌词页的缩放居中，否则 pager 变换会改变已隐藏封面的坐标，
        // 使封面变形的目标矩形偏移，快速下滑时图片会被带到胶囊下方。
        if (playerPage != PlayerPage.Lyrics) {
            0f
        } else if (dismissDragActive) {
            // 下滑开始时先将歌词视口高度居中，后续行程再持续等比缩放。
            ((1f - progressProvider()) * LyricsCenterLeadFactor).coerceIn(0f, 1f)
        } else {
            lyricsCenterProgress.value
        }
    }

    // 拖拽中的进度直接写入状态以保证跟随；松手时把当前值交给 Animatable，再由弹簧补完或回弹。
    val settleProgress: suspend (Float, FiniteAnimationSpec<Float>) -> Unit = { target, spec ->
        val dragged = dragProgress.floatValue
        val start = if (dragged >= 0f) dragged else playerProgress.value
        playerProgress.snapTo(start)
        dragProgress.floatValue = -1f
        playerProgress.animateTo(target, spec)
    }

    fun stopCapsuleLanding() {
        capsuleLandingJob.value?.cancel()
        capsuleLandingJob.value = null
    }

    fun resetCapsuleRevealForOpen() {
        stopCapsuleLanding()
        capsuleLyricPeekJob.value?.cancel()
        capsuleLyricPeekJob.value = null
        if (capsuleLyricPeekActive) capsuleLyricPeekActive = false
        if (capsuleElementReveal.value < 1f || capsuleProgressReveal.value < 1f) {
            transitionScope.launch {
                capsuleElementReveal.snapTo(1f)
                capsuleProgressReveal.snapTo(1f)
            }
        }
    }

    suspend fun prepareCapsuleLanding(lyricPreview: Boolean) {
        stopCapsuleLanding()
        if (lyricPreview) {
            capsuleElementReveal.snapTo(1f)
            capsuleProgressReveal.snapTo(0f)
        } else {
            capsuleElementReveal.snapTo(0f)
            capsuleProgressReveal.snapTo(0f)
        }
    }

    fun startCapsuleCoverLandingReveal() {
        stopCapsuleLanding()
        capsuleLandingJob.value = transitionScope.launch {
            coroutineScope {
                launch {
                    capsuleElementReveal.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(CapsuleElementRevealMs, easing = EmphasizedEasing),
                    )
                }
                launch {
                    capsuleProgressReveal.animateTo(
                        targetValue = 1f,
                        animationSpec = CapsuleProgressRevealSpec,
                    )
                }
            }
        }
    }

    fun dismissCapsuleLyricPeek() {
        val wasPeek = capsuleLyricPeekActive
        capsuleLyricPeekJob.value?.cancel()
        capsuleLyricPeekJob.value = null
        if (wasPeek) capsuleLyricPeekActive = false
        if (wasPeek && (capsuleElementReveal.value < 1f || capsuleProgressReveal.value < 1f)) {
            resetCapsuleRevealForOpen()
        }
    }

    suspend fun beginCapsuleLyricPeek(): Boolean {
        val current = state.playback.value
        val track = state.displayedTrack(current) ?: return false
        val lines = state.lyrics?.lines?.takeIf { state.lyricsTrackId == track.id } ?: return false
        val position = Playback.controller.progress.value.positionMs - track.lyricOffsetMs
        var index = currentLyricMainLineIndex(lines, position)
        while (index > 0 && lines.getOrNull(index)?.text.isNullOrBlank()) index--
        if (lines.getOrNull(index)?.text.isNullOrBlank()) return false
        capsuleLyricPeekJob.value?.cancel()
        capsuleLyricPeekJob.value = null
        capsuleLyricPeekAmount.snapTo(1f)
        capsuleLyricPeekActive = true
        return true
    }

    fun scheduleCapsuleLyricPeekFade() {
        if (!capsuleLyricPeekActive) return
        capsuleLyricPeekJob.value?.cancel()
        capsuleLyricPeekJob.value = transitionScope.launch {
            delay(CapsuleLyricHoldMs)
            coroutineScope {
                launch {
                    capsuleProgressReveal.animateTo(
                        targetValue = 1f,
                        animationSpec = CapsuleProgressRevealSpec,
                    )
                }
                launch {
                    capsuleLyricPeekAmount.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = CapsuleLyricFadeMs, easing = EmphasizedEasing),
                    )
                    // 歌词淡出后卸载预览层，避免透明覆盖层继续拦截胶囊点击。
                    capsuleLyricPeekActive = false
                }
            }
        }
    }

    LaunchedEffect(trackDisplay?.id) {
        if (capsuleLyricPeekActive) dismissCapsuleLyricPeek()
    }

    suspend fun cleanupAfterExit() {
        keepPlayer = false
        playerTransitionActive = false
        playerPreparing = false
        coverContentProgress.snapTo(1f)
        playerProgress.snapTo(0f)
        dragProgress.floatValue = -1f
        panelProgress.snapTo(0f)
        chromeProgress.snapTo(0f)
        lyricsCenterProgress.snapTo(0f)
        dismissDragActive = false
        closingPlayer = false
    }

    suspend fun runCloseSequence() {
        if (closingPlayer || !keepPlayer) return
        closingPlayer = true
        coverContentProgress.snapTo(0f)
        val initialPage = playerPage
        val lyricMode = initialPage == PlayerPage.Lyrics

        // 歌词预览必须在容器到位前准备好，交接给真实胶囊的第一帧直接显示歌词而非普通元素。
        val lyricPreview = lyricMode && beginCapsuleLyricPeek()
        prepareCapsuleLanding(lyricPreview)
        // 点击收起后立即响应：顶部 UI 隐藏、面板滑出、歌词居中与容器缩小同时开始。
        playerTransitionActive = true
        coroutineScope {
            launch { chromeProgress.animateTo(0f, FollowMotion.defaultEffects) }
            launch { panelProgress.animateTo(0f, CloseViewportSpec) }
            if (lyricMode) {
                launch { lyricsCenterProgress.animateTo(1f, FollowMotion.defaultEffects) }
            }
            launch { settleProgress(0f, CloseViewportSpec) }
        }
        // 容器缩小到胶囊即结束收起，立刻交回真实迷你胶囊与分区列表，
        // 后续列表滑动、导航栏与胶囊点击不再被播放页覆盖层拦截。
        if (lyricPreview) scheduleCapsuleLyricPeekFade() else startCapsuleCoverLandingReveal()
        cleanupAfterExit()
        state.leavePlayer()
    }

    suspend fun finishDismissFromDrag(lyricMode: Boolean) {
        if (closingPlayer) return
        // 先准备歌词预览再设置 closingPlayer，否则拖到末端的同一帧会提前显示真实胶囊。
        val lyricPreview = lyricMode && beginCapsuleLyricPeek()
        prepareCapsuleLanding(lyricPreview)
        closingPlayer = true
        coverContentProgress.snapTo(0f)
        playerTransitionActive = true
        coroutineScope {
            launch { chromeProgress.animateTo(0f, FollowMotion.defaultEffects) }
            launch { panelProgress.animateTo(0f, CloseViewportSpec) }
            if (lyricMode) {
                launch { lyricsCenterProgress.animateTo(1f, FollowMotion.defaultEffects) }
            }
            launch { settleProgress(0f, CloseViewportSpec) }
        }
        if (lyricPreview) scheduleCapsuleLyricPeekFade() else startCapsuleCoverLandingReveal()
        cleanupAfterExit()
        state.leavePlayer()
    }

    suspend fun reboundDismiss(lyricMode: Boolean) {
        coroutineScope {
            launch { settleProgress(1f, FollowMotion.slowSpatial) }
            launch { panelProgress.animateTo(1f, FollowMotion.defaultSpatial) }
            launch { chromeProgress.animateTo(1f, FollowMotion.slowEffects) }
            launch { coverContentProgress.animateTo(1f, FollowMotion.slowEffects) }
            if (lyricMode) {
                launch { lyricsCenterProgress.animateTo(0f, FollowMotion.slowEffects) }
            }
        }
        playerTransitionActive = false
    }

    val requestCollapse: () -> Unit = {
        if (playerPreparing) {
            // 播放页仍在隐藏准备阶段时按下返回：取消准备并直接返回原分区。
            openingJob.value?.cancel()
            openingJob.value = null
            transitionScope.launch {
                // 取消准备时把胶囊恢复到完全显示的位置，返回分区后仍能看到正在播放的曲目。
                capsuleEnter.snapTo(1f)
                cleanupAfterExit()
                state.leavePlayer()
            }
        } else if (!closingPlayer && !returningToCoverForCollapse && keepPlayer) {
            // 打开动画正在播放时取消它，避免两套动画同时修改同一批状态。
            openingJob.value?.cancel()
            openingJob.value = null
            val needsCoverPage = playerPage == PlayerPage.Cover &&
                (coverPagerState.currentPage != CoverFrontPage ||
                    coverPagerState.currentPageOffsetFraction != 0f)
            transitionScope.launch {
                if (needsCoverPage) {
                    returningToCoverForCollapse = true
                    try {
                        coverPagerState.animateScrollToPage(
                            page = CoverFrontPage,
                            animationSpec = tween(
                                durationMillis = CoverReturnForCollapseMs,
                                easing = EmphasizedEasing,
                            ),
                        )
                        withFrameNanos { }
                    } finally {
                        returningToCoverForCollapse = false
                    }
                }
                runCloseSequence()
            }
        }
    }

    // 等待播放页封面测量并稳定一帧，避免 inset 与字体尚未到位使目标位置偏移；
    // 从胶囊展开时还要等胶囊矩形上报，否则过渡首帧没有源矩形可画。
    suspend fun waitForPlayerCoverBounds() {
        val requireSource = trackDisplay != null
        var guardFrames = 0
        var lastBounds: Rect? = null
        var stableFrames = 0
        while (guardFrames < 18) {
            val boundsReady = playerCoverBounds != null && stableFrames >= 1 &&
                (!requireSource || capsuleBounds != null)
            if (boundsReady) break
            withFrameNanos { }
            val current = playerCoverBounds
            if (current != null && current == lastBounds) {
                stableFrames++
            } else {
                stableFrames = 0
                lastBounds = current
            }
            guardFrames++
        }
    }

    LaunchedEffect(playerVisible) {
        if (playerVisible) {
            dismissCapsuleLyricPeek()
            resetCapsuleRevealForOpen()
            state.closeQueuePanel()
            val selfJob = currentCoroutineContext()[Job]
            openingJob.value = selfJob
            try {
                val coldStartReveal = trackDisplay != null && capsuleEnter.value < 0.999f
                if (coldStartReveal) {
                    // 先以 preparing 状态组合并测量播放页：此时覆盖层不绘制，
                    // 也不拦截分区手势。
                    playerPreparing = true
                    keepPlayer = true
                    playerPage = PlayerPage.Cover
                    playerCoverBounds = null
                    panelProgress.snapTo(0f)
                    chromeProgress.snapTo(0f)
                    coverContentProgress.snapTo(1f)
                    lyricsCenterProgress.snapTo(0f)
                    closingPlayer = false
                    dragProgress.floatValue = -1f
                    playerProgress.snapTo(0f)
                    // 顺序固定：先把播放页组合测量完（不绘制），再播胶囊入场，最后展开。
                    // 播放页首次组合的几十毫秒若落在入场帧上，胶囊滑入会明显卡顿。
                    waitForPlayerCoverBounds()
                    playCapsuleEnter()
                    withFrameNanos { }
                }
                keepPlayer = true
                // 手势拖拽已建立过渡层时只需收尾；点击或通知打开则从胶囊开始完整过渡。
                if (!playerTransitionActive) {
                    playerPage = PlayerPage.Cover
                    if (!coldStartReveal) playerCoverBounds = null
                    playerPreparing = false
                    playerTransitionActive = true
                    panelProgress.snapTo(0f)
                    chromeProgress.snapTo(0f)
                    coverContentProgress.snapTo(1f)
                    lyricsCenterProgress.snapTo(0f)
                    closingPlayer = false
                    dragProgress.floatValue = -1f
                    playerProgress.snapTo(0f)
                    // 等待一帧，让封面完成布局并回报目标矩形。
                    withFrameNanos { }
                    // 冷启动已在隐藏状态下测得封面矩形，这里只等过渡层与封面变形就位。
                    if (!coldStartReveal) {
                        waitForPlayerCoverBounds()
                    } else {
                        withFrameNanos { }
                    }
                }
                // 容器展开与面板、顶部 UI、封面页文字同时入场，不在容器到位后才分批出现。
                // 封面变形保留到这些元素全部到位后再交接，避免元素出现引起位置重算时图片跳变。
                coroutineScope {
                    launch { settleProgress(1f, FollowMotion.slowSpatial) }
                    launch { panelProgress.animateTo(1f, FollowMotion.defaultSpatial) }
                    launch { chromeProgress.animateTo(1f, FollowMotion.slowEffects) }
                }
                playerTransitionActive = false
                closingPlayer = false
            } finally {
                if (openingJob.value === selfJob) openingJob.value = null
            }
        } else if (keepPlayer) {
            cleanupAfterExit()
        }
    }

    // 播放页图层已卸载但页面停在播放页时，触摸拦截层会把整个界面吃掉
    LaunchedEffect(state.screen, keepPlayer, playerPreparing) {
        if (state.screen !is Screen.Player || keepPlayer || playerPreparing) return@LaunchedEffect
        // 收起流程在最后一帧才切走页面，等两帧再判定为停在播放页
        withFrameNanos { }
        withFrameNanos { }
        if (state.screen is Screen.Player && !keepPlayer && !playerPreparing) {
            AppLog.warn("player", "播放页图层已卸载但页面未切走，已回到原分区")
            state.leavePlayer()
        }
    }

    PlatformBackHandler(
        enabled = !state.onboardingVisible && (
            state.screen !is Screen.Library || overlayVisible ||
                state.detailStack.isNotEmpty() || state.artistPicker.visible ||
                state.linkPanelExpanded || state.incomingLinkRequests.isNotEmpty() ||
                state.outgoingLinkRequest != null
            ),
    ) {
        when {
            state.linkPanelExpanded -> state.closeLinkPanel()
            state.artistPicker.visible -> state.dismissArtistPicker()
            state.search.visible -> state.closeLyricSearch()
            state.match.visible -> state.closeMatch()
            state.offsetPanel.visible -> state.closeLyricOffsetPanel()
            state.edit.visible -> state.closeEditTrack()
            state.playlistDialog.visible -> state.closePlaylistDialog()
            state.importSession.visible -> state.dismissImportSheet()
            // 详情层盖在播放页之上时，系统返回只关闭详情，不收起整个播放页。
            state.detailStack.isNotEmpty() -> state.back()
            state.queuePanel != QueuePanel.Hidden -> state.closeQueuePanel()
            state.screen is Screen.Player -> requestCollapse()
            else -> state.back()
        }
    }

    val onOpenDragStart: () -> Unit = {
        if (!closingPlayer) {
            dismissCapsuleLyricPeek()
            resetCapsuleRevealForOpen()
            state.closeQueuePanel()
            keepPlayer = true
            playerPage = PlayerPage.Cover
            playerCoverBounds = null
            playerTransitionActive = true
            dragProgress.floatValue = 0f
            transitionScope.launch {
                panelProgress.snapTo(0f)
                chromeProgress.snapTo(0f)
                coverContentProgress.snapTo(1f)
                lyricsCenterProgress.snapTo(0f)
            }
        }
    }
    val onOpenDragChange: (Float) -> Unit = { upPx ->
        if (!closingPlayer) {
            dragProgress.floatValue = (upPx / dragRangePx()).coerceIn(0f, 1f)
        }
    }
    val onOpenDragEnd: (Float) -> Unit = { velocityUpPxPerSec ->
        if (!closingPlayer) {
            val current = progressProvider()
            val complete = current >= OpenDragCompleteProgress ||
                velocityUpPxPerSec >= DragCompleteVelocityPxPerSec
            if (complete) {
                state.navigateTo(Screen.Player)
            } else {
                transitionScope.launch {
                    prepareCapsuleLanding(lyricPreview = false)
                    closingPlayer = true
                    settleProgress(0f, CloseViewportSpec)
                    startCapsuleCoverLandingReveal()
                    cleanupAfterExit()
                }
            }
        }
    }
    val onOpenDragCancel: () -> Unit = {
        if (!closingPlayer) {
            transitionScope.launch {
                prepareCapsuleLanding(lyricPreview = false)
                closingPlayer = true
                settleProgress(0f, CloseViewportSpec)
                startCapsuleCoverLandingReveal()
                cleanupAfterExit()
            }
        }
    }
    val onDismissDragStart: () -> Unit = {
        if (!closingPlayer && keepPlayer) {
            // 打开动画仍在播放时开始下滑：先取消打开动画，避免它修改过渡开关与进度。
            openingJob.value?.cancel()
            openingJob.value = null
            dismissDragActive = true
            playerTransitionActive = true
            // 从当前实际进度接着拖，不能直接设为 1f，否则展开中途下滑会先跳回全屏。
            dragProgress.floatValue = progressProvider().coerceIn(0f, 1f)
            transitionScope.launch { coverContentProgress.snapTo(0f) }
        }
    }
    val onDismissDragChange: (Float) -> Unit = { downPx ->
        if (dismissDragActive && !closingPlayer) {
            dragProgress.floatValue = (1f - downPx / dragRangePx()).coerceIn(0f, 1f)
        }
    }
    val onDismissDragEnd: (Float) -> Unit = { velocityDownPxPerSec ->
        if (dismissDragActive && !closingPlayer) {
            val lyricMode = playerPage == PlayerPage.Lyrics
            val current = progressProvider()
            val complete = current <= DismissCompleteProgress ||
                velocityDownPxPerSec >= DragCompleteVelocityPxPerSec
            transitionScope.launch {
                // 先把拖动值交给 playerProgress 再切换数据源，否则中间一帧会跳回旧进度，
                // 快速下滑收起时封面会先跳回全屏位置再缩小，看起来像过冲。
                playerProgress.snapTo(current)
                dragProgress.floatValue = -1f
                panelProgress.snapTo(current)
                chromeProgress.snapTo(current)
                val centerNow = ((1f - current) * LyricsCenterLeadFactor).coerceIn(0f, 1f)
                lyricsCenterProgress.snapTo(if (lyricMode) centerNow else 0f)
                dismissDragActive = false
                if (complete) finishDismissFromDrag(lyricMode) else reboundDismiss(lyricMode)
            }
        }
    }
    val onDismissDragCancel: () -> Unit = {
        if (dismissDragActive && !closingPlayer) {
            val lyricMode = playerPage == PlayerPage.Lyrics
            val current = progressProvider()
            transitionScope.launch {
                playerProgress.snapTo(current)
                dragProgress.floatValue = -1f
                panelProgress.snapTo(current)
                chromeProgress.snapTo(current)
                val centerNow = ((1f - current) * LyricsCenterLeadFactor).coerceIn(0f, 1f)
                lyricsCenterProgress.snapTo(if (lyricMode) centerNow else 0f)
                dismissDragActive = false
                reboundDismiss(lyricMode)
            }
        }
    }

    // 没有播放中的曲目时，主题与背景跟随首页主卡（继续收听或最新添加）的封面，
    // 冷启动首帧就取到与列表一致的配色，点开这首曲目时不再发生换色重组。
    val homeCoverUrl by remember(state) {
        derivedStateOf {
            val tracks = state.library.tracks
            val hero = continueListeningTrack(tracks) ?: tracks.playableOnly().maxByOrNull { it.addedAtMs }
            hero?.coverUrl
        }
    }
    val themeCoverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl ?: homeCoverUrl
    val lanLinkAnchor = remember { LanLinkAnchor() }

    AppThemeHost(
        appearance = state.appearance,
        coverUrl = themeCoverUrl,
        settled = {
            // 播放页未打开时 chromeProgress 不会推进到 1，不能用它判断稳定，
            // 否则停在列表换歌时配色一直不更新。
            // 正在打开但覆盖层尚未建立（冷启动准备胶囊入场）不算稳定：
            // 此时 keepPlayer 仍为 false，若判为稳定，取色会在入场动画中途生效。
            !playerTransitionActive && (
                state.screen !is Screen.Player ||
                    (keepPlayer && chromeProgress.value >= 0.999f)
            )
        },
        window = window,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .onSizeChanged { rootSize = it }
                .onGloballyPositioned { coordinates ->
                    val position = coordinates.positionInRoot()
                    if (position != rootOrigin) rootOrigin = position
                },
        ) {
            // 互联胶囊在顶栏动作区内上报位置，面板宿主在根层读取同一份矩形作为展开起点。
            CompositionLocalProvider(LocalLanLinkAnchor provides lanLinkAnchor) {
                // 分区壳常驻，播放页叠在它上面：收起时下方页面保持原状，
                // 动画不会被整屏内容的重新组合打断。
                MainShell(
                    state = state,
                    trackId = trackDisplay?.id,
                    capsulePresent = capsulePresent,
                    capsuleEnterProgress = { capsuleEnter.value },
                    onBarsHeightChanged = { height -> bottomBarsInset.value = height },
                    title = trackDisplay?.title ?: displayPlayback.title,
                    artist = trackDisplay?.artist ?: displayPlayback.artist,
                    coverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl,
                    onCapsuleBoundsChanged = { bounds -> if (bounds != capsuleBounds) capsuleBounds = bounds },
                    onCapsuleCoverBoundsChanged = { bounds ->
                        if (bounds != capsuleCoverBounds) capsuleCoverBounds = bounds
                    },
                    hideMiniCapsule = {
                        playerTransitionActive && capsuleBounds != null &&
                            !(closingPlayer && progressProvider() <= CloseHandoffProgress)
                    },
                    lyricPeekActive = capsuleLyricPeekActive,
                    lyricPeekAmount = {
                        if (capsuleLyricPeekActive) capsuleLyricPeekAmount.value else 0f
                    },
                    capsuleElementReveal = { capsuleElementReveal.value },
                    capsuleProgressReveal = { capsuleProgressReveal.value },
                    onNavigate = {
                        dismissCapsuleLyricPeek()
                        state.closeQueuePanel()
                    },
                    onOpenDragStart = onOpenDragStart,
                    onOpenDragChange = onOpenDragChange,
                    onOpenDragEnd = onOpenDragEnd,
                    onOpenDragCancel = onOpenDragCancel,
                ) { screen -> TabContent(state = state, screen = screen) }

                // 互联面板浮在内容之上；胶囊本身位于各页面顶栏右侧。
                if (
                    state.screen !is Screen.Player &&
                    state.detailStack.isEmpty() &&
                    !state.onboardingVisible
                ) {
                    LanLinkIslandHost(state = state, modifier = Modifier.fillMaxSize())
                }
            }

            // 播放页隐藏准备期间挡住分区手势，避免快速滑动被曲库分页接收而切走页面。
            if (state.screen is Screen.Player && (!keepPlayer || playerPreparing)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial)
                                        .changes
                                        .forEach { it.consume() }
                                }
                            }
                        },
                )
            }

            // 播放页从胶囊的圆角矩形以弹簧动画展开到全屏，收起时反向缩回胶囊。
            if (keepPlayer) {
                PreparedPlayerLayer(preparing = { playerPreparing }) {
                    CompositionLocalProvider(LocalTabContentVisible provides state.detailStack.isEmpty()) {
                        PlayerExpandTransition(
                            progress = progressProvider,
                            sourceBounds = { capsuleBounds?.offsetBy(rootOrigin) },
                            sourceCornerRadiusPx = with(LocalDensity.current) { MiniPlayerCorner.toPx() },
                            sourceBezelPx = with(LocalDensity.current) { MiniPlayerBezel.toPx() },
                            active = { playerTransitionActive },
                            expectSource = trackDisplay != null,
                            yieldToCapsule = {
                                closingPlayer && progressProvider() <= CloseHandoffProgress
                            },
                            preparing = { playerPreparing },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            PlayerScreen(
                                state = state,
                                coverPagerState = coverPagerState,
                                lyricStyle = lyricStyle,
                                premeasuredLyricLayout = premeasuredLyricLayout,
                                onCoverBoundsChanged = { bounds ->
                                    if (bounds != playerCoverBounds) playerCoverBounds = bounds
                                },
                                onPageChanged = { page ->
                                    if (page != playerPage) playerPage = page
                                },
                                hideCover = { playerTransitionActive && capsuleCoverBounds != null },
                                backdropAlpha = backdropAlphaProvider,
                                chromeAlpha = effectiveChromeProgress,
                                coverDetailsAlpha = coverDetailsAlpha,
                                instantLyricsEntry = closingPlayer,
                                panelProgress = effectivePanelProgress,
                                lyricsCenterProgress = effectiveLyricsCenterProgress,
                                lyricsScaleProvider = lyricsScaleProvider,
                                containerCenterYProvider = containerCenterYProvider,
                                onRequestCollapse = requestCollapse,
                                pauseRhythm = { !ambientReady.value },
                                progressEnabled = { playerChromeSettledState.value },
                                viewportTransform = viewportTransformProvider,
                                // 歌词页预组合推迟到展开动画结束：它的首次组合也要几十毫秒
                                lyricsPrewarmSettled = { playerChromeSettledState.value },
                                onDismissDragStart = onDismissDragStart,
                                onDismissDragChange = onDismissDragChange,
                                onDismissDragEnd = onDismissDragEnd,
                                onDismissDragCancel = onDismissDragCancel,
                            )
                        }
                    }
                    PlayerCoverMorphHost(
                        enabled = { playerTransitionActive },
                        playerPage = { playerPage },
                        progress = progressProvider,
                        source = { capsuleCoverBounds?.offsetBy(rootOrigin) },
                        target = { playerCoverBounds?.offsetBy(rootOrigin) },
                        coverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl,
                    )
                }
            }

            // 详情层入场与退场动画期间内容未盖满屏幕，用一层拦截避免触摸穿透到播放页。
            if (detailTop != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial)
                                        .changes
                                        .forEach { it.consume() }
                                }
                            }
                        },
                )
            }

            // 详情层盖在播放页之上，返回只关闭详情
            // agents see: .agents/memories/codes/ui-App.md#详情层盖在播放页之上
            AnimatedVisibility(
                visible = detailTop != null,
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                    initialOffsetY = { fullHeight -> fullHeight },
                ) + fadeIn(tween(durationMillis = 180)),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = 0.92f,
                        stiffness = 420f,
                    ),
                    targetOffsetY = { fullHeight -> fullHeight },
                ) + fadeOut(tween(durationMillis = 200)),
                label = "detail",
            ) {
                when (detailToShow) {
                    is DetailPage.Artist -> ArtistDetailScreen(state = state)
                    is DetailPage.Album -> AlbumDetailScreen(state = state)
                    null -> Unit
                }
            }

            QueueSheet(state = state)

            ImportMusicSheet(state = state)
            LyricSearchSheet(state = state)
            MetadataMatchSheet(match = state.match, state = state)
            TrackEditDialog(edit = state.edit, state = state)
            LyricOffsetSheet(state = state)
            PlaylistPickerSheet(dialog = state.playlistDialog, state = state)
            PlaylistExportSheet(state = state)
            PlaylistNameDialog(
                dialog = state.playlistDialog,
                onNameChange = state::updatePlaylistName,
                onDescriptionChange = state::updatePlaylistDescription,
                onConfirm = state::savePlaylistName,
                onDismiss = state::closePlaylistDialog,
            )

            PushPanelSheet(state = state)
            IncomingPushSheet(state = state)
            LinkPairDialog(state = state)

            if (state.artistPicker.visible) {
                MediaActionSheet(
                    title = "选择艺术家",
                    subtitle = "这首歌有多位艺人",
                    coverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl,
                    onDismiss = { state.dismissArtistPicker() },
                    actions = state.artistPicker.artists.map { artist ->
                        MediaSheetAction(
                            label = artist.name,
                            icon = Icons.Rounded.Person,
                            onClick = { state.pickArtist(artist) },
                        )
                    },
                )
            }

            // 提示条放在底部浮动栏上方，避免遮住迷你播放条与导航。
            NoticeBarHost(
                message = notice,
                screen = state.screen,
                barsInset = bottomBarsInset,
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            // 新手引导位于最上层，首次启动自动显示，也可在设置中重新查看。
            AnimatedVisibility(
                visible = state.onboardingVisible,
                enter = fadeIn(tween(durationMillis = 240)),
                exit = fadeOut(tween(durationMillis = 200)),
                label = "onboarding",
            ) {
                OnboardingScreen(
                    onFinish = { state.finishOnboarding() },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            PerformanceOverlay(state = state)
        }
    }
}

/**
 * 取色与主题宿主：取色结果更新时只重组这一层及依赖主题与色相的内容。
 */
@Composable
private fun AppThemeHost(
    appearance: AppearanceSettings,
    coverUrl: String?,
    settled: () -> Boolean,
    window: WindowSize,
    content: @Composable () -> Unit,
) {
    // 换曲时需要重新计算整套 Material 颜色并触发全局重组，若发生在播放页展开动画中会掉帧。
    // 过渡结束后再更新主题取色
    // agents see: .agents/memories/codes/ui-Theme.md#静态模糊背景与换曲换色时机
    var appliedUrl by remember { mutableStateOf(coverUrl) }
    val latestSettled = rememberUpdatedState(settled)
    LaunchedEffect(coverUrl) {
        if (coverUrl == appliedUrl) return@LaunchedEffect
        // 启动时的首张封面没有已应用地址，立即应用；已有配色后再换封面才等待过渡稳定。
        if (appliedUrl != null) {
            snapshotFlow { latestSettled.value() }.first { it }
            // 再等待一小段稳定时间，让主题换色发生在没有动画的帧上，不占用入场收尾的渲染时间。
            delay(ThemeApplyIdleDelayMs)
        }
        appliedUrl = coverUrl
    }
    val palette = rememberArtworkPalette(appliedUrl)
    // 取色在后台完成时可能撞上过渡动画；等界面稳定后再换色，
    // 避免整套配色重算触发的全局重组打断动画。
    var appliedPalette by remember { mutableStateOf(palette) }
    LaunchedEffect(palette) {
        if (palette == appliedPalette) return@LaunchedEffect
        snapshotFlow { latestSettled.value() }.first { it }
        appliedPalette = palette
    }
    FollowTheme(appearance = appearance, artworkSeed = appliedPalette.seed) {
        CompositionLocalProvider(
            LocalArtworkPalette provides appliedPalette,
            LocalWindowSize provides window,
        ) {
            content()
        }
    }
}

/**
 * 播放页准备阶段的隔离层：覆盖层在隐藏状态下组合时置于分区壳下方并清空语义，
 * 既不会拦截胶囊与分区的触摸事件，也不会把隐藏控件暴露给无障碍服务。
 * 准备完成后标记翻转只重组这一层，不带动播放页整棵组合树。
 */
@Composable
private fun PreparedPlayerLayer(
    preparing: () -> Boolean,
    content: @Composable () -> Unit,
) {
    val hidden = preparing()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (hidden) -1f else 0f)
            .then(if (hidden) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        content()
    }
}

/**
 * 封面共享变形层的可见性隔离：页面切换只重组这一小块，不带动根组合重组。
 */
@Composable
private fun PlayerCoverMorphHost(
    enabled: () -> Boolean,
    playerPage: () -> PlayerPage,
    progress: () -> Float,
    source: () -> Rect?,
    target: () -> Rect?,
    coverUrl: String?,
) {
    if (!enabled() || playerPage() != PlayerPage.Cover) return
    val from = source() ?: return
    PlayerCoverMorph(
        progress = progress,
        source = from,
        target = target() ?: from,
        coverUrl = coverUrl,
        sourceCornerRadius = FollowRadius.medium,
        targetCornerRadius = FollowRadius.largeIncreased,
    )
}

/**
 * 播放队列面板。
 *
 * 与胶囊上方的迷你面板操作同一份队列，此处铺满高度并支持滚动。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(state: FollowAppState) {
    if (state.queuePanel != QueuePanel.Sheet) return

    val window = LocalWindowSize.current

    // 面板本身铺满底部，内容限制宽度并居中
    FollowSheet(
        onDismiss = { state.closeQueuePanel() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = FollowSheetTopShape,
    ) {
        SheetColumn(horizontalPadding = 16.dp, bottomPadding = 20.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "播放队列",
                    style = FollowTypeEmphasized.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { state.closeQueuePanel() }) { Text("完成") }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = window.sheetListMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                StateQueueList(state = state, maxRows = SheetQueueMaxRows)
            }
        }
    }
}

/** 底部提示条宿主：系统栏与底栏高度只在本组合内读取，变化时不重组外层内容。 */
@Composable
private fun NoticeBarHost(
    message: String?,
    screen: Screen,
    barsInset: State<Dp>,
    modifier: Modifier = Modifier,
) {
    NoticeBar(
        message = message,
        modifier = modifier
            .padding(horizontal = 24.dp)
            .padding(bottom = snackbarBottomInset(screen, barsInset.value) + 12.dp),
    )
}

/** 提示条需要避开的底部高度：分区页取实测的浮动栏高度，播放页取控制条高度。 */
@Composable
private fun snackbarBottomInset(screen: Screen, barsHeight: Dp): Dp {
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return if (screen is Screen.Player) navBarInset + PlayerControlsReserve else barsHeight
}

/** 分页页面的稳定键：页面保留在组合中，键必须能区分四个分区。 */
private fun tabScreenKey(screen: Screen): String = when (screen) {
    Screen.Library -> "tab-library"
    Screen.Trends -> "tab-trends"
    Screen.Stats -> "tab-stats"
    Screen.Settings -> "tab-settings"
    is Screen.PlaylistDetail -> "tab-playlist-${screen.playlistId}"
    Screen.Player -> "tab-player"
    Screen.FloatingLyrics -> "tab-floating-lyrics"
}

/** 根组合与迷你条各自只订阅用到的播放字段，避免无关快照变化带动整棵组合树重组。 */
@Immutable
private data class TrackDisplay(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
)

@Immutable
private data class PlaybackDisplay(
    val trackId: String?,
    val title: String,
    val artist: String,
    val coverUrl: String?,
)

@Composable
private fun selectPlaybackTrackId(state: FollowAppState): String? {
    val flow = remember(state) { state.playback.map { it.trackId }.distinctUntilChanged() }
    val trackId by flow.collectAsState(state.playback.value.trackId)
    return trackId
}

/** 队列面板与迷你队列共用同一组回调，避免两处逐项重复传参。 */
@Composable
private fun StateQueueList(
    state: FollowAppState,
    maxRows: Int?,
    rowColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    val trackId = selectPlaybackTrackId(state)
    QueueList(
        currentTrack = state.trackById(trackId),
        upcoming = state.upcomingQueue(),
        hiddenCount = state.hiddenFromQueue.size,
        queueMode = state.queueMode,
        onSelectQueueMode = { mode -> state.setQueueMode(mode) },
        onPlay = { track -> state.play(track) },
        onMove = { track, delta -> state.moveQueueItem(track, delta, commit = false) },
        onMoveCommitted = { state.commitQueueOrder() },
        onHide = { track -> state.hideFromQueue(track) },
        onRestoreHidden = { state.restoreQueue() },
        onDislike = if (state.queueMode == QueueMode.Radio) {
            { track -> state.dislikeRadioTrack(track) }
        } else {
            null
        },
        onRegenerate = { state.regenerateQueue() },
        generatedIds = state.queueGeneratedIds,
        rowColor = rowColor,
        maxRows = maxRows,
    )
}

@Composable
private fun MiniQueueContent(state: FollowAppState) {
    StateQueueList(state = state, maxRows = MiniQueueMaxRows, rowColor = Color.Transparent)
}

/**
 * 页面是否共用整窗环境色场。
 *
 * 四个分区与其下级页（歌单详情、悬浮歌词样式）都画在同一层色场上；
 * 播放页自带背景，不在此列。
 */
private fun Screen.hasAmbientBackdrop(): Boolean = when (this) {
    Screen.Library, Screen.Trends, Screen.Stats, Screen.Settings -> true
    is Screen.PlaylistDetail, Screen.FloatingLyrics -> true
    Screen.Player -> false
}

/** 底部导航可切换的四个分区。 */


@Composable
private fun TabContent(
    state: FollowAppState,
    screen: Screen,
) {
    when (screen) {
        Screen.Library -> LibraryScreen(state = state)

        Screen.Trends -> TrendsScreen(state = state)

        is Screen.PlaylistDetail -> PlaylistDetailScreen(state = state, playlistId = screen.playlistId)

        Screen.Stats -> StatsWall(state = state, onPlay = { picked -> state.play(picked) })

        Screen.Settings -> SettingsScreen(state = state, storage = state.storage)

        Screen.FloatingLyrics -> FloatingLyricsStyleScreen(state = state)

        // 播放页是全屏页面，不经过分区容器，此分支仅用于穷举所有情况。
        Screen.Player -> Unit
    }
}

/**
 * 歌单详情页的容器展开与收起。
 *
 * 容器按进度在「条目矩形」与整屏之间插值，只裁剪内容、不铺底色，背景直接透出整窗环境色场；
 * 封面由变形层从条目里的小图变形到详情页的大图，此时页内封面隐藏，避免同一张图出现两份。
 * 返回时同一套逻辑反向播放，缩回原来的条目。
 */
@Composable
private fun PlaylistMorphPage(
    state: FollowAppState,
    playlistId: String,
    origins: ExpandOrigins,
    morph: PlaylistMorph,
    expandFromRow: Boolean,
    collapsing: Boolean,
    origin: () -> Offset,
) {
    val coverUrl = remember(playlistId, state.library.playlists, state.library.tracks) {
        val playlist = state.playlistById(playlistId) ?: return@remember null
        val tracksById = state.library.tracks.associateBy { it.id }
        playlistCoverOf(playlist, tracksById)
    }
    // 动效协程要在组合之后才启动，这一帧先按起点绘制，避免先闪一下整屏
    val entryPending = expandFromRow && morph.shownId != playlistId
    val progress = { if (entryPending) 0f else morph.progress.value }
    val active = { entryPending || collapsing || morph.active }
    val source = {
        origins.source(playlistId)?.let { it.shifted(-origin()) }
    }
    val target = {
        origins.target(playlistId)?.let { it.shifted(-origin()) }
    }
    // 歌单页背景是透明的（透出整窗环境色场），容器只裁剪内容、不铺底色
    ExpandMorphLayer(
        progress = progress,
        source = source,
        active = active,
    ) {
        PlaylistDetailScreen(
            state = state,
            playlistId = playlistId,
            hideHeaderCover = active(),
        )
    }
    if (active()) {
        val from = source()?.coverBounds
        val to = target()?.bounds
        if (from != null && to != null && from.width > 0f && to.width > 0f) {
            ExpandCoverMorph(
                progress = progress,
                source = from,
                target = to,
                sourceCornerRadiusPx = source()?.coverCornerRadiusPx ?: 0f,
                targetCornerRadiusPx = target()?.cornerRadiusPx ?: 0f,
                coverUrl = coverUrl,
            )
        }
    }
}

/** 把根坐标里的矩形平移到内容区的局部坐标。 */
private fun ExpandSource.shifted(offset: Offset): ExpandSource = copy(
    bounds = bounds.translate(offset),
    coverBounds = coverBounds.translate(offset),
)

/** 歌单详情展开与收起的状态：是否在动画中、进度，以及画面上的歌单。 */
@Stable
private class PlaylistMorph {
    val progress = Animatable(1f)

    /** 动画进行中：容器按进度裁剪、页内封面由变形层接管。 */
    var active by mutableStateOf(false)

    /** 画在屏幕上的歌单 id；离开歌单详情后保留到收起动画结束，供那一帧继续绘制。 */
    var shownId by mutableStateOf<String?>(null)
}

/**
 * 底部导航与迷你播放条的容器。
 *
 * 两条控件叠加在内容之上，不占用布局空间：内容绘制到屏幕底部，
 * 控件未着色区域能透出后面的列表。列表的滚动余量由 [LocalBottomBarsInset] 给出。
 */
@Composable
private fun MainShell(
    state: FollowAppState,
    trackId: String?,
    capsulePresent: Boolean,
    capsuleEnterProgress: () -> Float,
    onBarsHeightChanged: (Dp) -> Unit,
    title: String,
    artist: String,
    coverUrl: String?,
    onCapsuleBoundsChanged: (Rect) -> Unit,
    onCapsuleCoverBoundsChanged: (Rect) -> Unit,
    hideMiniCapsule: () -> Boolean,
    lyricPeekActive: Boolean,
    lyricPeekAmount: () -> Float,
    capsuleElementReveal: () -> Float,
    capsuleProgressReveal: () -> Float,
    onNavigate: () -> Unit = {},
    onOpenDragStart: () -> Unit,
    onOpenDragChange: (Float) -> Unit,
    onOpenDragEnd: (Float) -> Unit,
    onOpenDragCancel: () -> Unit,
    content: @Composable (Screen) -> Unit,
) {
    // 播放页是全屏页面：过渡期间旧内容仍停在原分区，导航高亮也不能跳到播放页。
    val activeScreen = if (state.screen is Screen.Player) state.lastTabScreen else state.screen
    // 限宽约束写在填充尺寸之前
    // agents see: .agents/memories/codes/ui-App.md#平板限宽与断点
    val window = LocalWindowSize.current

    // 留白按底部两条控件的实测高度设置，迷你播放条收起后不再占用其高度。
    // 高度放在状态对象里不直接读值，系统栏 inset 与底部栏测量的变化不会重组整个分区壳。
    // agents see: .agents/memories/codes/ui-App.md#底栏高度与系统栏的订阅隔离
    val density = LocalDensity.current
    val barsHeight = remember { mutableStateOf(NavBarOnlyHeight) }

    // 歌单详情从条目展开、返回时收回条目：起点与进度只在绘制阶段读取，逐帧不触发重组
    // agents see: .agents/memories/codes/ui-ExpandMorph.md#与胶囊展开动效的关系
    val playlistOrigins = remember { ExpandOrigins() }
    val playlistMorph = remember { PlaylistMorph() }
    // 内容区在根坐标中的偏移：条目上报的矩形是根坐标，绘制层以内容区为原点
    var contentOrigin by remember { mutableStateOf(Offset.Zero) }
    val playlistScreenId = (activeScreen as? Screen.PlaylistDetail)?.playlistId
    val playlistShownId = playlistMorph.shownId
    // 刚切回分区的那一帧收起动画还没开始：仍要继续画歌单页、把列表压住，
    // 否则页面会消失一帧再出现，看起来像闪了一下
    val playlistCollapsing = playlistScreenId == null && playlistShownId != null
    // 是否从条目展开在组合期判定，首帧直接以条目大小参与绘制
    val expandFromRow = remember(playlistScreenId) {
        playlistScreenId != null &&
            playlistOrigins.hasPending(playlistScreenId) &&
            playlistOrigins.source(playlistScreenId) != null
    }
    val playlistEntering = expandFromRow && playlistShownId != playlistScreenId
    val playlistMorphActive = playlistEntering || playlistCollapsing || playlistMorph.active
    LaunchedEffect(playlistScreenId) {
        val progress = playlistMorph.progress
        if (playlistScreenId != null) {
            playlistMorph.shownId = playlistScreenId
            if (!expandFromRow) {
                // 从别处直接跳进歌单详情（比如导入后自动进入）时不播动效
                playlistMorph.active = false
                progress.snapTo(1f)
                return@LaunchedEffect
            }
            playlistOrigins.clearPending()
            playlistMorph.active = true
            progress.snapTo(0f)
            // 与播放页从胶囊展开同一套弹簧，大面积页面切换的观感保持一致
            progress.animateTo(1f, FollowMotion.slowSpatial)
            playlistMorph.active = false
        } else {
            // 离开歌单详情：有起点就缩回原来的条目，缩完再卸掉页面
            val leaving = playlistMorph.shownId ?: return@LaunchedEffect
            if (playlistOrigins.source(leaving) == null) {
                playlistMorph.shownId = null
                return@LaunchedEffect
            }
            playlistMorph.active = true
            progress.snapTo(1f)
            // 收起时长与播放页缩回胶囊一致
            progress.animateTo(0f, CloseViewportSpec)
            playlistMorph.active = false
            playlistMorph.shownId = null
        }
    }

    // 实测高度需要回传给根组合，提示条与列表留白使用同一个值。
    LaunchedEffect(barsHeight) {
        snapshotFlow { barsHeight.value }
            .distinctUntilChanged()
            .collect { height ->
                onBarsHeightChanged(height)
            }
    }

    CompositionLocalProvider(
        LocalBottomBarsInset provides barsHeight,
        LocalTabContentVisible provides (state.screen !is Screen.Player && state.detailStack.isEmpty()),
        LocalLinkCapsuleActive provides state.detailStack.isEmpty(),
        LocalExpandOrigins provides playlistOrigins,
    ) {
        // 滚动期间暂停环境色场的相位推进，把渲染时间留给内容，停止滚动一小段后再恢复。
        // 滚动信号通过容量为 1 的合并流传递，不在滚动帧上写 Compose 状态，避免宿主逐帧重组。
        val scrollActive = remember { mutableStateOf(false) }
        val scrollSignals = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        LaunchedEffect(Unit) {
            scrollSignals.collectLatest {
                scrollActive.value = true
                delay(AmbientScrollIdleMs)
                scrollActive.value = false
            }
        }
        val scrollWatcher = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y != 0f || available.x != 0f) scrollSignals.tryEmit(Unit)
                    return Offset.Zero
                }
            }
        }

        // 四个分区放在禁用滑动的分页中：访问过的页面保持组合，切换时只平移图层，
        // 禁止手势滑动是因为曲库页内部已有横向分页。分页状态提前到这里，
        // 环境色场要按它是否在动画中决定要不要暂停。
        val tabs = remember { listOf(Screen.Library, Screen.Trends, Screen.Stats, Screen.Settings) }
        val targetIndex = tabIndexOf(activeScreen).coerceIn(0, tabs.lastIndex)
        val tabPager = rememberPagerState(initialPage = targetIndex, pageCount = { tabs.size })

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .nestedScroll(scrollWatcher),
            contentAlignment = Alignment.TopCenter,
        ) {
            // 全局环境色场由四个分区共用同一层，切换分区时不会重建。
            // 歌单详情与悬浮歌词样式是分区的下级页，仍然透出同一层色场；
            // 播放页与详情层有自己的整屏内容或背景，此时停止相位推进，不在后台持续运行。
            // 分区切换动画期间也暂停：色场重绘与两页平移抢同一帧的渲染时间。
            AmbientBackdrop(
                paused = {
                    scrollActive.value ||
                        tabPager.isScrollInProgress ||
                        state.detailStack.isNotEmpty() ||
                        !state.screen.hasAmbientBackdrop()
                },
                rhythmEnabled = { state.appearance.backdropRhythmEnabled },
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(AmbientHeightFraction),
            )

            // 内容限宽居中：widthIn 必须放在 fillMaxSize 之前，
            // 否则最小约束已被占满，宽度无法收窄。
            Box(
                modifier = Modifier
                    .widthIn(max = window.contentMaxWidth)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .onGloballyPositioned { coordinates ->
                        val position = coordinates.positionInRoot()
                        if (position != contentOrigin) contentOrigin = position
                    },
            ) {
                // 访问过的分区保持组合不重建
                // agents see: .agents/memories/codes/ui-App.md#分区切页保留页面
                // 分区首次访问前只占位不组合，冷启动只构建当前分区，
                // 避免统计墙与设置列表参与首帧组合与换色重组。
                val visitedTabs = remember {
                    List(tabs.size) { index -> mutableStateOf(index == targetIndex) }
                }

                // 页面已在组合中，切换时只需平移与缩放，不会重新组合整屏。
                LaunchedEffect(targetIndex) {
                    if (targetIndex in visitedTabs.indices) {
                        visitedTabs[targetIndex].value = true
                    }
                    if (tabPager.currentPage != targetIndex) {
                        tabPager.animateScrollToPage(
                            page = targetIndex,
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                        )
                    }
                }

                // 分区页首次组合要几十毫秒，落在切换帧上就是一次明显卡顿。
                // 启动稳定后趁空闲把还没访问过的分区逐个预组合，切换时只剩平移图层。
                // 换色与换封面会让常驻分区一起重组，所以预热要等首帧与胶囊入场收尾之后再开始。
                // 分区首次访问的整页组合提前到空闲里做
                // agents see: .agents/memories/codes/ui-App.md#分区预组合
                LaunchedEffect(Unit) {
                    delay(TabPrewarmStartDelayMs)
                    for (index in tabs.indices) {
                        if (visitedTabs[index].value) continue
                        // 播放页展开、详情层与滚动期间不预热，避开动画帧
                        while (
                            scrollActive.value ||
                            state.screen is Screen.Player ||
                            state.detailStack.isNotEmpty()
                        ) {
                            delay(TabPrewarmRetryMs)
                        }
                        visitedTabs[index].value = true
                        withFrameNanos { }
                        delay(TabPrewarmGapMs)
                    }
                }

                // 非分区页（歌单详情、悬浮歌词样式）盖在分页之上画在同一块环境色场上，
                // 分页只跳过绘制、保持组合，返回后滚动位置原样接上。
                // 歌单详情的展开动效分两拍：分页元素先渐隐，详情页再从条目位置放大展开，
                // 收起时反向播放；动效期间分页保持绘制，靠 alpha 渐隐，不能整屏消失。
                val subPage = activeScreen.takeIf { it !in tabs }
                val playlistOnScreen = (subPage as? Screen.PlaylistDetail)?.playlistId
                    ?: playlistMorph.shownId
                val tabVisible = activeScreen in tabs || playlistMorphActive
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (playlistMorphActive) {
                                if (playlistEntering) 1f else expandMorphSourceAlpha(playlistMorph.progress.value)
                            } else {
                                1f
                            }
                        }
                        .drawWithContent { if (tabVisible) drawContent() },
                ) {
                    HorizontalPager(
                        state = tabPager,
                        userScrollEnabled = false,
                        beyondViewportPageCount = tabs.lastIndex,
                        modifier = Modifier.fillMaxSize(),
                        key = { index -> tabScreenKey(tabs[index]) },
                    ) { index ->
                        if (!visitedTabs[index].value) return@HorizontalPager
                        // 分页只做平移：整屏的 alpha 与缩放会强制离屏合成，
                        // 每帧多一次 1440×3216 的纹理拷贝，反而导致动画掉帧。
                        // 被播放页盖住或不在当前分区的页面停止由可见性驱动的动画与进度重绘。
                        CompositionLocalProvider(
                            LocalTabContentVisible provides (
                                state.screen !is Screen.Player &&
                                    state.detailStack.isEmpty() &&
                                    tabs[index] == activeScreen
                                ),
                            LocalLinkCapsuleActive provides (
                                state.detailStack.isEmpty() && tabs[index] == activeScreen
                                ),
                        ) {
                            content(tabs[index])
                        }
                    }
                }

                // 歌单详情等非分区页面盖在分页之上，返回后仍停在原来的分区页。
                if (subPage != null || playlistOnScreen != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent(PointerEventPass.Initial)
                                            .changes
                                            .forEach { it.consume() }
                                    }
                                }
                            },
                    )
                    if (playlistOnScreen != null) {
                        PlaylistMorphPage(
                            state = state,
                            playlistId = playlistOnScreen,
                            origins = playlistOrigins,
                            morph = playlistMorph,
                            expandFromRow = expandFromRow && playlistScreenId == playlistOnScreen,
                            collapsing = playlistCollapsing,
                            origin = { contentOrigin },
                        )
                    } else if (subPage != null) {
                        content(subPage)
                    }
                }
            }

            // 播放队列展开后，点击胶囊与队列之外的区域会收起队列。
            // 该层位于内容之上、底部胶囊与导航之下，不影响胶囊自身的交互。
            val queueExpanded = state.queuePanel == QueuePanel.Mini &&
                state.screen !is Screen.Player &&
                state.detailStack.isEmpty()
            if (queueExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { state.closeQueuePanel() })
                        },
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { size -> barsHeight.value = with(density) { size.height.toDp() } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 曲目必须能在曲库中找到，否则整条收起；用户点歌后 pending 曲目直接作为胶囊展示来源，
                // 冷启动入场从底部上滑并淡入，播放页展开等它稳定后再开始。
                // 播放页展开等胶囊入场稳定后开始
                // agents see: .agents/memories/codes/ui-App.md#冷启动展开动画的载体与帧预算
                if (capsulePresent) {
                    val enterHeightPx = with(density) { MiniPlayerCollapsedHeight.roundToPx() }
                    Box(
                        modifier = Modifier
                            // 位置动画使用布局偏移，使胶囊矩形随入场更新，展开时源矩形就是最终位置。
                            .offset {
                                val p = capsuleEnterProgress().coerceIn(0f, 1f)
                                IntOffset(0, ((1f - p) * enterHeightPx).roundToInt())
                            }
                            .graphicsLayer {
                                val p = capsuleEnterProgress().coerceIn(0f, 1f)
                                alpha = if (p >= 1f) {
                                    1f
                                } else {
                                    (p * CapsuleEnterMs / CapsuleEnterFadeMs).coerceIn(0f, 1f)
                                }
                            },
                    ) {
                        MiniPlayer(
                            state = state,
                            trackId = trackId,
                            title = title,
                            artist = artist,
                            coverUrl = coverUrl,
                            queueOpen = state.queuePanel == QueuePanel.Mini,
                            hideCapsule = hideMiniCapsule,
                            capsuleProgressPaint = {
                                state.screen !is Screen.Player && capsuleEnterProgress() >= 0.999f
                            },
                            lyricPeekActive = lyricPeekActive,
                            lyricPeekAmount = lyricPeekAmount,
                            lyricPeekLanded = { state.screen !is Screen.Player },
                            capsuleElementReveal = capsuleElementReveal,
                            capsuleProgressReveal = capsuleProgressReveal,
                            onCapsuleBoundsChanged = onCapsuleBoundsChanged,
                            onCapsuleCoverBoundsChanged = onCapsuleCoverBoundsChanged,
                            onOpenDragStart = onOpenDragStart,
                            onOpenDragChange = onOpenDragChange,
                            onOpenDragEnd = onOpenDragEnd,
                            onOpenDragCancel = onOpenDragCancel,
                            onOpen = { state.navigateTo(Screen.Player) },
                            onToggle = { Playback.controller.togglePlayPause() },
                            onToggleQueue = {
                                state.openQueuePanel(
                                    if (state.queuePanel == QueuePanel.Mini) QueuePanel.Hidden else QueuePanel.Mini,
                                )
                            },
                            queueContent = { MiniQueueContent(state) },
                            onOpenFullQueue = { state.openQueuePanel(QueuePanel.Sheet) },
                        )
                    }
                }

                FloatingNavBar(
                    current = activeScreen,
                    onSelect = { target ->
                        onNavigate()
                        state.navigateTo(target)
                    },
                )
            }
        }
    }
}

/** 把根坐标系中的矩形换算为根布局的本地坐标。 */
private fun Rect.offsetBy(origin: Offset): Rect = Rect(
    left = left - origin.x,
    top = top - origin.y,
    right = right - origin.x,
    bottom = bottom - origin.y,
)

/** 换曲后等过渡结束再多等一小段时间，避免主题换色落在入场动画收尾阶段。 */
private const val ThemeApplyIdleDelayMs = 400L

/** 过渡收尾后延迟启动控制面板的星尘律动，随后由粒子画布自行完成渐显。 */
private const val AmbientStartDelayMs = 120L

/**
 * 收起时容器视口与面板的动画规格：固定 240ms 完成，
 * 保证缩到胶囊后播放页覆盖层立即完全消失，不长时间阻挡列表、导航栏与胶囊点击。
 */
private val CloseViewportSpec: FiniteAnimationSpec<Float> =
    tween(durationMillis = 240, easing = EmphasizedEasing)

/** 收起进度低于此值时已与胶囊几乎重合，覆盖层隐藏并提前显示真实迷你胶囊，避免交接跳变。 */
private const val CloseHandoffProgress = 0.005f

/** 卡片页收起播放页前先快速返回封面页的时长，避免延迟落到收回到胶囊的跟手动画上。 */
private const val CoverReturnForCollapseMs = 100

/** 歌词页收成胶囊后只显示当前歌词的时长，随后淡入正常的胶囊元素。 */
private const val CapsuleLyricHoldMs = 1000L

/** 歌词与胶囊元素交叉淡变的时长。 */
private const val CapsuleLyricFadeMs = 320

/** 胶囊到位后控件渐显的时长，与进度底色的擦入动画分开设置，进度更慢。 */
private const val CapsuleElementRevealMs = 420

/** 胶囊进度底色自左向右缓慢擦入的动画规格，与播放页进度条使用同一曲线。 */
private val CapsuleProgressRevealSpec: FiniteAnimationSpec<Float> = tween(
    durationMillis = ProgressRevealMs,
    easing = ProgressRevealEasing,
)

/** 冷启动胶囊从底部滑入的时长与淡入时长。 */
private const val CapsuleEnterMs = 260

/** 入场动画单帧最多推进的时长；帧再慢也按这个步长走，保证整段滑入都能看到。 */
private const val CapsuleEnterMaxFrameMs = 24L

/** 入场的帧数上限，防止帧时间不前进时停在这里。 */
private const val CapsuleEnterMaxFrames = 180
private const val CapsuleEnterFadeMs = 180

/** 全局环境色场占屏幕高度的比例，只覆盖上部区域并向下淡出到 surface。 */
private const val AmbientHeightFraction = 0.62f

/** 停止滚动多久后恢复色场动画；过短会在惯性滑动收尾时反复启停，过长则恢复迟缓。 */
private const val AmbientScrollIdleMs = 260L

/** 分区预组合在启动后多久开始，留出首帧与胶囊入场的收尾时间。 */
private const val TabPrewarmStartDelayMs = 800L

/** 两个分区预组合之间的间隔，避免多页连续组合占满同一段空闲时间。 */
private const val TabPrewarmGapMs = 400L

/** 播放页或滚动占住渲染时，多久后重试预组合。 */
private const val TabPrewarmRetryMs = 400L

/** 仅有导航栏时底部占用的高度，首帧实测前用它估算。 */
private val NavBarOnlyHeight: Dp = 82.dp

/** 应用内提示的显示时长，足够读完一句话且不会长时间遮挡操作。 */
private const val NOTICE_DURATION_MS = 2_400L

/** 播放页控制区的近似高度，仅用于把提示条放在控制条上方。 */
private val PlayerControlsReserve: Dp = 120.dp
