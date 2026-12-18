package dev.follow.music.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistStat
import dev.follow.music.core.DailyListening
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.ListeningStats
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.artistKey
import dev.follow.music.core.continueListeningTrack
import dev.follow.music.core.formatListenDuration
import dev.follow.music.core.playableOnly
import dev.follow.music.core.playlistCoverOf
import dev.follow.music.core.recentlyAddedTracks
import dev.follow.music.core.resumePointMs
import dev.follow.music.core.topListenTrackForArtist
import dev.follow.music.core.topListenedArtists
import dev.follow.music.data.LibraryState
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.ExpandSource
import dev.follow.music.ui.components.LocalExpandOrigins
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.state.navigateTo
import dev.follow.music.ui.state.openArtist
import dev.follow.music.ui.state.openPlaylistEditor
import dev.follow.music.ui.state.play
import dev.follow.music.ui.state.resumeFrom
import dev.follow.music.ui.state.shuffleAll
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.currentIsDarkTheme
import dev.follow.music.ui.theme.rememberFluidColors

/** 聚合块入场动画的总时长；各段的错落入场都在这一条进度内完成。 */
private const val HomeEntranceMs = 420

/** 错落入场时每段的位移距离；只移动几像素，不参与布局测量。 */
private val HomeEntranceRise = 6.dp

/** 主卡封面的边长与播放按钮的边长。 */
private val HeroCoverSize = 104.dp
private val HeroPlaySize = 56.dp

/** 小组件方块的高度：两颗并排时等高。 */
private val WidgetTileHeight = 112.dp

/** 近七日迷你柱状图中柱子的尺寸。 */
private val BarWidth = 3.dp
private val BarGap = 2.dp
private val BarMaxHeight = 14.dp
private val BarMinHeight = 3.dp

/** 最近添加横排中每格的宽度与封面边长。 */
private val RecentTileSize = 96.dp

/** 歌单横排中每格的宽度与封面边长。 */
private val PlaylistTileSize = 112.dp

/** 常听艺人圆头像的边长、圆角与格宽。 */
private val ArtistAvatarSize = 56.dp
private val ArtistAvatarCorner = 28.dp
private val ArtistCellWidth = 72.dp

/** 主卡封面色调的不透明度上限。 */
private const val HeroTintDark = 0.26f
private const val HeroTintLight = 0.14f

// 聚合块只读取既有字段，入场动画只播放一次
// agents see: .agents/memories/codes/ui-HomeHeader.md#聚合块的入场与高度约束
/**
 * 曲库页的聚合头部：主卡（继续收听或开始收听）、今日收听与随机播放、最近添加、
 * 歌单与常听艺人。
 *
 * 只读取既有字段（续播点、加入时间、艺人收听统计、统计快照），不新增数据层；
 * 各段在没有数据时不渲染，因此空曲库与新建曲库都不会出现空白区域。
 * 头部本身不带外边距，横向留白由外层列表的 contentPadding 提供。
 */
@Composable
internal fun HomeHeader(
    state: FollowAppState,
    tracks: List<Track>,
    playEntrance: Boolean,
    onEntranceEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 被播放页遮挡时不订阅曲库与统计快照：起播会替换整份 library 并刷新 stats，
    // 离屏头部随之重组会占用播放页展开动画的渲染时间。
    // agents see: .agents/memories/codes/ui-HomeHeader.md#被播放页遮挡时的快照冻结
    val visible = LocalTabContentVisible.current
    val cachedLibrary = remember { arrayOfNulls<LibraryState>(1) }
    val library = if (visible) {
        state.library.also { cachedLibrary[0] = it }
    } else {
        cachedLibrary[0] ?: state.library
    }
    val cachedStats = remember { arrayOfNulls<ListeningStats>(1) }
    val listeningStats = if (visible) {
        state.stats.also { cachedStats[0] = it }
    } else {
        cachedStats[0] ?: ListeningStats()
    }
    val resumeTrack = remember(tracks) { continueListeningTrack(tracks) }
    // 没有可续播的曲目时主卡不隐藏，改用最新加入的一首作为「开始收听」。
    val heroTrack = remember(resumeTrack, tracks) {
        resumeTrack ?: tracks.playableOnly().maxByOrNull { it.addedAtMs }
    }
    val recentAdded = remember(tracks) { recentlyAddedTracks(tracks) }
    val playlists = library.playlists
    val tracksById = remember(tracks) { tracks.associateBy { it.id } }
    val playlistCovers = remember(playlists, tracksById) {
        playlists.associate { playlist -> playlist.id to playlistCoverOf(playlist, tracksById) }
    }
    val artists = remember(library.artistStats) { topListenedArtists(library.artistStats) }
    val artistCovers = remember(artists, tracks) {
        artists.associate { it.name to topListenTrackForArtist(tracks, it.name)?.coverUrl }
    }

    val reveal = remember { Animatable(if (playEntrance) 0f else 1f) }
    LaunchedEffect(playEntrance) {
        if (!playEntrance) return@LaunchedEffect
        reveal.animateTo(1f, tween(durationMillis = HomeEntranceMs, easing = EmphasizedEasing))
        onEntranceEnd()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (heroTrack != null) {
            EntranceSection(reveal = reveal, start = 0f, end = 0.55f) {
                ContinueHero(
                    track = heroTrack,
                    resuming = resumeTrack != null,
                    onAction = {
                        if (resumeTrack != null) state.resumeFrom(heroTrack) else state.play(heroTrack)
                    },
                )
            }
        }

        EntranceSection(reveal = reveal, start = 0.08f, end = 0.65f) {
            HomeWidgetRow(state = state, stats = listeningStats)
        }

        if (recentAdded.isNotEmpty()) {
            EntranceSection(reveal = reveal, start = 0.18f, end = 0.78f) {
                Column {
                    HomeSectionTitle("最近添加")
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(recentAdded, key = { it.id }) { track ->
                            RecentTrackTile(
                                track = track,
                                onPlay = { state.play(track) },
                            )
                        }
                    }
                }
            }
        }

        if (playlists.isNotEmpty()) {
            EntranceSection(reveal = reveal, start = 0.28f, end = 0.88f) {
                Column {
                    HomeSectionTitle("歌单")
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            PlaylistTile(
                                playlist = playlist,
                                coverUrl = playlistCovers[playlist.id],
                                onClick = { state.navigateTo(Screen.PlaylistDetail(playlist.id)) },
                            )
                        }
                        item(key = "new-playlist") {
                            NewPlaylistTile(onClick = { state.openPlaylistEditor() })
                        }
                    }
                }
            }
        }

        if (artists.isNotEmpty()) {
            EntranceSection(reveal = reveal, start = 0.38f, end = 1f) {
                Column {
                    HomeSectionTitle("常听艺人")
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(artists, key = { artistKey(it.name) }) { stat ->
                            ArtistAvatarTile(
                                stat = stat,
                                coverUrl = artistCovers[stat.name],
                                onClick = { state.openArtist(stat.name) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 聚合块中的一段：按总进度区间淡入并上移，只在绘制阶段读取进度。 */
@Composable
private fun EntranceSection(
    reveal: Animatable<Float, *>,
    start: Float,
    end: Float,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.graphicsLayer {
            val raw = ((reveal.value - start) / (end - start)).coerceIn(0f, 1f)
            alpha = raw
            translationY = (1f - raw) * HomeEntranceRise.toPx()
        },
    ) {
        content()
    }
}

@Composable
private fun HomeSectionTitle(text: String) {
    Text(
        text = text,
        style = FollowTypeEmphasized.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * 主卡：大封面、曲名与续播进度。
 *
 * 有续播点时显示「继续收听」，点击整卡即续播；没有续播点时换成最新加入的一首，
 * 标题改为「开始收听」，不显示进度。底色叠加一层当前封面的色调，与窗口环境色使用同一来源。
 */
@Composable
private fun ContinueHero(
    track: Track,
    resuming: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = currentIsDarkTheme
    val lead = rememberFluidColors(LocalArtworkPalette.current).lead
    val tint = remember(lead, dark) {
        Brush.horizontalGradient(
            0f to lead.copy(alpha = if (dark) HeroTintDark else HeroTintLight),
            1f to Color.Transparent,
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeSectionTitle(if (resuming) "继续收听" else "开始收听")
        Surface(
            onClick = onAction,
            shape = RoundedCornerShape(FollowRadius.extraLarge),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(tint),
                )
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverArt(
                        url = track.coverUrl,
                        modifier = Modifier.size(HeroCoverSize),
                        cornerRadius = FollowRadius.largeIncreased,
                        thumbnailSizePx = ImageThumbMedium,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = track.displayArtist.ifBlank { "未知来源" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (resuming) {
                            Spacer(Modifier.height(12.dp))
                            ResumeProgress(track = track)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    // 装饰性图标：整卡已可点击，这里不再嵌套第二层可点击容器。
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(HeroPlaySize),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 续播进度：进度轨道与「已听 / 总时长」文本。 */
@Composable
private fun ResumeProgress(track: Track) {
    val resumeMs = resumePointMs(track)
    val totalMs = track.durationMs
    val fraction = if (totalMs > 0L) (resumeMs.toFloat() / totalMs).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CapsuleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Text(
            text = "${formatDuration(resumeMs)} / ${formatDuration(totalMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 两颗并排的小组件：今日收听与随机播放。 */
@Composable
private fun HomeWidgetRow(
    state: FollowAppState,
    stats: ListeningStats,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TodayListeningTile(
            state = state,
            stats = stats,
            modifier = Modifier.weight(1f),
        )
        ShuffleTile(
            onShuffle = { state.shuffleAll() },
            modifier = Modifier.weight(1f),
        )
    }
}

/** 今日收听：今日时长、近七日迷你柱状图与连续天数，点击进入统计页。 */
@Composable
private fun TodayListeningTile(
    state: FollowAppState,
    stats: ListeningStats,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = { state.navigateTo(Screen.Stats) },
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.height(WidgetTileHeight),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "今日收听",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = formatListenDuration(stats.todayPlayedMs),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeeklyBars(daily = stats.daily)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (stats.streakDays > 0) "连续 ${stats.streakDays} 天" else "近七日",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 近七日迷你柱状图：高度按窗口内峰值归一化，今日使用实色。 */
@Composable
private fun WeeklyBars(daily: List<DailyListening>) {
    val peak = remember(daily) { daily.maxOfOrNull { it.listenedMs } ?: 0L }
    Row(
        modifier = Modifier.height(BarMaxHeight),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(BarGap),
    ) {
        daily.forEachIndexed { index, day ->
            val ratio = if (peak > 0L) (day.listenedMs.toFloat() / peak).coerceIn(0f, 1f) else 0f
            Box(
                modifier = Modifier
                    .width(BarWidth)
                    .height(BarMinHeight + (BarMaxHeight - BarMinHeight) * ratio)
                    .clip(CapsuleShape)
                    .background(
                        if (index == daily.lastIndex) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                        },
                    ),
            )
        }
    }
}

/** 随机播放：从曲库随机抽取一首开始播放。 */
@Composable
private fun ShuffleTile(
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onShuffle,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.height(WidgetTileHeight),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "随机播放",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = "来一首",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = "从曲库随机播放",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 歌单的一格：封面在上，名称与歌曲数在下面。 */
@Composable
private fun PlaylistTile(
    playlist: Playlist,
    coverUrl: String?,
    onClick: () -> Unit,
) {
    // 进入歌单详情时从这一格展开、封面变形到详情页大封面
    val origins = LocalExpandOrigins.current
    val density = LocalDensity.current
    val coverCornerPx = with(density) { FollowRadius.large.toPx() }
    var tileRect by remember { mutableStateOf<Rect?>(null) }
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    fun reportBounds() {
        val tile = tileRect ?: return
        origins?.record(
            playlist.id,
            ExpandSource(tile, coverCornerPx, coverRect ?: Rect.Zero, coverCornerPx),
        )
    }
    Column(
        modifier = Modifier
            .width(PlaylistTileSize)
            .onGloballyPositioned { coordinates ->
                tileRect = coordinates.boundsInRoot()
                reportBounds()
            }
            .clickable {
                origins?.request(playlist.id)
                onClick()
            },
    ) {
        CoverArt(
            url = coverUrl,
            modifier = Modifier
                .size(PlaylistTileSize)
                .onGloballyPositioned { coordinates ->
                    coverRect = coordinates.boundsInRoot()
                    reportBounds()
                },
            cornerRadius = FollowRadius.large,
            thumbnailSizePx = ImageThumbMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${playlist.trackIds.size} 首",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 歌单横排末尾的新建歌单入口。 */
@Composable
private fun NewPlaylistTile(onClick: () -> Unit) {
    Column(modifier = Modifier.width(PlaylistTileSize)) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(FollowRadius.large),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.size(PlaylistTileSize),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "新建歌单",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 最近添加的一格：封面在上，标题与艺人各一行。 */
@Composable
private fun RecentTrackTile(
    track: Track,
    onPlay: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(RecentTileSize)
            .clickable(onClick = onPlay),
    ) {
        CoverArt(
            url = track.coverUrl,
            modifier = Modifier.size(RecentTileSize),
            cornerRadius = FollowRadius.large,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.displayArtist.ifBlank { "未知来源" },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 常听艺人的一格：圆形头像在上，名字居中在下。 */
@Composable
private fun ArtistAvatarTile(
    stat: ArtistStat,
    coverUrl: String?,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(ArtistCellWidth)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CoverArt(
            url = coverUrl,
            modifier = Modifier.size(ArtistAvatarSize),
            cornerRadius = ArtistAvatarCorner,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stat.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
