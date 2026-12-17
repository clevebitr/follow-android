package dev.follow.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.follow.music.core.currentLineIndex
import dev.follow.music.player.Playback
import dev.follow.music.player.PlaybackState
import dev.follow.music.ui.components.CapsuleProgressBackground
import dev.follow.music.ui.components.CapsuleProgressFillAlpha
import dev.follow.music.ui.components.ProgressRevealEasing
import dev.follow.music.ui.components.ProgressRevealMs
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.MiniQueueMaxRows
import dev.follow.music.ui.components.NoticeBar
import dev.follow.music.ui.components.QueueList
import dev.follow.music.ui.components.SheetQueueMaxRows
import dev.follow.music.ui.floating.FloatingLyricsStyleScreen
import dev.follow.music.ui.lyrics.CapsuleLyricPeek
import dev.follow.music.ui.lyrics.LyricStyle
import dev.follow.music.ui.lyrics.LyricsMinScale
import dev.follow.music.ui.lyrics.currentLyricMainLineIndex
import dev.follow.music.ui.lyrics.rememberLyricFontFamily
import dev.follow.music.ui.library.LibraryScreen
import dev.follow.music.ui.library.PlaylistDetailScreen
import dev.follow.music.ui.library.ImportMusicSheet
import dev.follow.music.ui.library.PlaylistExportSheet
import dev.follow.music.ui.library.PlaylistNameDialog
import dev.follow.music.ui.platform.PlatformBackHandler
import dev.follow.music.ui.player.LyricOffsetSheet
import dev.follow.music.ui.player.LyricSearchSheet
import dev.follow.music.ui.player.MetadataMatchSheet
import dev.follow.music.ui.player.PlaylistPickerSheet
import dev.follow.music.ui.player.CapsuleBezelAlpha
import dev.follow.music.ui.player.CapsuleBorderAlpha
import dev.follow.music.ui.player.PlayerCoverMorph
import dev.follow.music.ui.player.PlayerExpandTransition
import dev.follow.music.ui.player.PlayerScreen
import dev.follow.music.ui.onboarding.OnboardingScreen
import dev.follow.music.ui.player.TrackEditDialog
import dev.follow.music.ui.settings.SettingsScreen
import dev.follow.music.ui.state.AppState
import dev.follow.music.ui.artist.AlbumDetailScreen
import dev.follow.music.ui.artist.ArtistDetailScreen
import dev.follow.music.ui.components.MediaActionSheet
import dev.follow.music.ui.components.MediaSheetAction
import dev.follow.music.ui.state.DetailPage
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.QueuePanel
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.stats.StatsWall
import dev.follow.music.ui.trends.TrendsScreen
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.ui.theme.AmbientBackdrop
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowShapes
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.rememberArtworkPalette
import dev.follow.music.ui.theme.WindowSize
import dev.follow.music.ui.theme.windowSizeOf
import androidx.compose.ui.platform.LocalFontFamilyResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import kotlin.math.abs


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

    // 底部两条控件的实测高度；迷你播放条收起后，提示条与列表留白按该高度调整。
    var bottomBarsHeight by remember { mutableStateOf(NavBarOnlyHeight) }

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
    val capsuleEnter = remember { Animatable(if (trackDisplay != null) 1f else 0f) }
    LaunchedEffect(trackDisplay != null) {
        val present = trackDisplay != null
        capsulePresent = present
        if (!present) {
            if (capsuleEnter.value != 0f) capsuleEnter.snapTo(0f)
        } else if (!playerVisible && capsuleEnter.value < 0.999f) {
            capsuleEnter.animateTo(1f, tween(durationMillis = CapsuleEnterMs, easing = EmphasizedEasing))
        }
    }
    var keepPlayer by remember { mutableStateOf(playerVisible) }
    var playerTransitionActive by remember { mutableStateOf(false) }
    val playerProgress = remember { Animatable(0f) }
    val ambientReady = remember { mutableStateOf(false) }
    var playerPage by remember { mutableIntStateOf(0) }
    var requestedPlayerPage by remember { mutableStateOf<Int?>(null) }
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
    var dismissDragProgrammatic by remember { mutableStateOf(false) }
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
        if (playerPage != PlayerPageLyrics) {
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
        requestedPlayerPage = null
        dismissDragActive = false
        dismissDragProgrammatic = false
        closingPlayer = false
    }

    suspend fun runCloseSequence() {
        if (closingPlayer || !keepPlayer) return
        closingPlayer = true
        coverContentProgress.snapTo(0f)
        val initialPage = playerPage
        val lyricMode = initialPage == PlayerPageLyrics || initialPage == PlayerPageStats

        // 统计页先切换到歌词页，再开始退出过渡。
        if (initialPage == PlayerPageStats) {
            requestedPlayerPage = PlayerPageLyrics
            coroutineScope {
                launch { chromeProgress.animateTo(0f, FollowMotion.defaultEffects) }
                var frames = 0
                while (playerPage != PlayerPageLyrics && frames < 180) {
                    withFrameNanos { }
                    frames++
                }
                // 切页为瞬间切换，再等两帧让歌词页定位到当前句并上报锚点，
                // 避免收起动画沿用歌词入场的位移，导致页面残留无关歌词。
                repeat(2) { withFrameNanos { } }
            }
            requestedPlayerPage = null
        }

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
        state.back()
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
        state.back()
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
                state.back()
            }
        } else if (!closingPlayer && keepPlayer) {
            // 打开动画正在播放时取消它，避免两套动画同时修改同一批状态。
            openingJob.value?.cancel()
            openingJob.value = null
            transitionScope.launch { runCloseSequence() }
        }
    }

    // 等待播放页封面测量并稳定一帧，避免 inset 与字体尚未到位使目标位置偏移。
    suspend fun waitForPlayerCoverBounds() {
        var guardFrames = 0
        var lastBounds: Rect? = null
        var stableFrames = 0
        while ((stableFrames < 1 || playerCoverBounds == null) && guardFrames < 18) {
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
                    // 真实胶囊也不入场，等首帧布局稳定后再让胶囊滑入。
                    playerPreparing = true
                    keepPlayer = true
                    playerPage = PlayerPageCover
                    playerCoverBounds = null
                    panelProgress.snapTo(0f)
                    chromeProgress.snapTo(0f)
                    coverContentProgress.snapTo(1f)
                    lyricsCenterProgress.snapTo(0f)
                    closingPlayer = false
                    dragProgress.floatValue = -1f
                    playerProgress.snapTo(0f)
                    waitForPlayerCoverBounds()
                    // 首帧组合与测量完成后再让胶囊滑入，入场帧只包含位移与淡变。
                    capsuleEnter.animateTo(1f, tween(durationMillis = CapsuleEnterMs, easing = EmphasizedEasing))
                    withFrameNanos { }
                }
                keepPlayer = true
                // 手势拖拽已建立过渡层时只需收尾；点击或通知打开则从胶囊开始完整过渡。
                if (!playerTransitionActive) {
                    playerPage = PlayerPageCover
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

    PlatformBackHandler(
        enabled = !state.onboardingVisible && (
            state.screen !is Screen.Library || overlayVisible ||
                state.detailStack.isNotEmpty() || state.artistPicker.visible
            ),
    ) {
        when {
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
            playerPage = PlayerPageCover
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
            if (playerPage == PlayerPageStats) {
                dismissDragProgrammatic = true
                openingJob.value?.cancel()
                openingJob.value = null
                transitionScope.launch { runCloseSequence() }
            } else {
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
    }
    val onDismissDragChange: (Float) -> Unit = { downPx ->
        if (dismissDragActive && !closingPlayer) {
            dragProgress.floatValue = (1f - downPx / dragRangePx()).coerceIn(0f, 1f)
        }
    }
    val onDismissDragEnd: (Float) -> Unit = { velocityDownPxPerSec ->
        if (dismissDragProgrammatic) {
            dismissDragProgrammatic = false
        } else if (dismissDragActive && !closingPlayer) {
            val lyricMode = playerPage == PlayerPageLyrics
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
        if (dismissDragProgrammatic) {
            dismissDragProgrammatic = false
        } else if (dismissDragActive && !closingPlayer) {
            val lyricMode = playerPage == PlayerPageLyrics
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

    AppThemeHost(
        appearance = state.appearance,
        coverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl,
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
                // 分区壳常驻，播放页叠在它上面：收起时下方页面保持原状，
                // 动画不会被整屏内容的重新组合打断。
                MainShell(
                    state = state,
                    trackId = trackDisplay?.id,
                    capsulePresent = capsulePresent,
                    capsuleEnterProgress = { capsuleEnter.value },
                    onBarsHeightChanged = { height -> bottomBarsHeight = height },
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
                                    requestedPage = requestedPlayerPage,
                                    pauseRhythm = { !ambientReady.value },
                                    progressEnabled = { playerChromeSettledState.value },
                                    lyricsPrewarmSettled = {
                                        playerChromeSettledState.value && !playerPreparing
                                    },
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
                NoticeBar(
                    message = notice,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp)
                        .padding(bottom = snackbarBottomInset(state.screen, bottomBarsHeight) + 12.dp),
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
    FollowTheme(appearance = appearance, artworkSeed = palette.seed) {
        CompositionLocalProvider(
            LocalArtworkPalette provides palette,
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
    playerPage: () -> Int,
    progress: () -> Float,
    source: () -> Rect?,
    target: () -> Rect?,
    coverUrl: String?,
) {
    if (!enabled() || playerPage() != PlayerPageCover) return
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

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = state.trackById(selectPlaybackTrackId(state))
    val window = LocalWindowSize.current

    ModalBottomSheet(
        onDismissRequest = { state.closeQueuePanel() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = FollowRadius.extraLarge, topEnd = FollowRadius.extraLarge),
    ) {
        // 面板本身铺满底部，内容限制宽度并居中
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = window.sheetMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
        ) {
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
                QueueList(
                    currentTrack = current,
                    upcoming = state.upcomingQueue(),
                    hiddenCount = state.hiddenFromQueue.size,
                    onPlay = { track -> state.play(track) },
                    onMove = { track, delta -> state.moveQueueItem(track, delta, commit = false) },
                    onMoveCommitted = { state.commitQueueOrder() },
                    onHide = { track -> state.hideFromQueue(track) },
                    onRestoreHidden = { state.restoreQueue() },
                    onRegenerate = { state.regenerateQueue() },
                    maxRows = SheetQueueMaxRows,
                )
            }
        }
    }
}

/** 提示条需要避开的底部高度：分区页取实测的浮动栏高度，播放页取控制条高度。 */
@Composable
private fun snackbarBottomInset(screen: Screen, barsHeight: Dp): Dp {
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return if (screen is Screen.Player) navBarInset + PlayerControlsReserve else barsHeight
}

/** 分页页面的稳定键：页面保留在组合中，键必须能区分四个分区。 */
private fun tabScreenKey(screen: Screen): String = "tab-${screen::class.simpleName}"


/** 根组合与迷你条各自只订阅用到的播放字段，避免无关快照变化带动整棵组合树重组。 */
@Immutable
private data class TrackDisplay(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
)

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

/** 胶囊切歌过渡与播放页使用相同的淡入淡出节奏，封面以轻微放大入场。 */
private fun miniCoverTransition(): ContentTransform {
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

private fun miniTextTransition(): ContentTransform {
    val enter = fadeIn(
        animationSpec = tween(durationMillis = 240, delayMillis = 60, easing = FastOutSlowInEasing),
    )
    val exit = fadeOut(
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
    )
    return enter togetherWith exit
}

@Immutable
private data class PlaybackDisplay(
    val trackId: String?,
    val title: String,
    val artist: String,
    val coverUrl: String?,
)

@Composable
private fun selectMiniPlaying(state: FollowAppState): Boolean {
    val flow = remember(state) { state.playback.map { it.isPlaying }.distinctUntilChanged() }
    val isPlaying by flow.collectAsState(state.playback.value.isPlaying)
    return isPlaying
}

@Composable
private fun selectPlaybackTrackId(state: FollowAppState): String? {
    val flow = remember(state) { state.playback.map { it.trackId }.distinctUntilChanged() }
    val trackId by flow.collectAsState(state.playback.value.trackId)
    return trackId
}

@Composable
private fun MiniQueueContent(state: FollowAppState) {
    val trackId = selectPlaybackTrackId(state)
    QueueList(
        currentTrack = state.trackById(trackId),
        upcoming = state.upcomingQueue(),
        hiddenCount = state.hiddenFromQueue.size,
        onPlay = { track -> state.play(track) },
        onMove = { track, delta -> state.moveQueueItem(track, delta, commit = false) },
        onMoveCommitted = { state.commitQueueOrder() },
        onHide = { track -> state.hideFromQueue(track) },
        onRestoreHidden = { state.restoreQueue() },
        onRegenerate = { state.regenerateQueue() },
        rowColor = Color.Transparent,
        maxRows = MiniQueueMaxRows,
    )
}

/** 底部导航可切换的四个分区。 */
private fun tabIndexOf(screen: Screen): Int = when (screen) {
    // 歌单是曲库的下级页面，导航高亮跟随曲库分区。
    is Screen.Library, is Screen.PlaylistDetail -> 0
    is Screen.Trends -> 1
    is Screen.Stats -> 2
    is Screen.Settings -> 3
    else -> 0
}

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
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    var barsHeight by remember { mutableStateOf(navBarInset + NavBarOnlyHeight) }

    // 实测高度需要回传给根组合，提示条与列表留白使用同一个值。
    LaunchedEffect(barsHeight) { onBarsHeightChanged(barsHeight) }

    CompositionLocalProvider(
        LocalBottomBarsInset provides barsHeight,
        LocalTabContentVisible provides (state.screen !is Screen.Player && state.detailStack.isEmpty()),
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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .nestedScroll(scrollWatcher),
            contentAlignment = Alignment.TopCenter,
        ) {
            // 全局环境色场由四个分区共用同一层，切换分区时不会重建。
            // 播放页、下级页面与详情页有自己的整屏内容或背景，此时停止相位推进，不在后台持续运行。
            AmbientBackdrop(
                paused = {
                    scrollActive.value ||
                        state.detailStack.isNotEmpty() ||
                        (state.screen != Screen.Library &&
                            state.screen != Screen.Trends &&
                            state.screen != Screen.Stats &&
                            state.screen != Screen.Settings)
                },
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
                    .statusBarsPadding(),
            ) {
                // 四个分区放在禁用滑动的分页中：访问过的页面保持组合，切换时只平移图层，禁止手势滑动是因为曲库页内部已有横向分页。
                // 访问过的分区保持组合不重建
                // agents see: .agents/memories/codes/ui-App.md#分区切页保留页面
                val tabs = remember { listOf(Screen.Library, Screen.Trends, Screen.Stats, Screen.Settings) }
                val targetIndex = tabIndexOf(activeScreen).coerceIn(0, tabs.lastIndex)
                val tabPager = rememberPagerState(initialPage = targetIndex, pageCount = { tabs.size })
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
                    ) {
                        content(tabs[index])
                    }
                }

                // 歌单详情等非分区页面盖在分页之上，返回后仍停在原来的分区页。
                if (activeScreen !in tabs) {
                    content(activeScreen)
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
                    .onSizeChanged { size -> barsHeight = with(density) { size.height.toDp() } },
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
private const val CapsuleEnterFadeMs = 180

/** 把渐显总进度映射到指定子阶段，区间外取 0 或 1。 */
private fun revealPhase(reveal: Float, start: Float, end: Float): Float =
    ((reveal.coerceIn(0f, 1f) - start) / (end - start)).coerceIn(0f, 1f)


/**
 * 歌词句间切换：时间前进时旧句向上滑出、新句从下方滑入，后退时方向相反。
 * 长按进度气泡与胶囊上的歌词预览共用此过渡，两处换句动画一致。
 */
private fun lyricSwapTransition(forward: Boolean): ContentTransform {
    val enter = slideInVertically(animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) {
        height -> if (forward) height / 2 else -height / 2
    } + fadeIn(tween(160))
    val exit = slideOutVertically(animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) {
        height -> if (forward) -height / 2 else height / 2
    } + fadeOut(tween(120))
    return enter togetherWith exit
}

/** 与换句滑入滑出使用同一动画参数的尺寸过渡，两处歌词换句共用。 */
private fun lyricSwapSizeTransform(): SizeTransform {
    val size = spring<IntSize>(dampingRatio = 0.9f, stiffness = 420f)
    return SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> size })
}

/** 全局环境色场占屏幕高度的比例，只覆盖上部区域并向下淡出到 surface。 */
private const val AmbientHeightFraction = 0.62f

/** 停止滚动多久后恢复色场动画；过短会在惯性滑动收尾时反复启停，过长则恢复迟缓。 */
private const val AmbientScrollIdleMs = 260L

/** 仅有导航栏时底部占用的高度，首帧实测前用它估算。 */
private val NavBarOnlyHeight: Dp = 82.dp

/** 应用内提示的显示时长，足够读完一句话且不会长时间遮挡操作。 */
private const val NOTICE_DURATION_MS = 2_400L

/** 播放页控制区的近似高度，仅用于把提示条放在控制条上方。 */
private val PlayerControlsReserve: Dp = 120.dp

// 迷你播放条只显示当前曲目与播放键
// agents see: .agents/memories/codes/ui-App.md#迷你播放条的信息来源
/**
 * 迷你播放条。
 *
 * 与导航栏同宽的悬浮胶囊，自身不铺底色，只描一圈淡色边框。
 * 已播放部分用低透明度的强调色填充，未播放部分透出下方的列表，
 * 因此它叠在内容之上，不使用整行填色的背景。
 */
@Composable
private fun MiniPlayer(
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
                                    transitionSpec = { miniCoverTransition().using(SizeTransform(clip = false)) },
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
                                    transitionSpec = { miniTextTransition().using(SizeTransform(clip = false)) },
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

/** 长按调整进度时气泡中的一句歌词。 */
private data class ScrubLyricLine(
    val index: Int,
    val text: String,
    val translation: String?,
    val active: Boolean,
    val past: Boolean,
)

/** 气泡显示的三句歌词窗口，当前句居中，前后各一句作为上下文。 */
private data class ScrubLyricWindow(
    val currentIndex: Int,
    val lines: List<ScrubLyricLine>,
)

/**
 * 长按调整进度时的提示气泡。
 *
 * 布局与胶囊同宽并在两侧内缩 12dp。歌词沿用歌词页的排版与层次：
 * 当前句加粗并使用主色，前后句按距离降低透明度、缩小并轻微模糊，长句自动折行。
 * 换句按时间方向滑入滑出，气泡高度使用弹簧过渡，底部固定在胶囊上方。
 */
@Composable
private fun ScrubBubble(
    window: ScrubLyricWindow,
    timeText: String,
    canceled: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
            alpha = if (canceled) 0.62f else 0.96f,
        ),
        border = BorderStroke(
            1.dp,
            if (canceled) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            },
        ),
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (window.lines.isEmpty()) {
                Text(
                    text = "暂无歌词",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                AnimatedContent(
                    targetState = window,
                    transitionSpec = {
                        lyricSwapTransition(targetState.currentIndex >= initialState.currentIndex)
                            .using(lyricSwapSizeTransform())
                    },
                    label = "scrub-lyric",
                    modifier = Modifier.graphicsLayer {
                        alpha = if (canceled) 0.5f else 1f
                    },
                ) { target ->
                    ScrubLyricColumn(lines = target.lines)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                )
                if (canceled) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "松开取消",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/** 气泡中的歌词窗口，字体、字重、译文与明暗层次均取自 [LyricStyle]。 */
@Composable
private fun ScrubLyricColumn(lines: List<ScrubLyricLine>) {
    val fontFamily = rememberLyricFontFamily()
    val style = remember(fontFamily) { LyricStyle.Default.copy(fontFamily = fontFamily) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ScrubLyricGap),
    ) {
        lines.forEach { line ->
            val alpha = when {
                line.active -> 1f
                line.past -> style.pastAlpha
                else -> style.futureAlpha
            }
            val blur = if (line.active) 0.dp else style.inactiveBlur
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        this.alpha = alpha
                        val scale = if (line.active) 1f else style.inactiveScale
                        scaleX = scale
                        scaleY = scale
                        translationY = if (line.active) -2.dp.toPx() else 0f
                    }
                    .then(if (blur > 0.dp) Modifier.blur(blur) else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = line.text,
                    style = TextStyle(
                        fontFamily = style.fontFamily,
                        fontSize = style.fontSize,
                        lineHeight = style.lineHeight,
                        fontWeight = if (line.active) style.activeWeight else style.inactiveWeight,
                    ),
                    color = if (line.active) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                line.translation?.let { translation ->
                    Spacer(Modifier.height(style.translationGap))
                    Text(
                        text = translation,
                        style = TextStyle(
                            fontFamily = style.fontFamily,
                            fontSize = style.translationFontSize,
                            lineHeight = style.translationLineHeight,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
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
private val MiniPlayerBezel: Dp = 4.dp

/** 迷你播放条折叠时的外胶囊高度，比导航栏更高，为内部元素留出放大空间。 */
private val MiniPlayerCollapsedHeight: Dp = 80.dp

/** 折叠行高度：外胶囊高度减去上下两侧的包边宽度。 */
private val MiniPlayerRowHeight: Dp = MiniPlayerCollapsedHeight - MiniPlayerBezel * 2

/** 展开后的外胶囊高度，队列区可显示三行多一点。 */
private val MiniPlayerExpandedHeight: Dp = 340.dp

/** 下滑拖动时，拖动进度的前 1/4 用于完成歌词视口高度居中。 */
private const val LyricsCenterLeadFactor = 4f

/** 播放页三个页面的下标：封面、歌词、统计。 */
private const val PlayerPageCover = 0
private const val PlayerPageLyrics = 1
private const val PlayerPageStats = 2

/** 胶囊上滑与播放页下滑的拖动行程为屏幕高度的 0.4 倍，拖完可将容器展开到全屏或收拢回胶囊。 */
private const val OpenDragRangeFraction = 0.4f

/** 松手时判断展开或收起是否完成的进度阈值与速度阈值。 */
private const val OpenDragCompleteProgress = 0.28f
private const val DismissCompleteProgress = 0.72f
private const val DragCompleteVelocityPxPerSec = 900f

/** 胶囊圆角：折叠时等于外胶囊高度的一半，展开后仍保持圆角面板。 */
private val MiniPlayerCorner: Dp = 40.dp

/** 长按调整进度时上滑取消的阈值。 */
private val ScrubCancelThreshold: Dp = 48.dp

/** 进度气泡与胶囊之间的间距。 */
private val ScrubBubbleGap: Dp = 10.dp

/** 气泡中相邻歌词之间的距离，比歌词页略小，避免气泡过高。 */
private val ScrubLyricGap: Dp = 10.dp

/**
 * 悬浮胶囊导航。
 *
 * 四个入口平分宽度，图标在上、文字在下，选中时只改变颜色与底色。歌单并入曲库，不单独列出。
 * 不设置宽度动画，切换时不会挤开相邻项，也不会逐帧重排整条导航。
 */
@Composable
private fun FloatingNavBar(
    current: Screen,
    onSelect: (Screen) -> Unit,
) {
    val items = listOf(
        NavEntry(Screen.Library, "曲库", Icons.Rounded.LibraryMusic),
        NavEntry(Screen.Trends, "趋势", Icons.Rounded.LocalFireDepartment),
        NavEntry(Screen.Stats, "统计", Icons.Rounded.Insights),
        NavEntry(Screen.Settings, "设置", Icons.Rounded.Settings),
    )
    val currentIndex = tabIndexOf(current)
    val window = LocalWindowSize.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CapsuleShape,
        shadowElevation = 2.dp,
        modifier = Modifier
            .widthIn(max = window.barsMaxWidth)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, entry ->
                NavItem(
                    entry = entry,
                    selected = index == currentIndex,
                    onClick = { onSelect(entry.screen) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private data class NavEntry(
    val screen: Screen,
    val label: String,
    val icon: ImageVector,
)

@Composable
private fun NavItem(
    entry: NavEntry,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
        label = "nav-container",
    )
    val content by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
        label = "nav-content",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.1f else 1f,
        animationSpec = spring(dampingRatio = FollowMotion.FAST_SPATIAL_DAMPING, stiffness = FollowMotion.FAST_SPATIAL_STIFFNESS),
        label = "nav-icon",
    )

    Column(
        modifier = modifier
            .height(58.dp)
            .clip(FollowShapes.extraLarge)
            .background(container)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = entry.label,
            tint = content,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1,
        )
    }
}
