package dev.follow.music.ui.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.AudioQuality
import dev.follow.music.player.Playback
import dev.follow.music.ui.components.ClickableArtistNames
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.lyrics.AppleMusicLyrics
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.loadLyrics
import dev.follow.music.ui.state.openArtist
import dev.follow.music.ui.state.openEditTrack
import dev.follow.music.ui.state.openLyricOffsetPanel
import dev.follow.music.ui.state.openLyricSearch
import dev.follow.music.ui.state.openMatch
import dev.follow.music.ui.state.openPlaylistPicker
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowBackdrop
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 桌面播放面板的两个视图。 */
internal enum class DesktopPlayerPage(val label: String) {
    Cover("封面"),
    Lyrics("歌词"),
}

/**
 * 可展开的右侧播放面板。
 *
 * 面板与内容区并排成两栏；面板内部是「封面」与「歌词」两个切换视图，每次只显示一个。
 * 顶栏提供切换器、更多操作菜单（歌词搜索、歌词偏移、编辑信息、匹配元数据、加入歌单）与收起按钮。
 */
@Composable
internal fun DesktopPlayerPanel(
    state: FollowAppState,
    displayPlayback: DesktopPlaybackDisplay,
    trackDisplay: DesktopTrackDisplay?,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackId = displayPlayback.trackId ?: trackDisplay?.id
    val track = state.displayedTrack(trackId)
    val title = trackDisplay?.title ?: displayPlayback.title
    val artist = trackDisplay?.artist ?: displayPlayback.artist
    val coverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl
    val lyricOffset = track?.lyricOffsetMs ?: 0L

    // 歌词归属与当前曲目不一致时不展示上一首的歌词，等待新歌词加载完成。
    val lyricsDocument = state.lyrics?.takeIf { state.lyricsTrackId == trackId }
    val lyrics = lyricsDocument?.lines.orEmpty()

    val isPlaying by remember(state) {
        state.playback.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsState(state.playback.value.isPlaying)
    val durationMs by remember(state) {
        state.playback.map { it.durationMs }.distinctUntilChanged()
    }.collectAsState(state.playback.value.durationMs)
    val quality by remember(state) {
        state.playback.map { it.audioQuality }.distinctUntilChanged()
    }.collectAsState(state.playback.value.audioQuality)

    val position: () -> Long = remember(lyricOffset) {
        { Playback.controller.progress.value.positionMs - lyricOffset }
    }
    val onSeek: (Long) -> Unit = remember(lyricOffset) {
        { target -> Playback.controller.seekTo(target + lyricOffset) }
    }

    var page by remember { mutableStateOf(DesktopPlayerPage.Cover) }
    var menuOpen by remember { mutableStateOf(false) }

    // 背景跟随外观设置：静态档为封面模糊，流体档为封面色相驱动的流动色场。
    FollowBackdrop(
        style = state.appearance.backdrop,
        coverUrl = coverUrl,
        rhythmEnabled = { state.appearance.backdropRhythmEnabled },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = DesktopPlaybackBarHeight + 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopPlayerTabs(current = page, onSelect = { page = it })
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "更多",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DesktopPlayerMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        state = state,
                        trackId = trackId,
                    )
                }
                IconButton(onClick = onCollapse) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "收起播放面板",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            AnimatedContent(
                targetState = page,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "desktop-player-page",
            ) { shown ->
                when (shown) {
                    DesktopPlayerPage.Cover -> DesktopCoverPage(
                        track = track,
                        title = title,
                        artist = artist,
                        coverUrl = coverUrl,
                        durationMs = durationMs,
                        quality = quality,
                        lyricsSource = lyricsDocument?.sourceLabel.orEmpty(),
                        onOpenArtist = { name, id -> state.openArtist(name, id) },
                    )

                    DesktopPlayerPage.Lyrics -> DesktopLyricsPage(
                        state = state,
                        track = track,
                        trackId = trackId,
                        lyrics = lyrics,
                        lyricOffset = lyricOffset,
                        isPlaying = isPlaying,
                        position = position,
                        onSeek = onSeek,
                    )
                }
            }
        }
    }
}

/** 播放面板顶部的视图切换器：固定宽度标签加短横线指示。 */
@Composable
private fun DesktopPlayerTabs(
    current: DesktopPlayerPage,
    onSelect: (DesktopPlayerPage) -> Unit,
) {
    Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        DesktopPlayerPage.entries.forEach { entry ->
            val selected = entry == current
            val contentColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
                label = "player-tab-color",
            )
            val indicatorWidth by animateDpAsState(
                targetValue = if (selected) 16.dp else 0.dp,
                animationSpec = spring(
                    dampingRatio = FollowMotion.FAST_SPATIAL_DAMPING,
                    stiffness = FollowMotion.FAST_SPATIAL_STIFFNESS,
                ),
                label = "player-tab-indicator",
            )
            Column(
                modifier = Modifier
                    .width(56.dp)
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
                        .background(MaterialTheme.colorScheme.onSurface),
                )
            }
        }
    }
}

/** 更多操作菜单：与 Android 播放页顶栏菜单保持一致的操作集合。 */
@Composable
private fun DesktopPlayerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    state: FollowAppState,
    trackId: String?,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        val hasTrack = trackId != null
        PlayerMenuItem(
            icon = Icons.Rounded.LibraryMusic,
            label = "搜索并更换歌词",
            onClick = {
                onDismiss()
                state.openLyricSearch()
            },
        )
        PlayerMenuItem(
            icon = Icons.Rounded.Timer,
            label = "歌词偏移…",
            enabled = hasTrack,
            onClick = {
                onDismiss()
                state.openLyricOffsetPanel()
            },
        )
        PlayerMenuItem(
            icon = Icons.Rounded.Edit,
            label = "编辑歌曲信息",
            enabled = hasTrack,
            onClick = {
                trackId?.let { state.trackById(it) }?.let { state.openEditTrack(it) }
                onDismiss()
            },
        )
        PlayerMenuItem(
            icon = Icons.Rounded.TravelExplore,
            label = "匹配元数据",
            enabled = hasTrack,
            onClick = {
                trackId?.let { state.trackById(it) }?.let { state.openMatch(it) }
                onDismiss()
            },
        )
        PlayerMenuItem(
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

@Composable
private fun PlayerMenuItem(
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

/** 封面页：大封面、标题、可点击的艺人、专辑与时长。 */
@Composable
private fun DesktopCoverPage(
    track: dev.follow.music.core.Track?,
    title: String,
    artist: String,
    coverUrl: String?,
    durationMs: Long,
    quality: AudioQuality,
    lyricsSource: String,
    onOpenArtist: (String, Long?) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CoverArt(
            url = coverUrl,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.78f)
                .aspectRatio(1f),
            cornerRadius = FollowRadius.extraLarge,
            thumbnailSizePx = null,
        )
        Spacer(Modifier.height(22.dp))
        Text(
            text = title.ifBlank { "未在播放" },
            style = FollowTypeEmphasized.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(8.dp))
        val artists = track?.artists.orEmpty().map { ArtistRef(name = it) }
        if (artists.isNotEmpty()) {
            ClickableArtistNames(
                artists = artists,
                onSelect = { artistRef -> onOpenArtist(artistRef.name, artistRef.id) },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.Center,
            )
        } else if (artist.isNotBlank()) {
            Text(
                text = artist,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
        }
        val album = track?.album.orEmpty()
        if (album.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = album,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "${formatDuration(durationMs)} · ${track?.displayArtist ?: artist}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        InfoCard(
            title = "曲目信息",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                QualityCell(
                    label = "采样率",
                    value = quality.sampleRateLabel.ifBlank { "—" },
                    modifier = Modifier.weight(1f),
                )
                QualityCell(
                    label = "音质",
                    value = quality.summary.ifBlank { "—" },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            QualityCell(
                label = "歌词来源",
                value = lyricsSource.ifBlank { "—" },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 音质信息的一项：数值在上、标签在下，与 Android 曲目信息卡片保持一致。 */
@Composable
private fun QualityCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(end = 8.dp)) {
        Text(
            text = value,
            style = FollowTypeEmphasized.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 歌词页：逐行扫色歌词，没有歌词时给出搜索与重新匹配入口。 */
@Composable
private fun DesktopLyricsPage(
    state: FollowAppState,
    track: dev.follow.music.core.Track?,
    trackId: String?,
    lyrics: List<dev.follow.music.core.LyricLine>,
    lyricOffset: Long,
    isPlaying: Boolean,
    position: () -> Long,
    onSeek: (Long) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        AppleMusicLyrics(
            lines = lyrics,
            position = position,
            isPlaying = isPlaying,
            onSeek = onSeek,
            modifier = Modifier.fillMaxWidth().weight(1f),
            positionKey = (trackId ?: "") to lyricOffset,
            emptyContent = {
                DesktopLyricPlaceholder(
                    state = state,
                    canReload = track != null,
                    onReload = { track?.let { state.loadLyrics(it) } },
                )
            },
        )
    }
}

/** 没有歌词时的占位内容，提供搜索与重新匹配入口。 */
@Composable
private fun DesktopLyricPlaceholder(
    state: FollowAppState,
    canReload: Boolean,
    onReload: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = when (state.lyricState) {
                is dev.follow.music.ui.state.LyricLoadState.Failure -> "歌词加载失败"
                else -> "暂无歌词"
            },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "可以手动搜索匹配，或重新自动匹配当前曲目。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { state.openLyricSearch() }) { Text("搜索歌词") }
            if (canReload) {
                TextButton(onClick = onReload) { Text("重新匹配") }
            }
        }
    }
}
