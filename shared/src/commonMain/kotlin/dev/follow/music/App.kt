package dev.follow.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.player.Playback
import dev.follow.music.player.PlaybackState
import dev.follow.music.ui.components.CoverArt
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
import dev.follow.music.ui.theme.DefaultSeedColor
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.rememberArtworkSeedColor
import dev.follow.music.ui.wall.SongWall

/**
 * 应用根组合。
 *
 * 主题种子色跟随当前封面变化，因此主题包在状态之内；
 * 播放页是全屏页，其余四个分区共用底部导航与迷你播放条。
 */
@Composable
fun App(
    sharedText: String? = null,
    onSharedTextConsumed: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val state = remember { FollowAppState(scope) }
    val playback by state.playback.collectAsState()
    val track = state.currentTrack(playback)

    val seed = rememberArtworkSeedColor(track?.coverUrl ?: playback.coverUrl, DefaultSeedColor)

    LaunchedEffect(sharedText) {
        val text = sharedText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        state.submitInput(text)
        onSharedTextConsumed()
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
            if (state.screen is Screen.Player) {
                PlayerScreen(state = state)
            } else {
                MainShell(state = state, playback = playback) { screen ->
                    when (screen) {
                        Screen.Library -> LibraryScreen(
                            state = state,
                            playingTrackId = playback.trackId,
                            isPlaying = playback.isPlaying,
                        )

                        Screen.Playlists -> PlaylistsScreen(state = state)

                        is Screen.PlaylistDetail -> PlaylistDetailScreen(
                            state = state,
                            playlistId = screen.playlistId,
                        )

                        Screen.Wall -> SongWall(
                            tracks = state.library.tracks,
                            activeTrackId = playback.trackId,
                            onPlay = { picked -> state.play(picked) },
                            onClose = { state.navigateTo(Screen.Library) },
                        )

                        Screen.Settings -> SettingsScreen(state = state, storage = state.storage)

                        Screen.Player -> PlayerScreen(state = state)
                    }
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

/** 底部导航 + 迷你播放条的容器。 */
@Composable
private fun MainShell(
    state: FollowAppState,
    playback: PlaybackState,
    content: @Composable (Screen) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            Column {
                if (playback.hasTrack) {
                    MiniPlayer(
                        playback = playback,
                        onOpen = { state.navigateTo(Screen.Player) },
                        onToggle = { Playback.controller.togglePlayPause() },
                    )
                }

                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    NavItem(
                        selected = state.screen is Screen.Library,
                        label = "曲库",
                        icon = Icons.Rounded.LibraryMusic,
                        onClick = { state.navigateTo(Screen.Library) },
                    )
                    NavItem(
                        selected = state.screen is Screen.Playlists || state.screen is Screen.PlaylistDetail,
                        label = "歌单",
                        icon = Icons.Rounded.PlaylistPlay,
                        onClick = { state.navigateTo(Screen.Playlists) },
                    )
                    NavItem(
                        selected = state.screen is Screen.Wall,
                        label = "歌曲墙",
                        icon = Icons.Rounded.GridView,
                        onClick = { state.navigateTo(Screen.Wall) },
                    )
                    NavItem(
                        selected = state.screen is Screen.Settings,
                        label = "设置",
                        icon = Icons.Rounded.Settings,
                        onClick = { state.navigateTo(Screen.Settings) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AnimatedContent(
                targetState = state.screen,
                transitionSpec = {
                    fadeIn(tween(durationMillis = 200)) togetherWith fadeOut(tween(durationMillis = 120))
                },
                label = "tab",
            ) { screen -> content(screen) }
        }
    }
}

@Composable
private fun RowScope.NavItem(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
    )
}

@Composable
private fun MiniPlayer(
    playback: PlaybackState,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 0.dp, bottomEnd = 0.dp),
    ) {
        Column {
            LinearProgressIndicator(
                progress = { playback.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.Transparent,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    url = playback.coverUrl,
                    modifier = Modifier.size(40.dp),
                    cornerRadius = 10.dp,
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = playback.title.ifBlank { "未在播放" },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = playback.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(onClick = onToggle) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "暂停" else "播放",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                androidx.compose.foundation.layout.Spacer(Modifier.width(2.dp))
            }
        }
    }
}
