package dev.follow.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.player.Playback
import dev.follow.music.player.PlaybackState
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.ProgressLine
import dev.follow.music.ui.library.LibraryScreen
import dev.follow.music.ui.library.PlaylistDetailScreen
import dev.follow.music.ui.library.PlaylistNameDialog
import dev.follow.music.ui.library.PlaylistsScreen
import dev.follow.music.ui.platform.PlatformBackHandler
import dev.follow.music.ui.player.LyricSearchSheet
import dev.follow.music.ui.player.MetadataMatchSheet
import dev.follow.music.ui.player.PlaylistPickerSheet
import dev.follow.music.ui.player.PlayerScreen
import dev.follow.music.ui.player.TrackEditDialog
import dev.follow.music.ui.settings.SettingsScreen
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.stats.StatsWall
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.DefaultSeedColor
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.rememberArtworkSeedColor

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
    openPlayerRequest: Boolean = false,
    onOpenPlayerConsumed: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val state = remember { FollowAppState(scope) }
    val playback by state.playback.collectAsState()

    // 曲库里的记录是元数据准绳，播放快照只是兜底：
    // 用户改过标题后，即便播放器元数据还没回写，界面也显示新标题。
    val track = remember(playback.trackId, state.library.tracks) { state.currentTrack(playback) }

    val seed = rememberArtworkSeedColor(track?.coverUrl ?: playback.coverUrl, DefaultSeedColor)

    LaunchedEffect(sharedText) {
        val text = sharedText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        state.submitInput(text)
        onSharedTextConsumed()
    }

    LaunchedEffect(openPlayerRequest) {
        if (!openPlayerRequest) return@LaunchedEffect
        state.navigateTo(Screen.Player)
        onOpenPlayerConsumed()
    }

    // 从后台恢复时把歌词补上，避免只有播放进度没有词。
    LaunchedEffect(playback.trackId) {
        val current = track ?: return@LaunchedEffect
        if (state.lyrics == null) state.loadLyrics(current)
    }

    LaunchedEffect(state.screen) {
        if (state.screen is Screen.Settings) state.refreshStorage()
    }

    val overlayVisible = state.search.visible || state.edit.visible ||
        state.match.visible || state.playlistDialog.visible

    PlatformBackHandler(
        enabled = state.screen !is Screen.Library || overlayVisible,
    ) {
        when {
            state.search.visible -> state.closeLyricSearch()
            state.match.visible -> state.closeMatch()
            state.edit.visible -> state.closeEditTrack()
            state.playlistDialog.visible -> state.closePlaylistDialog()
            else -> state.back()
        }
    }

    FollowTheme(seedColor = seed) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            // 播放页从底部长出，收起时缩回底部，与「点迷你播放条展开」的手势对应。
            AnimatedContent(
                targetState = state.screen is Screen.Player,
                transitionSpec = {
                    if (targetState) {
                        (slideInVertically(
                            animationSpec = spring(
                                dampingRatio = FollowMotion.SLOW_SPATIAL_DAMPING,
                                stiffness = FollowMotion.SLOW_SPATIAL_STIFFNESS,
                            ),
                        ) { it / 6 } + fadeIn(tween(durationMillis = 180))) togetherWith fadeOut(tween(durationMillis = 120))
                    } else {
                        fadeIn(tween(durationMillis = 200)) togetherWith
                            (slideOutVertically(
                                animationSpec = spring(
                                    dampingRatio = FollowMotion.FAST_SPATIAL_DAMPING,
                                    stiffness = FollowMotion.FAST_SPATIAL_STIFFNESS,
                                ),
                            ) { it / 6 } + fadeOut(tween(durationMillis = 160)))
                    }.using(SizeTransform(clip = false))
                },
                label = "player",
            ) { isPlayer ->
                if (isPlayer) {
                    PlayerScreen(state = state)
                } else {
                    MainShell(
                        state = state,
                        playback = playback,
                        title = track?.title ?: playback.title,
                        artist = track?.artist ?: playback.artist,
                        coverUrl = track?.coverUrl ?: playback.coverUrl,
                    ) { screen -> TabContent(state = state, screen = screen, playback = playback) }
                }
            }

            LyricSearchSheet(state = state)
            MetadataMatchSheet(match = state.match, state = state)
            TrackEditDialog(edit = state.edit, state = state)
            PlaylistPickerSheet(dialog = state.playlistDialog, state = state)
            PlaylistNameDialog(
                dialog = state.playlistDialog,
                onNameChange = state::updatePlaylistName,
                onConfirm = state::savePlaylistName,
                onDismiss = state::closePlaylistDialog,
            )
        }
    }
}

/** 底部导航可切换的四个分区。 */
private fun tabIndexOf(screen: Screen): Int = when (screen) {
    is Screen.Library -> 0
    is Screen.Playlists, is Screen.PlaylistDetail -> 1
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

        Screen.Playlists -> PlaylistsScreen(state = state)

        is Screen.PlaylistDetail -> PlaylistDetailScreen(state = state, playlistId = screen.playlistId)

        Screen.Stats -> StatsWall(state = state, onPlay = { picked -> state.play(picked) })

        Screen.Settings -> SettingsScreen(state = state, storage = state.storage)

        // 播放页是全屏页，不会走分区容器，这里只是补全穷举。
        Screen.Player -> PlayerScreen(state = state)
    }
}

/** 底部导航 + 迷你播放条的容器。 */
@Composable
private fun MainShell(
    state: FollowAppState,
    playback: PlaybackState,
    title: String,
    artist: String,
    coverUrl: String?,
    content: @Composable (Screen) -> Unit,
) {
    // 播放页是全屏页：过渡期间旧内容要停在原分区，导航高亮也不能跟着跳到播放页。
    val activeScreen = if (state.screen is Screen.Player) state.lastTabScreen else state.screen

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                AnimatedVisibility(
                    visible = playback.hasTrack,
                    enter = slideInVertically { it } + fadeIn(tween(180)),
                    exit = slideOutVertically { it } + fadeOut(tween(140)),
                ) {
                    MiniPlayer(
                        playback = playback,
                        title = title,
                        artist = artist,
                        coverUrl = coverUrl,
                        onOpen = { state.navigateTo(Screen.Player) },
                        onToggle = { Playback.controller.togglePlayPause() },
                    )
                }

                FloatingNavBar(
                    current = activeScreen,
                    onSelect = { target -> state.navigateTo(target) },
                )
            }
        },
    ) { padding ->
        AnimatedContent(
            // 播放页不属于分区，过渡期间退出的分区不能被换成播放页。
            targetState = activeScreen,
            transitionSpec = {
                val forward = tabIndexOf(targetState) >= tabIndexOf(initialState)
                val enter = slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = FollowMotion.DEFAULT_SPATIAL_STIFFNESS),
                ) { full -> if (forward) full / 8 else -full / 8 } + fadeIn(tween(160))

                val exit = slideOutHorizontally(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS,
                    ),
                ) { full -> if (forward) -full / 10 else full / 10 } + fadeOut(tween(120))

                (enter togetherWith exit).using(SizeTransform(clip = true))
            },
            label = "tab",
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { screen -> content(screen) }
    }
}

// 迷你播放条只承担「正在播放的是什么」与一个播放键
// agents see: .agents/memories/codes/ui-App.md#迷你播放条的信息来源
@Composable
private fun MiniPlayer(
    playback: PlaybackState,
    title: String,
    artist: String,
    coverUrl: String?,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(FollowRadius.extraLargeIncreased),
        tonalElevation = 1.dp,
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column {
            ProgressLine(
                durationMs = playback.durationMs,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FollowRadius.extraLargeIncreased),
                color = MaterialTheme.colorScheme.primary,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    url = coverUrl,
                    modifier = Modifier.size(42.dp),
                    cornerRadius = FollowRadius.medium,
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = title.ifBlank { "未在播放" },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = artist.ifBlank { " " },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                FilledIconButton(
                    onClick = onToggle,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "暂停" else "播放",
                    )
                }
            }
        }
    }
}

/**
 * 悬浮胶囊导航。
 *
 * 选中项展开成图标加文字的胶囊，未选中只留图标；
 * 展开宽度由内容决定，因此用 AnimatedVisibility 而不是固定宽度动画。
 */
@Composable
private fun FloatingNavBar(
    current: Screen,
    onSelect: (Screen) -> Unit,
) {
    val items = listOf(
        NavEntry(Screen.Library, "曲库", Icons.Rounded.LibraryMusic),
        NavEntry(Screen.Playlists, "歌单", Icons.Rounded.PlaylistPlay),
        NavEntry(Screen.Stats, "统计", Icons.Rounded.Insights),
        NavEntry(Screen.Settings, "设置", Icons.Rounded.Settings),
    )
    val currentIndex = tabIndexOf(current)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CapsuleShape,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, entry ->
                NavCapsuleItem(
                    entry = entry,
                    selected = index == currentIndex,
                    onClick = { onSelect(entry.screen) },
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
private fun NavCapsuleItem(
    entry: NavEntry,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.96f,
        animationSpec = spring(
            dampingRatio = FollowMotion.FAST_SPATIAL_DAMPING,
            stiffness = FollowMotion.FAST_SPATIAL_STIFFNESS,
        ),
        label = "nav-scale",
    )

    Surface(
        onClick = onClick,
        shape = CapsuleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = entry.label,
                modifier = Modifier.size(if (selected) 22.dp else 24.dp),
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(tween(140)) + slideInHorizontally { it / 2 } + scaleIn(initialScale = 0.9f),
                exit = fadeOut(tween(90)) + scaleOut(targetScale = 0.9f),
            ) {
                Row {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
