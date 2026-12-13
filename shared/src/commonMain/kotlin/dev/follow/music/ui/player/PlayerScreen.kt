package dev.follow.music.ui.player

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.follow.music.core.LyricLine
import dev.follow.music.core.Track
import dev.follow.music.player.Playback
import dev.follow.music.player.RepeatMode
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.scrimBrush
import dev.follow.music.ui.lyrics.AppleMusicLyrics
import dev.follow.music.ui.lyrics.LyricStyle
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.LyricLoadState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.theme.FollowTypeEmphasized

/** 播放页的两个视图：歌词与歌曲信息。 */
private enum class PlayerTab { Lyrics, Info }

/**
 * 播放页：歌词为主体，控制条压在底部，右侧可切到歌曲信息。
 *
 * 背景用封面自身放大模糊再加主题色遮罩，歌词因此始终有稳定对比度；
 * 信息视图承担 Apple Music 里「点开正在播放」的职责：看封面、看来源、改元数据。
 */
@Composable
fun PlayerScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val playback by state.playback.collectAsState()
    val track = state.currentTrack(playback)
    val lyrics = state.lyrics

    val colorScheme = MaterialTheme.colorScheme
    val background = colorScheme.surface

    var tab by remember { mutableStateOf(PlayerTab.Lyrics) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var menuOpen by remember { mutableStateOf(false) }
    var tabIndex by remember { mutableIntStateOf(0) }

    Box(modifier = modifier.fillMaxSize().background(background)) {
        val cover = track?.coverUrl ?: playback.coverUrl

        if (!cover.isNullOrBlank()) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(64.dp),
            )
        }

        Box(modifier = Modifier.fillMaxSize().background(scrimBrush(background)))

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 6.dp, end = 6.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { state.back() }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
                }

                Spacer(Modifier.weight(1f))

                SingleChoiceSegmentedButtonRow {
                    val options = listOf("歌词", "信息")
                    options.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = tabIndex == index,
                            onClick = {
                                tabIndex = index
                                tab = if (index == 0) PlayerTab.Lyrics else PlayerTab.Info
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = Color.White.copy(alpha = 0.22f),
                                activeContentColor = Color.White,
                                activeBorderColor = Color.White.copy(alpha = 0.35f),
                                inactiveContainerColor = Color.Transparent,
                                inactiveContentColor = Color.White.copy(alpha = 0.6f),
                                inactiveBorderColor = Color.White.copy(alpha = 0.2f),
                            ),
                        ) {
                            Text(label)
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
                    }

                    PlayerMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        state = state,
                        track = track,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp),
            ) {
                when (tab) {
                    PlayerTab.Lyrics -> {
                        val position = if (scrubbing) {
                            (playback.durationMs * scrubFraction).toLong()
                        } else {
                            playback.positionMs
                        }
                        val offset = track?.lyricOffsetMs ?: 0L

                        AppleMusicLyrics(
                            lines = lyrics?.lines.orEmpty(),
                            positionMs = position - offset,
                            isPlaying = playback.isPlaying && !scrubbing,
                            onSeek = { target -> Playback.controller.seekTo(target + offset) },
                            style = LyricStyle.Default,
                            litColor = Color.White,
                            baseColor = Color.White,
                            emptyContent = {
                                LyricPlaceholder(
                                    loadState = state.lyricState,
                                    onSearch = { state.openLyricSearch() },
                                    onReload = { track?.let { state.loadLyrics(it) } },
                                )
                            },
                        )
                    }

                    PlayerTab.Info -> TrackInfoPanel(state = state, track = track)
                }
            }

            Controls(
                track = track,
                isPlaying = playback.isPlaying,
                isBuffering = playback.isBuffering,
                durationMs = playback.durationMs,
                positionMs = if (scrubbing) (playback.durationMs * scrubFraction).toLong() else playback.positionMs,
                shuffle = playback.shuffle,
                repeatMode = playback.repeatMode,
                scrubbing = scrubbing,
                onScrub = { fraction ->
                    scrubbing = true
                    scrubFraction = fraction
                },
                onScrubFinished = {
                    scrubbing = false
                    Playback.controller.seekTo((playback.durationMs * scrubFraction).toLong())
                },
            )
        }
    }
}

/** 信息视图：封面、标题信息与来源，附编辑与匹配入口。 */
@Composable
private fun TrackInfoPanel(
    state: FollowAppState,
    track: Track?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))

        CoverArt(
            url = track?.coverUrl,
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .aspectRatio(1f),
            cornerRadius = 20.dp,
        )

        Spacer(Modifier.height(20.dp))

        Text(
            text = track?.title ?: "未在播放",
            style = FollowTypeEmphasized.headlineSmall,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = track?.artist.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (!track?.album.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.album,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(18.dp))

        InfoLine("时长", formatDuration(track?.durationMs ?: 0L))
        InfoLine("曲目编号", track?.bvid ?: "—")
        InfoLine("歌词来源", state.lyrics?.sourceLabel?.ifBlank { "—" } ?: "—")
        InfoLine("元数据来源", track?.metadataSource ?: "哔哩哔哩")
        InfoLine("歌词偏移", "${track?.lyricOffsetMs ?: 0L} ms")

        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (track != null) {
                FilledTonalButton(onClick = { state.openEditTrack(track) }) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("编辑信息")
                }
                FilledTonalButton(onClick = { state.openMatch(track) }) {
                    Icon(Icons.Rounded.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("匹配元数据")
                }
            }
        }

        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.5f),
            modifier = Modifier.width(88.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Controls(
    track: Track?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    durationMs: Long,
    positionMs: Long,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    scrubbing: Boolean,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
        color = colorScheme.surfaceContainer.copy(alpha = 0.72f),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(
                text = track?.title ?: "未在播放",
                style = FollowTypeEmphasized.titleLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track?.artist.orEmpty().ifBlank { "从链接导入开始" },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.66f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(8.dp))

            Slider(
                value = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                onValueChange = onScrub,
                onValueChangeFinished = onScrubFinished,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                ),
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = formatDuration(positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatDuration(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = { Playback.controller.setShuffle(!shuffle) }) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "随机",
                        tint = if (shuffle) colorScheme.primary else Color.White.copy(alpha = 0.7f),
                    )
                }

                IconButton(onClick = { Playback.controller.previous() }) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首", tint = Color.White)
                }

                FilledIconButton(
                    onClick = { Playback.controller.togglePlayPause() },
                    modifier = Modifier.size(62.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = Color.Black,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "暂停" else "播放",
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                IconButton(onClick = { Playback.controller.next() }) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一首", tint = Color.White)
                }

                IconButton(onClick = { Playback.controller.cycleRepeatMode() }) {
                    Icon(
                        imageVector = if (repeatMode == RepeatMode.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "循环",
                        tint = if (repeatMode == RepeatMode.Off) {
                            Color.White.copy(alpha = 0.7f)
                        } else {
                            colorScheme.primary
                        },
                    )
                }
            }

            if (scrubbing) {
                Text(
                    text = "松开跳到此处",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.padding(top = 2.dp),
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
                    color = Color.White.copy(alpha = 0.8f),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "正在匹配歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }

            is LyricLoadState.Failure -> {
                Text(
                    text = loadState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.75f),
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
                    color = Color.White.copy(alpha = 0.7f),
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
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PlayerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    state: FollowAppState,
    track: Track?,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("搜索并更换歌词") },
            onClick = {
                onDismiss()
                state.openLyricSearch()
            },
        )
        DropdownMenuItem(
            text = { Text("歌词提前 0.25 秒") },
            onClick = {
                track?.let { state.adjustLyricOffset(it.id, -250L) }
                onDismiss()
            },
            enabled = track != null,
        )
        DropdownMenuItem(
            text = { Text("歌词延后 0.25 秒") },
            onClick = {
                track?.let { state.adjustLyricOffset(it.id, 250L) }
                onDismiss()
            },
            enabled = track != null,
        )
        DropdownMenuItem(
            text = { Text("重置歌词偏移") },
            onClick = {
                track?.let { state.resetLyricOffset(it.id) }
                onDismiss()
            },
            enabled = track != null,
        )
        DropdownMenuItem(
            text = { Text("编辑歌曲信息") },
            onClick = {
                track?.let { state.openEditTrack(it) }
                onDismiss()
            },
            enabled = track != null,
        )
        DropdownMenuItem(
            text = { Text("匹配元数据") },
            onClick = {
                track?.let { state.openMatch(it) }
                onDismiss()
            },
            enabled = track != null,
        )
        DropdownMenuItem(
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("加入歌单")
                }
            },
            onClick = {
                track?.let { state.openPlaylistPicker(it) }
                onDismiss()
            },
            enabled = track != null,
        )
    }
}

/** 供其他页面复用的空歌词提示行数统计。 */
internal fun lyricLineCount(lines: List<LyricLine>?): Int = lines?.size ?: 0
