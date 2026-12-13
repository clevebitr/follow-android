package dev.follow.music.ui.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistListening
import dev.follow.music.core.DailyListening
import dev.follow.music.core.ListeningStats
import dev.follow.music.core.RecentPlay
import dev.follow.music.core.Track
import dev.follow.music.core.TrackListening
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import kotlin.math.roundToInt

/**
 * 统计组件墙。
 *
 * 取代原来的封面墙：一屏由若干张尺寸不一的卡片拼成，卡片只描述数据本身
 * （今日收听、累计时长、近七日走势、常听艺人、常听曲目、最近播放），
 * 不承担浏览曲库的职责，因此不需要拖动与缩放。
 */
@Composable
fun StatsWall(
    state: FollowAppState,
    onPlay: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stats = remember(state.library.tracks, state.library.history) { state.stats() }
    val gridState = rememberLazyStaggeredGridState()

    Column(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 20.dp)) {
            Text(
                text = "统计",
                style = FollowTypeEmphasized.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (stats.isEmpty) "还没有可以统计的数据" else "共 ${stats.trackCount} 首 · ${stats.totalPlayCount} 次播放",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (stats.isEmpty) {
            EmptyStats()
            return@Column
        }

        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp),
            verticalItemSpacing = 10.dp,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = StaggeredGridItemSpan.FullLine) {
                TodayHero(stats = stats)
            }

            item {
                MetricCard(
                    icon = Icons.Rounded.Timer,
                    label = "累计收听",
                    value = formatListened(stats.totalPlayedMs),
                    caption = "曲库总时长 ${formatListened(stats.totalDurationMs)}",
                )
            }

            item {
                MetricCard(
                    icon = Icons.Rounded.GraphicEq,
                    label = "播放次数",
                    value = "${stats.totalPlayCount}",
                    caption = "平均每首 ${averagePlays(stats)} 次",
                )
            }

            item(span = StaggeredGridItemSpan.FullLine) {
                WeeklyCard(daily = stats.daily)
            }

            if (stats.topArtists.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine) {
                    ArtistCard(artists = stats.topArtists)
                }
            }

            if (stats.topTracks.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine) {
                    TrackCard(tracks = stats.topTracks, onPlay = onPlay)
                }
            }

            if (stats.recent.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine) {
                    RecentCard(records = stats.recent, onPlay = onPlay)
                }
            }
        }
    }
}

/** 今日收听作为头牌卡片，附带连续天数。 */
@Composable
private fun TodayHero(stats: ListeningStats) {
    val entrance = rememberEntrance()

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "今日收听",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = formatListened(stats.todayPlayedMs),
                style = FollowTypeEmphasized.displaySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(12.dp))

            val filled = MaterialTheme.colorScheme.onPrimaryContainer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CapsuleShape)
                    .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))
                    // 进度条只在绘制阶段读动画值，生长过程不触发测量与布局。
                    .drawBehind {
                        val width = size.width * stats.todayPeakRatio * entrance.value
                        if (width <= 0f) return@drawBehind
                        drawRoundRect(
                            color = filled,
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    },
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = if (stats.streakDays > 0) {
                    "连续 ${stats.streakDays} 天有收听记录"
                } else {
                    "今天还没有播放记录"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
            )
        }
    }
}

/** 小尺寸指标卡：一个数字加一行说明。 */
@Composable
private fun MetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    caption: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = value,
                style = FollowTypeEmphasized.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 近七日柱状图，柱高按窗口内峰值归一。 */
@Composable
private fun WeeklyCard(daily: List<DailyListening>) {
    val entrance = rememberEntrance()
    val peak = daily.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "近七日",
                style = FollowTypeEmphasized.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(14.dp))

            val primary = MaterialTheme.colorScheme.primary
            val barHeight = with(LocalDensity.current) { MAX_BAR_HEIGHT_DP.dp.toPx() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MAX_BAR_HEIGHT_DP.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                daily.forEachIndexed { index, entry ->
                    val ratio = (entry.listenedMs.toFloat() / peak).coerceIn(0f, 1f)
                    val color = if (index == daily.lastIndex) primary else primary.copy(alpha = 0.34f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .drawBehind {
                                val height = barHeight.coerceAtMost(size.height) * ratio * entrance.value
                                if (height <= 0f) return@drawBehind
                                drawRoundRect(
                                    color = color,
                                    topLeft = Offset(0f, size.height - height),
                                    size = Size(size.width, height),
                                    cornerRadius = CornerRadius(size.width / 6f),
                                )
                            },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                daily.forEachIndexed { index, _ ->
                    Text(
                        text = dayLabel(index, daily.lastIndex),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistCard(artists: List<ArtistListening>) {
    val peak = artists.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "常听艺人",
                    style = FollowTypeEmphasized.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.height(12.dp))

            artists.forEach { artist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = artist.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(96.dp),
                    )
                    val barColor = MaterialTheme.colorScheme.primary
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(CapsuleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .drawBehind {
                                val width = size.width * (artist.listenedMs.toFloat() / peak).coerceIn(0.04f, 1f)
                                drawRoundRect(
                                    color = barColor,
                                    size = Size(width, size.height),
                                    cornerRadius = CornerRadius(size.height / 2f),
                                )
                            },
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = formatListened(artist.listenedMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackCard(
    tracks: List<TrackListening>,
    onPlay: (Track) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "听得最多",
                    style = FollowTypeEmphasized.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.height(10.dp))

            tracks.forEachIndexed { index, entry ->
                Surface(
                    onClick = { onPlay(entry.track) },
                    color = Color.Transparent,
                    shape = RoundedCornerShape(FollowRadius.medium),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(18.dp),
                        )
                        CoverArt(
                            url = entry.track.coverUrl,
                            modifier = Modifier.size(38.dp),
                            cornerRadius = FollowRadius.small,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.track.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${entry.track.artist.ifBlank { "未知艺人" }} · ${entry.playCount} 次",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = formatListened(entry.listenedMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentCard(
    records: List<RecentPlay>,
    onPlay: (Track) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "最近播放",
                style = FollowTypeEmphasized.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))

            records.forEach { entry ->
                Surface(
                    onClick = { onPlay(entry.track) },
                    color = Color.Transparent,
                    shape = RoundedCornerShape(FollowRadius.medium),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.track.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatRelative(entry.record.startedAtMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStats() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "还没有收听数据",
            style = FollowTypeEmphasized.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "导入第一首曲目并播放，这里会开始记录收听时长与常听的艺人。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 入场时把条形与柱状图从零长到目标值，避免整屏数据一次性弹出。 */
@Composable
private fun rememberEntrance(): State<Float> {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }

    return animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 260f),
        label = "entrance",
    )
}

private fun dayLabel(index: Int, lastIndex: Int): String = when (lastIndex - index) {
    0 -> "今天"
    1 -> "昨天"
    else -> "${lastIndex - index} 天前"
}

private fun averagePlays(stats: ListeningStats): String {
    if (stats.trackCount <= 0) return "0"
    val average = stats.totalPlayCount.toFloat() / stats.trackCount
    return (average * 10).roundToInt().let { "${it / 10}.${it % 10}" }
}

/** 时长按中文阅读习惯取最大两个量级。 */
internal fun formatListened(millis: Long): String {
    if (millis <= 0L) return "0 分钟"
    val totalMinutes = millis / 60_000L
    if (totalMinutes < 1L) return "不到 1 分钟"
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours <= 0 -> "$minutes 分钟"
        minutes == 0L -> "$hours 小时"
        else -> "$hours 小时 $minutes 分"
    }
}

/** 相对时间只精确到天，播放列表不需要秒级精度。 */
private fun formatRelative(startedAtMs: Long): String {
    val elapsed = (nowMillis() - startedAtMs).coerceAtLeast(0L)
    val minutes = elapsed / 60_000L
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "$minutes 分钟前"
        minutes < 60 * 24 -> "${minutes / 60} 小时前"
        else -> "${minutes / (60 * 24)} 天前"
    }
}

private fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

private const val MAX_BAR_HEIGHT_DP = 84
