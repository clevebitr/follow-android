package dev.follow.music.ui.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.core.QueueMode
import dev.follow.music.player.Playback
import dev.follow.music.data.DesktopPanelStore
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.ui.artist.AlbumDetailScreen
import dev.follow.music.ui.artist.ArtistDetailScreen
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.components.FollowSheetTopShape
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.MediaActionSheet
import dev.follow.music.ui.components.MediaSheetAction
import dev.follow.music.ui.components.NoticeBar
import dev.follow.music.ui.components.QueueList
import dev.follow.music.ui.components.SheetColumn
import dev.follow.music.ui.components.SheetQueueMaxRows
import dev.follow.music.ui.components.tabIndexOf
import dev.follow.music.ui.debug.PerformanceOverlay
import dev.follow.music.ui.floating.FloatingLyricsStyleScreen
import dev.follow.music.ui.library.ImportMusicSheet
import dev.follow.music.ui.library.IncomingPushSheet
import dev.follow.music.ui.library.LibraryScreen
import dev.follow.music.ui.library.PlaylistDetailScreen
import dev.follow.music.ui.library.PlaylistExportSheet
import dev.follow.music.ui.library.PlaylistNameDialog
import dev.follow.music.ui.library.PushPanelSheet
import dev.follow.music.ui.link.LanLinkCapsule
import dev.follow.music.ui.link.LinkPanelContent
import dev.follow.music.ui.link.LinkPairDialog
import dev.follow.music.ui.onboarding.OnboardingScreen
import dev.follow.music.ui.player.LyricOffsetSheet
import dev.follow.music.ui.player.LyricSearchSheet
import dev.follow.music.ui.player.MetadataMatchSheet
import dev.follow.music.ui.player.PlaylistPickerSheet
import dev.follow.music.ui.player.TrackEditDialog
import dev.follow.music.ui.settings.SettingsScreen
import dev.follow.music.ui.state.AppState
import dev.follow.music.ui.state.DetailPage
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.QueuePanel
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.state.back
import dev.follow.music.ui.state.closeEditTrack
import dev.follow.music.ui.state.closeLyricOffsetPanel
import dev.follow.music.ui.state.closeLinkPanel
import dev.follow.music.ui.state.closeLyricSearch
import dev.follow.music.ui.state.closeMatch
import dev.follow.music.ui.state.closePlaylistDialog
import dev.follow.music.ui.state.commitQueueOrder
import dev.follow.music.ui.state.closeQueuePanel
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
import dev.follow.music.ui.state.refreshStorage
import dev.follow.music.ui.state.regenerateQueue
import dev.follow.music.ui.state.restoreQueue
import dev.follow.music.ui.state.savePlaylistName
import dev.follow.music.ui.state.setAppForeground
import dev.follow.music.ui.state.dislikeRadioTrack
import dev.follow.music.ui.state.setQueueMode
import dev.follow.music.ui.state.toggleLinkPanel
import dev.follow.music.ui.state.submitInput
import dev.follow.music.ui.state.updatePlaylistDescription
import dev.follow.music.ui.state.updatePlaylistName
import dev.follow.music.ui.state.upcomingQueue
import dev.follow.music.ui.stats.StatsWall
import dev.follow.music.ui.theme.AmbientBackdrop
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.WindowSize
import dev.follow.music.ui.theme.rememberArtworkPalette
import dev.follow.music.ui.theme.windowSizeOf
import dev.follow.music.ui.trends.TrendsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 左侧导航栏宽度。 */
private val DesktopNavRailWidth: Dp = 88.dp

/** 内容区最大宽度，宽屏时居中留白，列表行与正文不会过长。 */
private val DesktopContentMaxWidth: Dp = 1120.dp

/** 播放面板宽度的上下限；默认按窗口宽度比例取值，用户可拖动左侧手柄调整。 */
private val DesktopPlayerPanelMinWidth: Dp = 420.dp
private val DesktopPlayerPanelMaxWidth: Dp = 760.dp

/** 内容区保留的最小宽度，面板加宽时不能把内容区挤得比这更窄。 */
private val DesktopContentMinWidth: Dp = 360.dp

/** 环境色场高度占窗口的比例，与分区页保持一致。 */
private const val DesktopAmbientHeightFraction = 0.62f

/** 提示条显示时长。 */
private const val DesktopNoticeDurationMs = 2_400L

/** 播放状态摘要，只包含播放条与面板需要的展示字段。 */
@Immutable
internal data class DesktopPlaybackDisplay(
    val trackId: String?,
    val title: String,
    val artist: String,
    val coverUrl: String?,
)

/** 曲目展示快照，优先取曲库记录，播放快照作为后备。 */
@Immutable
internal data class DesktopTrackDisplay(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
)

/**
 * 桌面端根组合：主题宿主、窗口尺寸与共享层状态在这里接入。
 *
 * 与 Android 的 [dev.follow.music.App] 共用同一份状态与业务逻辑，
 * 布局换成左侧导航栏、底部播放条与可展开的右侧播放面板。
 */
@Composable
fun DesktopApp(
    sharedText: String? = null,
    onSharedTextConsumed: () -> Unit = {},
    sharedPlaylistText: String? = null,
    onSharedPlaylistTextConsumed: () -> Unit = {},
    openPlayerRequest: Boolean = false,
    onOpenPlayerConsumed: () -> Unit = {},
    /** 窗口标题栏插槽：桌面端传入自定义标题栏，Android 端不使用。 */
    titleBar: @Composable () -> Unit = {},
) {
    val state = remember { AppState.get() }

    val displayFlow = remember(state) {
        state.playback
            .map { DesktopPlaybackDisplay(it.trackId, it.title, it.artist, it.coverUrl) }
            .distinctUntilChanged()
    }
    val displayPlayback by displayFlow.collectAsState(
        DesktopPlaybackDisplay(
            trackId = state.playback.value.trackId,
            title = state.playback.value.title,
            artist = state.playback.value.artist,
            coverUrl = state.playback.value.coverUrl,
        ),
    )
    val trackDisplay by remember(state, displayPlayback.trackId) {
        derivedStateOf {
            val current = state.displayedTrack(displayPlayback.trackId)
            if (current == null) {
                null
            } else {
                DesktopTrackDisplay(
                    id = current.id,
                    title = current.title,
                    artist = current.displayArtist,
                    coverUrl = current.coverUrl,
                )
            }
        }
    }

    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state) {
        state.notices.collect { message -> notice = message }
    }
    LaunchedEffect(Unit) { state.setAppForeground(true) }
    DisposableEffect(Unit) {
        onDispose { state.setAppForeground(false) }
    }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(DesktopNoticeDurationMs)
        notice = null
    }

    // 分享文本、歌单文件与外部入口要等曲库读入后再处理，避免导入结果被随后读回的旧曲库覆盖。
    LaunchedEffect(sharedText, state.bootLoaded) {
        val text = sharedText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (!state.bootLoaded) return@LaunchedEffect
        state.submitInput(text)
        onSharedTextConsumed()
    }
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
    LaunchedEffect(state.screen) {
        if (state.screen is Screen.Settings) state.refreshStorage()
    }
    // 上次开启悬浮歌词时随应用启动恢复，与 Android 入口保持一致。
    LaunchedEffect(state.bootLoaded) {
        if (!state.bootLoaded) return@LaunchedEffect
        if (state.floatingLyrics.enabled && FloatingLyricsHost.overlayPermissionGranted()) {
            FloatingLyricsHost.start()
        }
    }

    val container = LocalWindowInfo.current.containerDpSize
    val window = remember(container) { windowSizeOf(container) }
    val coverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl
    val palette = rememberArtworkPalette(coverUrl)

    FollowTheme(appearance = state.appearance, artworkSeed = palette.seed) {
        CompositionLocalProvider(
            LocalArtworkPalette provides palette,
            LocalWindowSize provides window,
            LocalDesktopLayout provides true,
        ) {
            DesktopShell(
                state = state,
                window = window,
                displayPlayback = displayPlayback,
                trackDisplay = trackDisplay,
                notice = notice,
                titleBar = titleBar,
            )
        }
    }
}

@Composable
private fun DesktopShell(
    state: FollowAppState,
    window: WindowSize,
    displayPlayback: DesktopPlaybackDisplay,
    trackDisplay: DesktopTrackDisplay?,
    notice: String?,
    titleBar: @Composable () -> Unit,
) {
    var playerExpanded by remember { mutableStateOf(false) }
    // 用户手动拖动调整过的面板宽度；为空时按窗口宽度比例计算默认宽度。
    var panelWidthOverride by remember { mutableStateOf<Dp?>(null) }
    LaunchedEffect(Unit) {
        val saved = runCatching { DesktopPanelStore.loadWidthDp() }.getOrNull() ?: 0f
        if (saved > 0f) panelWidthOverride = saved.dp
    }
    // 共享层的 navigateTo(Screen.Player) 在桌面端映射为展开右侧播放面板。
    LaunchedEffect(state.screen) {
        if (state.screen is Screen.Player) {
            playerExpanded = true
            state.leavePlayer()
        }
    }
    val activeScreen = state.screen
    val hasTrack = trackDisplay != null || displayPlayback.trackId != null
    val showLinkCapsule = state.lanLinkSettings.enabled && state.lanLinkSettings.paired.isNotEmpty()

    // 快捷键由窗口统一分发：点击按钮或输入框后焦点会离开根布局，根级按键监听会收不到事件。
    val latestTogglePlayer = rememberUpdatedState { if (hasTrack) playerExpanded = !playerExpanded }
    val latestCollapsePlayer = rememberUpdatedState { playerExpanded = false }
    val latestPlayerExpanded = rememberUpdatedState { playerExpanded }
    DisposableEffect(state) {
        DesktopKeyDispatcher.handler = { event ->
            handleDesktopKey(
                state = state,
                event = event,
                onTogglePlayer = { latestTogglePlayer.value() },
                onCollapsePlayer = { latestCollapsePlayer.value() },
                isPlayerExpanded = { latestPlayerExpanded.value() },
            )
        }
        onDispose { DesktopKeyDispatcher.handler = null }
    }

    // 面板宽度与内容可用宽度：内容区按实际宽度排版，面板展开后统计列数与详情分栏随内容宽变化。
    val panelVisible = playerExpanded && hasTrack
    val availableWidth = window.width - DesktopNavRailWidth - DesktopContentMinWidth
    val maxPanelWidth = DesktopPlayerPanelMaxWidth
        .coerceAtMost(availableWidth)
        .coerceAtLeast(DesktopPlayerPanelMinWidth)
    val defaultPanelWidth = (window.width * 0.42f)
        .coerceIn(DesktopPlayerPanelMinWidth, maxPanelWidth)
    val panelWidth = (panelWidthOverride ?: defaultPanelWidth)
        .coerceIn(DesktopPlayerPanelMinWidth, maxPanelWidth)
    val panelOccupied = if (panelVisible) panelWidth + DesktopPanelHandleWidth else 0.dp
    val contentWidth = (window.width - DesktopNavRailWidth - panelOccupied)
        .coerceAtLeast(DesktopContentMinWidth)
    val contentWindow = remember(window, contentWidth) { window.copy(width = contentWidth) }

    // 内容区铺满到窗口底部，播放条叠在其上；圆角外侧与半透明底色能看到下方内容。
    val barsInset = remember { mutableStateOf(DesktopPlaybackBarHeight) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        titleBar()
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        AmbientBackdrop(
            paused = {
                state.detailStack.isNotEmpty() ||
                    state.screen !is Screen.Library &&
                    state.screen !is Screen.Trends &&
                    state.screen !is Screen.Stats &&
                    state.screen !is Screen.Settings &&
                    state.screen !is Screen.PlaylistDetail &&
                    state.screen !is Screen.FloatingLyrics
            },
            rhythmEnabled = { state.appearance.backdropRhythmEnabled },
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(DesktopAmbientHeightFraction),
        )

        Box(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                DesktopNavRail(
                    current = activeScreen,
                    onSelect = { target -> state.navigateTo(target) },
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(DesktopNavRailWidth),
                    linkSlot = {
                        if (showLinkCapsule) {
                            LanLinkCapsule(
                                state = state,
                                expanded = state.linkPanelExpanded,
                                onClick = { state.toggleLinkPanel() },
                                compact = true,
                            )
                        }
                    },
                )
                Row(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    CompositionLocalProvider(
                        LocalBottomBarsInset provides barsInset,
                        LocalTabContentVisible provides (state.detailStack.isEmpty()),
                        LocalWindowSize provides contentWindow,
                    ) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = contentWindow.contentMaxWidth.coerceAtMost(DesktopContentMaxWidth))
                                    .fillMaxSize(),
                            ) {
                                DesktopContent(state = state, screen = activeScreen)
                            }
                            DesktopDetailLayer(state = state)
                        }
                    }
                    AnimatedVisibility(
                        visible = panelVisible,
                        enter = expandHorizontally(animationSpec = spring(stiffness = 420f, dampingRatio = 0.9f)) +
                            fadeIn(),
                        exit = shrinkHorizontally(animationSpec = spring(stiffness = 420f, dampingRatio = 0.92f)) +
                            fadeOut(),
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            DesktopPanelResizeHandle(
                                width = panelWidth,
                                minWidth = DesktopPlayerPanelMinWidth,
                                maxWidth = maxPanelWidth,
                                onWidthChange = { panelWidthOverride = it },
                                onWidthChangeFinished = { finalWidth ->
                                    panelWidthOverride = finalWidth
                                    runCatching { DesktopPanelStore.saveWidthDp(finalWidth.value) }
                                },
                            )
                            DesktopPlayerPanel(
                                state = state,
                                displayPlayback = displayPlayback,
                                trackDisplay = trackDisplay,
                                onCollapse = { playerExpanded = false },
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(panelWidth),
                            )
                        }
                    }
                }
            }
            DesktopPlaybackBar(
                state = state,
                displayPlayback = displayPlayback,
                trackDisplay = trackDisplay,
                expanded = playerExpanded,
                onToggleExpand = { if (hasTrack) playerExpanded = !playerExpanded },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            )
            if (showLinkCapsule && state.linkPanelExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { state.closeLinkPanel() })
                        },
                )
                Surface(
                    shape = RoundedCornerShape(FollowRadius.extraLarge),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = DesktopNavRailWidth + 10.dp)
                        .width(380.dp)
                        .heightIn(max = 520.dp),
                ) {
                    LinkPanelContent(
                        state = state,
                        onClose = { state.closeLinkPanel() },
                        collapsibleControls = false,
                    )
                }
            }
        }

        // 提示条位于底部播放条上方，不遮挡播放控制。
        NoticeBar(
            message = notice,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = DesktopPlaybackBarHeight + 14.dp),
        )

        DesktopOverlays(state = state)
        }
    }
}

@Composable
private fun DesktopContent(state: FollowAppState, screen: Screen) {
    when (screen) {
        Screen.Library -> LibraryScreen(state = state)

        Screen.Trends -> TrendsScreen(state = state)

        is Screen.PlaylistDetail -> PlaylistDetailScreen(state = state, playlistId = screen.playlistId)

        Screen.Stats -> StatsWall(state = state, onPlay = { picked -> state.play(picked) })

        Screen.Settings -> SettingsScreen(state = state, storage = state.storage)

        Screen.FloatingLyrics -> FloatingLyricsStyleScreen(state = state)

        // 播放页在桌面端由右侧播放面板承载，不作为独立页面出现。
        Screen.Player -> Unit
    }
}

/** 艺人/专辑详情层：覆盖在内容区上方，返回时关闭。 */
@Composable
private fun DesktopDetailLayer(state: FollowAppState) {
    val detailTop = state.detailStack.lastOrNull()
    var detailToShow by remember { mutableStateOf<DetailPage?>(null) }
    LaunchedEffect(detailTop) {
        if (detailTop != null) detailToShow = detailTop
    }
    AnimatedVisibility(
        visible = detailTop != null,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
            initialOffsetY = { fullHeight -> fullHeight },
        ) + fadeIn(),
        exit = slideOutVertically(
            animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f),
            targetOffsetY = { fullHeight -> fullHeight },
        ) + fadeOut(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (val page = detailToShow) {
                is DetailPage.Artist -> ArtistDetailScreen(state = state)
                is DetailPage.Album -> AlbumDetailScreen(state = state)
                null -> Unit
            }
        }
    }
}

/**
 * 弹层与对话框：复用共享层的弹层组件，队列面板在桌面端改为同一套底部弹层。
 */
@Composable
private fun DesktopOverlays(state: FollowAppState) {
    DesktopQueueSheet(state = state)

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
            coverUrl = state.displayedTrack(state.playback.value.trackId)?.coverUrl
                ?: state.playback.value.coverUrl,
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

    AnimatedVisibility(
        visible = state.onboardingVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        OnboardingScreen(
            onFinish = { state.finishOnboarding() },
            modifier = Modifier.fillMaxSize(),
        )
    }

    PerformanceOverlay(state = state)
}

/** 队列面板：桌面端与 Android 使用同一套底部弹层与队列列表。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DesktopQueueSheet(state: FollowAppState) {
    if (state.queuePanel != QueuePanel.Sheet) return
    val window = LocalWindowSize.current
    FollowSheet(
        onDismiss = { state.closeQueuePanel() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = FollowSheetTopShape,
    ) {
        SheetColumn(horizontalPadding = 16.dp, bottomPadding = 20.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "播放队列",
                    style = MaterialTheme.typography.titleMedium,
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
                DesktopQueueList(state = state, maxRows = SheetQueueMaxRows)
            }
        }
    }
}

@Composable
private fun DesktopQueueList(
    state: FollowAppState,
    maxRows: Int?,
) {
    val trackId by remember(state) {
        state.playback.map { it.trackId }.distinctUntilChanged()
    }.collectAsState(state.playback.value.trackId)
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
        rowColor = MaterialTheme.colorScheme.surfaceContainer,
        maxRows = maxRows,
    )
}

/**
 * 桌面端快捷键：空格播放/暂停，Esc 逐级关闭弹层或收起播放面板，
 * Ctrl+1..4 切换分区，Ctrl+, 打开设置。
 */
private fun handleDesktopKey(
    state: FollowAppState,
    event: KeyEvent,
    onTogglePlayer: () -> Unit,
    onCollapsePlayer: () -> Unit,
    isPlayerExpanded: () -> Boolean,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false

    if (event.isCtrlPressed) {
        // 新手引导显示期间屏蔽分区快捷键，避免切到被引导遮住的页面。
        if (state.onboardingVisible) return false
        return when (event.key) {
            Key.One -> { state.navigateTo(Screen.Library); true }
            Key.Two -> { state.navigateTo(Screen.Trends); true }
            Key.Three -> { state.navigateTo(Screen.Stats); true }
            Key.Four -> { state.navigateTo(Screen.Settings); true }
            Key.Comma -> { state.navigateTo(Screen.Settings); true }
            else -> false
        }
    }

    return when (event.key) {
        Key.Spacebar -> {
            if (state.onboardingVisible) return false
            Playback.controller.togglePlayPause()
            true
        }

        Key.Escape -> {
            when {
                // 新手引导等通过 PlatformBackHandler 注册的返回优先处理。
                DesktopKeyDispatcher.handleBack() -> Unit
                state.artistPicker.visible -> state.dismissArtistPicker()
                state.search.visible -> state.closeLyricSearch()
                state.match.visible -> state.closeMatch()
                state.offsetPanel.visible -> state.closeLyricOffsetPanel()
                state.edit.visible -> state.closeEditTrack()
                state.playlistDialog.visible -> state.closePlaylistDialog()
                state.importSession.visible -> state.dismissImportSheet()
                state.linkPanelExpanded -> state.closeLinkPanel()
                state.detailStack.isNotEmpty() -> state.back()
                state.queuePanel != QueuePanel.Hidden -> state.closeQueuePanel()
                // 播放面板展开时先收起面板，再考虑返回上一级页面。
                isPlayerExpanded() -> onCollapsePlayer()
                state.screen !is Screen.Library -> state.back()
                else -> return false
            }
            true
        }

        else -> false
    }
}

/**
 * 桌面端快捷键的窗口级分发入口。
 *
 * 桌面窗口的按键回调位于可组合树之外，通过此对象转发给当前的桌面根组合；
 * 按键在焦点组件处理之后才到达，输入框内的空格与 Esc 不会触发全局动作。
 */
object DesktopKeyDispatcher {
    internal var handler: ((KeyEvent) -> Boolean)? = null

    private val backHandlers = mutableListOf<() -> Unit>()

    /** 注册一个返回处理（对应 [dev.follow.music.ui.platform.PlatformBackHandler]），返回注销函数。 */
    internal fun pushBackHandler(onBack: () -> Unit) {
        synchronized(backHandlers) { backHandlers.add(onBack) }
    }

    internal fun removeBackHandler(onBack: () -> Unit) {
        synchronized(backHandlers) { backHandlers.remove(onBack) }
    }

    /** 触发最近注册的返回处理；没有注册时返回 false。 */
    fun handleBack(): Boolean {
        val latest = synchronized(backHandlers) { backHandlers.lastOrNull() } ?: return false
        latest()
        return true
    }

    /** 处理一次按键事件，返回 true 表示已消费。 */
    fun dispatch(event: KeyEvent): Boolean = handler?.invoke(event) ?: false
}

/** 底部播放条高度，提示条与列表留白按此避让。 */
internal val DesktopPlaybackBarHeight: Dp = 112.dp
