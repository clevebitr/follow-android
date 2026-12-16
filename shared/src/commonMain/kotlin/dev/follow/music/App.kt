package dev.follow.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.follow.music.core.currentLineIndex
import dev.follow.music.player.Playback
import dev.follow.music.player.PlaybackState
import dev.follow.music.ui.components.CapsuleProgressBackground
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.MiniQueueMaxRows
import dev.follow.music.ui.components.NoticeBar
import dev.follow.music.ui.components.QueueList
import dev.follow.music.ui.components.SheetQueueMaxRows
import dev.follow.music.ui.floating.FloatingLyricsStyleScreen
import dev.follow.music.ui.lyrics.LyricStyle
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
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowShapes
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.rememberArtworkPalette
import dev.follow.music.ui.theme.windowSizeOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 应用根组合。
 *
 * 主题种子色跟随当前封面变化，因此主题包在状态之内；
 * 播放页是全屏页，其余四个分区共用底部导航与迷你播放条。
 * 播放进度不再进入这里：位置每 120 毫秒变一次，读它会让整棵树跟着重组。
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
    // 状态挂在进程上：分享进入与桌面进入共用同一份曲库，不会各存一套。
    val state = remember { AppState.get() }
    val playback by state.playback.collectAsState()

    // 底部两条控件的实测高度：迷你播放条收起时提示条与列表留白都要跟着收。
    var bottomBarsHeight by remember { mutableStateOf(NavBarOnlyHeight) }

    // 应用内提示：与胶囊控件同一套语言，自动消失，不占页面布局。
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state) {
        state.notices.collect { message -> notice = message }
    }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(NOTICE_DURATION_MS)
        notice = null
    }

    // 曲库里的记录是元数据准绳，播放快照只是兜底：
    // 用户改过标题后，即便播放器元数据还没回写，界面也显示新标题。
    val track = remember(playback.trackId, state.library.tracks) { state.currentTrack(playback) }

    // 取色只跑一次：种子色交给主题，色相通过 CompositionLocal 交给流体背景。
    val palette = rememberArtworkPalette(track?.coverUrl ?: playback.coverUrl)

    // 断点在根处读一次窗口信息：各页面读 CompositionLocal，不必逐页套 BoxWithConstraints，
    // 也不靠本层测量后回填，因此首帧就是正确档位，不会先按手机宽度排一次再重排。
    val container = LocalWindowInfo.current.containerDpSize
    val window = remember(container) { windowSizeOf(container) }

    LaunchedEffect(sharedText) {
        val text = sharedText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        state.submitInput(text)
        onSharedTextConsumed()
    }

    // 「打开方式」送来歌单 JSON 时直接按歌单分享导入，不经链接解析。
    LaunchedEffect(sharedPlaylistText) {
        val text = sharedPlaylistText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        state.importSharedPlaylist(text)
        onSharedPlaylistTextConsumed()
    }

    LaunchedEffect(openPlayerRequest) {
        if (!openPlayerRequest) return@LaunchedEffect
        state.navigateTo(Screen.Player)
        onOpenPlayerConsumed()
    }

    // 歌词归属与当前曲目不一致时补取：从后台恢复、自动切歌都走这条兜底。
    LaunchedEffect(playback.trackId) {
        val current = track ?: return@LaunchedEffect
        if (state.lyricsTrackId != current.id) state.loadLyrics(current)
    }

    LaunchedEffect(state.screen) {
        if (state.screen is Screen.Settings) state.refreshStorage()
    }

    // 上次开着悬浮歌词、权限还在，就随应用启动恢复；权限被收回时保持关闭状态。
    LaunchedEffect(Unit) {
        if (state.floatingLyrics.enabled && FloatingLyricsHost.overlayPermissionGranted()) {
            FloatingLyricsHost.start()
        }
    }

    val overlayVisible = state.search.visible || state.edit.visible ||
        state.match.visible || state.playlistDialog.visible || state.offsetPanel.visible ||
        state.importSession.visible

    val detailTop = state.detailStack.lastOrNull()
    // 退出动画期间仍要画上一页，否则滑出过程会变成空白页。
    val lastDetail = remember { mutableStateOf<DetailPage?>(null) }
    LaunchedEffect(detailTop) { if (detailTop != null) lastDetail.value = detailTop }
    val detailToShow = detailTop ?: lastDetail.value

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
            else -> state.back()
        }
    }

    FollowTheme(appearance = state.appearance, artworkSeed = palette.seed) {
        CompositionLocalProvider(
            LocalArtworkPalette provides palette,
            LocalWindowSize provides window,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                // 分区壳常驻，播放页盖在它上面：收起时下面那一页原样还在，
                // 动画不会被重新组合的整屏内容吃掉。
                MainShell(
                    state = state,
                    playback = playback,
                    hasNowPlaying = track != null,
                    onBarsHeightChanged = { height -> bottomBarsHeight = height },
                    title = track?.title ?: playback.title,
                    artist = track?.displayArtist ?: playback.artist,
                    coverUrl = track?.coverUrl ?: playback.coverUrl,
                ) { screen -> TabContent(state = state, screen = screen, playback = playback) }
    
                // 播放页从底部长出、整屏缩回底部：位移给满高度，收起动作才看得出来。
                AnimatedVisibility(
                    visible = state.screen is Screen.Player,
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
                    label = "player",
                ) {
                    CompositionLocalProvider(LocalTabContentVisible provides state.detailStack.isEmpty()) {
                        PlayerScreen(state = state)
                    }
                }

                // 详情层（艺术家 / 专辑）盖在播放页之上：返回只收详情，不打断播放。
                // 详情层是模态层而不是底部导航分区，入口见 ui-ArtistDetail.md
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
    
                QueueSheet(state = state, playback = playback)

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
                        coverUrl = track?.coverUrl ?: playback.coverUrl,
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
    
                // 提示条叠在底部浮动栏之上，不能遮住迷你播放条与导航。
                NoticeBar(
                    message = notice,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp)
                        .padding(bottom = snackbarBottomInset(state.screen, bottomBarsHeight) + 12.dp),
                )

                // 新手引导盖在最上层：首次启动自动出现，设置里可以重看。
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
}

/**
 * 播放队列面板。
 *
 * 与胶囊上方的迷你面板编辑同一份队列，只是这里铺满高度、可以滚。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(state: FollowAppState, playback: PlaybackState) {
    if (state.queuePanel != QueuePanel.Sheet) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = state.trackById(playback.trackId)
    val window = LocalWindowSize.current

    ModalBottomSheet(
        onDismissRequest = { state.closeQueuePanel() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = FollowRadius.extraLarge, topEnd = FollowRadius.extraLarge),
    ) {
        // 面板本身仍铺到底，内容限宽居中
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

/** 提示条要避开的底部高度：分区页让开实测的浮动栏，播放页让开控制条。 */
@Composable
private fun snackbarBottomInset(screen: Screen, barsHeight: Dp): Dp {
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return if (screen is Screen.Player) navBarInset + PlayerControlsReserve else barsHeight
}

/** 分页页面的稳定键：页面保留在组合里，键必须能区分四个分区。 */
private fun tabScreenKey(screen: Screen): String = "tab-${screen::class.simpleName}"

/** 底部导航可切换的四个分区。 */
private fun tabIndexOf(screen: Screen): Int = when (screen) {
    // 歌单是曲库的下级页面，导航高亮跟着曲库走。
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
    playback: PlaybackState,
) {
    when (screen) {
        Screen.Library -> LibraryScreen(
            state = state,
            playingTrackId = playback.trackId,
            isPlaying = playback.isPlaying,
        )

        Screen.Trends -> TrendsScreen(state = state)

        is Screen.PlaylistDetail -> PlaylistDetailScreen(state = state, playlistId = screen.playlistId)

        Screen.Stats -> StatsWall(state = state, onPlay = { picked -> state.play(picked) })

        Screen.Settings -> SettingsScreen(state = state, storage = state.storage)

        Screen.FloatingLyrics -> FloatingLyricsStyleScreen(state = state)

        // 播放页是全屏页，不会走分区容器，这里只是补全穷举。
        Screen.Player -> PlayerScreen(state = state)
    }
}

/**
 * 底部导航 + 迷你播放条的容器。
 *
 * 两条控件是叠在内容之上的，不是占位的实体底栏：
 * 内容一直画到屏幕底部，控件自身不着色的地方就能透出后面的列表，
 * 这样才有「浮起来」的层次。列表的滚动余量由 [LocalBottomBarsInset] 给出。
 */
@Composable
private fun MainShell(
    state: FollowAppState,
    playback: PlaybackState,
    hasNowPlaying: Boolean,
    onBarsHeightChanged: (Dp) -> Unit,
    title: String,
    artist: String,
    coverUrl: String?,
    content: @Composable (Screen) -> Unit,
) {
    // 播放页是全屏页：过渡期间旧内容要停在原分区，导航高亮也不能跟着跳到播放页。
    val activeScreen = if (state.screen is Screen.Player) state.lastTabScreen else state.screen
    // 限宽顺序不能反：widthIn 必须在 fillMaxWidth 之前
    // agents see: .agents/memories/codes/ui-App.md#平板限宽与断点
    val window = LocalWindowSize.current

    // 留白按底部两条控件的实测高度给：迷你播放条收起时不应继续占着它的位置。
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    var barsHeight by remember { mutableStateOf(navBarInset + NavBarOnlyHeight) }

    // 实测值要回传给根组合：提示条与列表留白用的是同一份数字。
    LaunchedEffect(barsHeight) { onBarsHeightChanged(barsHeight) }

    CompositionLocalProvider(
        LocalBottomBarsInset provides barsHeight,
        LocalTabContentVisible provides (state.screen !is Screen.Player && state.detailStack.isEmpty()),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.TopCenter,
        ) {
            // 内容限宽居中：widthIn 放在 fillMaxSize 之前才起作用，
            // 反过来写时最小约束已被撑满，宽度收不回来。
            Box(
                modifier = Modifier
                    .widthIn(max = window.contentMaxWidth)
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                // 分区页面必须保留在组合里，否则每次切页都要重建整棵子树
                // agents see: .agents/memories/codes/ui-App.md#分区切页保留页面
                // 四个分区放在一个禁用滑动的分页里：访问过的页面保持组合，
                // 切页只是平移图层，不再销毁重建整棵子树。
                // 禁止手势滑动是因为曲库页内部已有横向分页（曲目 / 歌单）。
                val tabs = remember { listOf(Screen.Library, Screen.Trends, Screen.Stats, Screen.Settings) }
                val targetIndex = tabIndexOf(activeScreen).coerceIn(0, tabs.lastIndex)
                val tabPager = rememberPagerState(initialPage = targetIndex, pageCount = { tabs.size })

                // 页面已经在组合里，滑动的成本只是平移与缩放，不会重新组合整屏。
                LaunchedEffect(targetIndex) {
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
                    // 只让分页做平移：整屏的 alpha 与缩放都会强制离屏合成，
                    // 每帧多一次 1440×3216 的纹理拷贝，动画反而掉帧。
                    // 被播放页盖住或不在当前分区的页面停掉可见性驱动的动画与进度重绘。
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

                // 歌单详情这类非分区页面盖在分页之上，返回后仍停在被盖住的那一页。
                if (activeScreen !in tabs) {
                    content(activeScreen)
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { size -> barsHeight = with(density) { size.height.toDp() } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    // 曲目一定要能在曲库里对上，否则宁可整条收起，也不显示「未在播放」。
                    visible = playback.hasTrack && hasNowPlaying,
                    enter = slideInVertically { it } + fadeIn(tween(180)),
                    exit = slideOutVertically { it } + fadeOut(tween(140)),
                ) {
                    MiniPlayer(
                        state = state,
                        playback = playback,
                        title = title,
                        artist = artist,
                        coverUrl = coverUrl,
                        queueOpen = state.queuePanel == QueuePanel.Mini,
                        onOpen = { state.navigateTo(Screen.Player) },
                        onToggle = { Playback.controller.togglePlayPause() },
                        onToggleQueue = {
                            state.openQueuePanel(
                                if (state.queuePanel == QueuePanel.Mini) QueuePanel.Hidden else QueuePanel.Mini,
                            )
                        },
                        queueContent = {
                            QueueList(
                                currentTrack = state.trackById(playback.trackId),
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
                        },
                        onOpenFullQueue = { state.openQueuePanel(QueuePanel.Sheet) },
                    )
                }

                FloatingNavBar(
                    current = activeScreen,
                    onSelect = { target -> state.navigateTo(target) },
                )
            }
        }
    }
}

/** 只有导航栏时底部占用的高度，首帧尚未实测前先用它兜底。 */
private val NavBarOnlyHeight: Dp = 82.dp

/** 应用内提示的驻留时间；够读完一句话，又不至于挡着操作。 */
private const val NOTICE_DURATION_MS = 2_400L

/** 播放页控制区的粗略高度，仅用于把提示条抬到控制条上方。 */
private val PlayerControlsReserve: Dp = 120.dp

// 迷你播放条只呈现当前曲目与播放键
// agents see: .agents/memories/codes/ui-App.md#迷你播放条的信息来源
/**
 * 迷你播放条。
 *
 * 一条与导航栏同宽的悬浮胶囊，自身不铺底色，只描一圈极淡的边：
 * 已播放的部分由压暗的强调色填出来，未播放的部分透出下面的列表，
 * 因此它是「浮在内容上的一层」，而不是把一整行涂满的色带。
 */
@Composable
private fun MiniPlayer(
    state: FollowAppState,
    playback: PlaybackState,
    title: String,
    artist: String,
    coverUrl: String?,
    queueOpen: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenFullQueue: () -> Unit,
    queueContent: @Composable () -> Unit,
) {
    val window = LocalWindowSize.current

    // 折叠时是一条胶囊，展开时同一块矩形长高：圆角不变，形状自然从胶囊变成圆角面板。
    val height by animateDpAsState(
        targetValue = if (queueOpen) MiniPlayerExpandedHeight else MiniPlayerCollapsedHeight,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "mini-height",
    )
    val shape = RoundedCornerShape(MiniPlayerCorner)
    val innerShape = RoundedCornerShape(MiniPlayerCorner - MiniPlayerBezel)

    val durationMs = playback.durationMs
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var scrubCanceled by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val bubbleGapPx = remember(density) { with(density) { ScrubBubbleGap.roundToPx() } }
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val latestOnOpen = rememberUpdatedState(onOpen)
    val latestDuration = rememberUpdatedState(durationMs)
    val cancelThresholdPx = with(density) { ScrubCancelThreshold.toPx() }
    val bezelPx = with(density) { MiniPlayerBezel.toPx() }
    val scrubEnabled = playback.hasTrack && durationMs > 0L && !queueOpen

    Box(
        modifier = Modifier
            .widthIn(max = window.barsMaxWidth)
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
    ) {
        // 长按调整进度：拖动期间不暂停播放，松手才提交目标位置
        // agents see: .agents/memories/codes/ui-App.md#长按胶囊调整播放进度
        // 双层胶囊：外壳铺一圈半透明亮色包边，内层再铺底色，中间隔出可见的宽边。
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = CapsuleBezelAlpha),
            shape = shape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = CapsuleBorderAlpha)),
            shadowElevation = if (queueOpen) 8.dp else 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(playback.trackId, scrubEnabled) {
                    // 点击与长按拖动合在一个手势里：Surface 的 clickable 在内层，
                    // 外层手势消费抬手拦不住它，因此不用 onClick 委托点击。
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // 播放键、队列键等子按钮已经消费按下，不归胶囊处理。
                        if (down.isConsumed) return@awaitEachGesture
                        val press = PressInteraction.Press(down.position - Offset(bezelPx, bezelPx))
                        interactionSource.tryEmit(press)
                        var pressActive = true

                        try {
                            // 等长按超时或抬手：超时返回 null 才进入进度调整。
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
                            val total = latestDuration.value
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
                            // 手势被取消（换曲、切走页面）时也要收尾，气泡不能挂在界面上。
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
                    // 强调色进度铺满整块：折叠时是胶囊的底色，展开后只有露出的边角能看到。
                    CapsuleProgressBackground(
                        durationMs = durationMs,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.26f),
                        scrubFraction = scrubFraction,
                        scrubDimmed = scrubCanceled,
                        modifier = Modifier
                            .matchParentSize()
                            .clip(innerShape),
                    )

                    Column {
                        // 折叠行：高度固定，展开时上半部分保持原样。
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(MiniPlayerRowHeight)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverArt(
                                url = coverUrl,
                                modifier = Modifier.size(52.dp),
                                cornerRadius = FollowRadius.medium,
                            )

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title.ifBlank { "未在播放" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = artist.ifBlank { " " },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Spacer(Modifier.width(4.dp))

                            // 队列入口：点一下把胶囊长开，再点收回。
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

                            Spacer(Modifier.width(2.dp))

                            CapsuleButton(
                                onClick = onToggle,
                                size = 48.dp,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ) {
                                Icon(
                                    imageVector = if (playback.isPlaying) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = if (playback.isPlaying) "暂停" else "播放",
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        // 展开区：队列在里面滚动，右下角给出「全部」入口。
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

                                // 展开区单独给一层实底：胶囊的进度底色会透上来，列表浮在上面会显得脏。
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
                }
            }
        }

        // 气泡必须放在胶囊外：内层 Surface 会把内容裁到形状里。
        scrubFraction?.let { fraction ->
            val total = durationMs
            val targetMs = (fraction * total).toLong().coerceIn(0L, total)
            val lines = state.lyrics?.lines.orEmpty()
            val offsetMs = state.currentTrack(playback)?.lyricOffsetMs ?: 0L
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
                    // 气泡画在胶囊上方，但量高按 0 上报：否则父容器会把气泡高度算进去，
                    // 整条胶囊被顶高；位置在放置阶段直接按自身高度上移，不必回填状态。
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

/** 长按调整进度时，气泡里的一句歌词。 */
private data class ScrubLyricLine(
    val index: Int,
    val text: String,
    val translation: String?,
    val active: Boolean,
    val past: Boolean,
)

/** 气泡显示的三句歌词窗口；当前句居中，前后各一句作上下文。 */
private data class ScrubLyricWindow(
    val currentIndex: Int,
    val lines: List<ScrubLyricLine>,
)

/**
 * 长按调整进度时的提示气泡。
 *
 * 宽胶囊一行内缩 12dp；歌词沿用歌词页的排版与层次：当前句加粗点亮，
 * 前后句按距离压暗、缩小并轻微模糊，长句自动折行。换句按时间方向滑入滑出，
 * 气泡高度弹簧过渡，底部始终钉在胶囊上方。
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
                        // 时间前进时旧句向上滑出、新句从下方滑入，后退反向。
                        val forward = targetState.currentIndex >= initialState.currentIndex
                        val slide = spring<IntSize>(dampingRatio = 0.9f, stiffness = 420f)
                        val enter = slideInVertically(animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) {
                            height -> if (forward) height / 2 else -height / 2
                        } + fadeIn(tween(160))
                        val exit = slideOutVertically(animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) {
                            height -> if (forward) -height / 2 else height / 2
                        } + fadeOut(tween(120))
                        (enter togetherWith exit).using(
                            SizeTransform(
                                clip = false,
                                sizeAnimationSpec = { _, _ -> slide },
                            ),
                        )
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

/** 气泡里的歌词窗口：字体、字重、译文与明暗层次都取自 [LyricStyle]。 */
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

// IconButton 自带 48dp 最小触控区，会撑破定制胶囊的留白
// agents see: .agents/memories/codes/ui-App.md#迷你播放条的按钮与包边
/**
 * 胶囊内的圆形按钮：尺寸完全由调用方决定，不被 M3 的最小触控区撑大。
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

/** 双层胶囊的包边宽度，内层圆角相应减去这一圈。 */
private val MiniPlayerBezel: Dp = 4.dp

/** 迷你播放条折叠时的外胶囊高度：比导航栏高一档，内部元素才有放大空间。 */
private val MiniPlayerCollapsedHeight: Dp = 80.dp

/** 折叠行高度：外胶囊扣掉上下各 2dp 的包边。 */
private val MiniPlayerRowHeight: Dp = MiniPlayerCollapsedHeight - MiniPlayerBezel * 2

/** 展开后的外胶囊高度：队列区仍能露出三首多一点。 */
private val MiniPlayerExpandedHeight: Dp = 340.dp

/** 胶囊圆角：折叠时等于半高，正好是完整胶囊；展开后仍是圆角面板。 */
private val MiniPlayerCorner: Dp = 40.dp

/** 包边亮色的不透明度：看得见一圈包边，又不会抢内层底色。 */
private const val CapsuleBezelAlpha = 0.72f

/** 外圈描边的不透明度：够看出边界，又不至于在封面上画出一条实线。 */
private const val CapsuleBorderAlpha = 0.32f

/** 长按调整进度时上滑取消的阈值。 */
private val ScrubCancelThreshold: Dp = 48.dp

/** 进度气泡与胶囊之间的间距。 */
private val ScrubBubbleGap: Dp = 10.dp

/** 气泡里相邻歌词句之间的距离；比歌词页略紧，气泡不至于过高。 */
private val ScrubLyricGap: Dp = 10.dp

/**
 * 悬浮胶囊导航。
 *
 * 四个入口平分宽度、图标在上文字在下，选中只换颜色与底色；歌单并入曲库，不单列：
 * 不做宽度动画，切换时不会把相邻项挤开，也不会逐帧重排整条导航。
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
