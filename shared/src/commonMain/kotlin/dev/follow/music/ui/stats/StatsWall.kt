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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistListening
import dev.follow.music.core.DailyListening
import dev.follow.music.core.ListeningStats
import dev.follow.music.core.RecentPlay
import dev.follow.music.core.Track
import dev.follow.music.core.formatListenDuration
import dev.follow.music.core.formatRelativeTime
import dev.follow.music.core.TrackListening
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import kotlin.math.roundToInt

/**
 * 统计组件墙。
 *
 * 由若干尺寸不同的卡片组成，卡片只展示统计数据本身
 * （今日收听、累计时长、近七日走势、常听艺人、常听曲目、最近播放），
 * 不负责浏览曲库，因此不支持拖动与缩放。
 */
@Composable
fun StatsWall(
    state: FollowAppState,
    onPlay: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 统计在状态中枢中后台计算，这里只读取快照，切换页面首帧不做聚合。
    // 被播放页遮挡或停留在其他分区时不订阅 stats：每次开始播放都会刷新统计，
    // 离屏的统计墙随之重组会占用播放页展开动画的渲染时间。
    // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
    val visible = LocalTabContentVisible.current
    val cachedStats = remember { arrayOfNulls<ListeningStats>(1) }
    val stats = if (visible) {
        state.stats.also { cachedStats[0] = it }
    } else {
        cachedStats[0] ?: EmptyListeningStats
    }
    val gridState = rememberLazyStaggeredGridState()
    val topBar = rememberFollowTopBarState()
    val window = LocalWindowSize.current

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "统计",
            state = topBar,
        )

        if (stats.isEmpty) {
            EmptyStats()
            return@Column
        }

        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(window.statsColumns),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBar.nestedScrollConnection)
                .topEdgeFade(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = LocalBottomBarsInset.current.value + 24.dp,
            ),
            verticalItemSpacing = 10.dp,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = StaggeredGridItemSpan.FullLine) {
                FollowSectionCaption(
                    text = "共 ${stats.trackCount} 首 · ${stats.totalPlayCount} 次播放",
                    modifier = Modifier.padding(start = 4.dp),
                )
            }

            item(span = StaggeredGridItemSpan.FullLine) {
                TodayHero(stats = stats)
            }

            item {
                MetricCard(
                    icon = Icons.Rounded.Timer,
                    label = "累计收听",
                    value = formatListenDuration(stats.totalPlayedMs),
                    caption = "曲库总时长 ${formatListenDuration(stats.totalDurationMs)}",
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

            item(span = StaggeredGridItemSpan.FullLine) {
                HeatmapCard(heatmap = stats.heatmap)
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

/** 离屏且尚未打开过统计页时的占位空快照，不读取状态中枢的实时统计。 */
private val EmptyListeningStats = ListeningStats()

/** 今日收听主卡片，同时显示连续收听天数。 */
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
                text = formatListenDuration(stats.todayPlayedMs),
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
                    // 进度条只在绘制阶段读取动画值，展开过程不触发测量与布局。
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

/** 小尺寸指标卡，显示一个数值和说明文字。 */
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

/** 近七日柱状图，柱高按窗口内最大值归一化。 */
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
                        text = formatListenDuration(artist.listenedMs),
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
                                text = "${entry.track.displayArtist.ifBlank { "未知艺人" }} · ${entry.playCount} 次",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = formatListenDuration(entry.listenedMs),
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
                            text = formatRelativeTime(entry.record.startedAtMs, kotlin.time.Clock.System.now().toEpochMilliseconds()),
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

/**
 * 收听热力图：十二周 × 七天，格子按当日收听时长分五档着色。
 *
 * 分档使用绝对分钟数而非相对峰值，否则数据较少时大多数格子都会是最亮档。
 * 网格一次绘制完成，八十四个格子不产生多次布局。
 */
@Composable
private fun HeatmapCard(heatmap: List<List<DailyListening>>) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "收听热力图",
                    style = FollowTypeEmphasized.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${heatmap.size} 周",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))

            val colors = heatmapColors()
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(HEATMAP_ASPECT_RATIO),
            ) {
                if (heatmap.isEmpty()) return@Canvas
                val columns = heatmap.size
                val rows = 7
                val gap = 3.dp.toPx()
                val cell = minOf(
                    (size.width - gap * (columns - 1)) / columns,
                    (size.height - gap * (rows - 1)) / rows,
                )
                if (cell <= 0f) return@Canvas

                val gridWidth = cell * columns + gap * (columns - 1)
                val gridHeight = cell * rows + gap * (rows - 1)
                val left = (size.width - gridWidth) / 2f
                val top = (size.height - gridHeight) / 2f
                val radius = CornerRadius(cell * 0.24f)

                heatmap.forEachIndexed { column, week ->
                    week.forEachIndexed { row, day ->
                        val level = heatLevel(day.listenedMs)
                        drawRoundRect(
                            color = colors[level],
                            topLeft = Offset(left + column * (cell + gap), top + row * (cell + gap)),
                            size = Size(cell, cell),
                            cornerRadius = radius,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "少",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    heatmapColors().forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(color),
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "多",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "每格一天",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 五档色阶：零值使用容器色，其余逐档加深，最高档使用主色。 */
@Composable
private fun heatmapColors(): List<Color> {
    val primary = MaterialTheme.colorScheme.primary
    return listOf(
        MaterialTheme.colorScheme.surfaceContainerHighest,
        primary.copy(alpha = 0.22f),
        primary.copy(alpha = 0.42f),
        primary.copy(alpha = 0.68f),
        primary,
    )
}

/** 按当日收听分钟数分档；0 分钟为第 0 档，10 分钟以下为第 1 档。 */
private fun heatLevel(listenedMs: Long): Int {
    val minutes = listenedMs / 60_000L
    return when {
        minutes <= 0L -> 0
        minutes < 10L -> 1
        minutes < 30L -> 2
        minutes < 60L -> 3
        else -> 4
    }
}

/** 入场时将进度条和柱状图从零动画到目标值；仅在首次进入统计页时播放，切换页面不重放。 */
@Composable
private fun rememberEntrance(): State<Float> {
    var started by remember { mutableStateOf(entrancePlayed) }
    LaunchedEffect(Unit) {
        if (!entrancePlayed) {
            entrancePlayed = true
            started = true
        }
    }

    return animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 260f),
        label = "entrance",
    )
}

/** 入场动效是否已播放；进程内只播放一次，切换页面后不重放。 */
private var entrancePlayed = false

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

private const val MAX_BAR_HEIGHT_DP = 84

/** 热力图区宽高比：十二列七行加间隙后的近似值，留白由绘制时居中处理。 */
private const val HEATMAP_ASPECT_RATIO = 1.9f
