package dev.follow.music.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistStat
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.Track
import dev.follow.music.core.artistKey
import dev.follow.music.core.continueListeningTrack
import dev.follow.music.core.recentlyAddedTracks
import dev.follow.music.core.resumePointMs
import dev.follow.music.core.topListenTrackForArtist
import dev.follow.music.core.topListenedArtists
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/** 聚合块入场的总时长；三段错落都落在这一条进度里。 */
private const val HomeEntranceMs = 420

/** 错落入场时每段的位移距离；只挪几像素，不参与布局测量。 */
private val HomeEntranceRise = 6.dp

/** 最近添加横排里每格的封面边长与格宽。 */
private val RecentTileSize = 96.dp

/** 常听艺人圆头像的边长、圆角与格宽。 */
private val ArtistAvatarSize = 56.dp
private val ArtistAvatarCorner = 28.dp
private val ArtistCellWidth = 72.dp

// 聚合块只消费既有字段，入场只播一次
// agents see: .agents/memories/codes/ui-HomeHeader.md#聚合块的入场与高度约束
/**
 * 曲库页的聚合头部：继续收听、最近添加与常听艺人。
 *
 * 只消费既有字段（续播点、加入时间、艺人收听统计），不新增数据层；
 * 各段在没有数据时整块不渲染，因此空曲库与新建曲库都不会露出空洞。
 * 头部本身不带外边距，横向留白由外层列表的 contentPadding 给出。
 */
@Composable
internal fun HomeHeader(
    state: FollowAppState,
    tracks: List<Track>,
    playEntrance: Boolean,
    onEntranceEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val continueTrack = remember(tracks) { continueListeningTrack(tracks) }
    val recentAdded = remember(tracks) { recentlyAddedTracks(tracks) }
    val artists = remember(state.library.artistStats) { topListenedArtists(state.library.artistStats) }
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
        if (continueTrack != null) {
            EntranceSection(reveal = reveal, start = 0f, end = 0.7f) {
                ContinueCard(
                    track = continueTrack,
                    onResume = { state.resumeFrom(continueTrack) },
                )
            }
        }

        if (recentAdded.isNotEmpty()) {
            EntranceSection(reveal = reveal, start = 0.15f, end = 0.85f) {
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

        if (artists.isNotEmpty()) {
            EntranceSection(reveal = reveal, start = 0.3f, end = 1f) {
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

/** 聚合块里的一段：按总进度切片做淡入与上移，只在绘制阶段读进度。 */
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

/** 继续收听卡：大封面、曲名与续播进度，整卡可点即续播。 */
@Composable
private fun ContinueCard(
    track: Track,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeSectionTitle("继续收听")
        Surface(
            onClick = onResume,
            shape = RoundedCornerShape(FollowRadius.extraLarge),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    url = track.coverUrl,
                    modifier = Modifier.size(72.dp),
                    cornerRadius = FollowRadius.large,
                    thumbnailSizePx = ImageThumbMedium,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track.displayArtist.ifBlank { "未知来源" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    ResumeProgress(track = track)
                }
                Spacer(Modifier.width(10.dp))
                // 装饰性图标：整卡已经可点，这里不再套第二层可点击容器。
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 续播进度：一条细轨道加已听时长。 */
@Composable
private fun ResumeProgress(track: Track) {
    val resumeMs = resumePointMs(track)
    val totalMs = track.durationMs
    val fraction = if (totalMs > 0L) (resumeMs.toFloat() / totalMs).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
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
            text = "看到 ${formatDuration(resumeMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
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
            .clip(RoundedCornerShape(FollowRadius.large))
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
            .clip(RoundedCornerShape(FollowRadius.large))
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
