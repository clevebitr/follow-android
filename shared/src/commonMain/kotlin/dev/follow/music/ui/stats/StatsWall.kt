package dev.follow.music.ui.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.BarStack
import dev.follow.music.ui.components.StackedBarChart
import dev.follow.music.ui.components.ListRow
import dev.follow.music.ui.components.SectionCard
import dev.follow.music.core.ArtistListening
import dev.follow.music.core.DailyListening
import dev.follow.music.core.ListeningStats
import dev.follow.music.core.RecentPlay
import dev.follow.music.core.StatsWidgetArtists
import dev.follow.music.core.StatsWidgetConfig
import dev.follow.music.core.StatsWidgetHeatmap
import dev.follow.music.core.StatsWidgetPlayCount
import dev.follow.music.core.StatsWidgetRecent
import dev.follow.music.core.StatsWidgetToday
import dev.follow.music.core.StatsWidgetTotalTime
import dev.follow.music.core.StatsWidgetTracks
import dev.follow.music.core.StatsWidgetWeekly
import dev.follow.music.core.Track
import dev.follow.music.core.TrackListening
import dev.follow.music.core.cellSpan
import dev.follow.music.core.formatListenDuration
import dev.follow.music.core.formatRelativeTime
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.desktop.LocalDesktopLayout
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.link.LanLinkTopBarAction
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.commitStatsLayout
import dev.follow.music.ui.state.previewStatsLayout
import dev.follow.music.ui.state.resetStatsLayout
import dev.follow.music.ui.state.updateStatsLayout
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import kotlin.math.roundToInt

/**
 * 统计组件墙。
 *
 * 卡片只展示统计数据本身（今日收听、累计时长、近七日走势、常听艺人、常听曲目、最近播放）。
 * 顶栏「编辑」进入编辑态：卡片可调列宽与高度档位、长按拖柄拖动排序、隐藏或恢复，
 * 其余卡片按网格自动顺排；布局顺序、尺寸与隐藏状态存放在数据库的键值表中。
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
    val gridState = rememberLazyGridState()
    val topBar = rememberFollowTopBarState()
    val window = LocalWindowSize.current
    val columns = window.statsColumns
    val haptics = LocalHapticFeedback.current

    var editing by remember { mutableStateOf(false) }
    var tuneWidgetId by remember { mutableStateOf<String?>(null) }

    val layout = state.statsLayout
    val displayedWidgets = layout.widgets.filter { !it.hidden && statsWidgetHasData(it.id, stats) }
    val hiddenWidgets = layout.widgets.filter { it.hidden }
    val rowHeights = statsRowHeights(displayedWidgets, columns)

    // 网格的第 0 项是统计说明，可见组件从下标 1 开始，拖动回调的索引要先减去 1。
    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        val currentWidgets = state.statsLayout.widgets
        val displayedIds = currentWidgets
            .filter { !it.hidden && statsWidgetHasData(it.id, stats) }
            .map { it.id }
        val fromIndex = from.index - 1
        val toIndex = to.index - 1
        if (fromIndex !in displayedIds.indices || toIndex !in displayedIds.indices) {
            return@rememberReorderableLazyGridState
        }
        val reordered = reorderDisplayedWidgets(currentWidgets, displayedIds, fromIndex, toIndex)
        state.previewStatsLayout(state.statsLayout.copy(widgets = reordered))
    }

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "统计",
            state = topBar,
            actions = {
                if (!stats.isEmpty) {
                    if (editing) {
                        IconButton(onClick = {
                            state.resetStatsLayout()
                            tuneWidgetId = null
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "重置默认布局",
                            )
                        }
                        IconButton(onClick = {
                            editing = false
                            tuneWidgetId = null
                            state.commitStatsLayout()
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "完成编辑",
                            )
                        }
                    } else {
                        IconButton(onClick = { editing = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "编辑组件",
                            )
                        }
                    }
                }
                LanLinkTopBarAction(state = state)
            },
        )

        if (stats.isEmpty) {
            EmptyStats()
            return@Column
        }

        if (!editing && displayedWidgets.isEmpty()) {
            AllHiddenHint()
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FollowSectionCaption(
                    text = if (editing) {
                        "长按拖柄拖动排序，点调整按钮设置列宽与高度"
                    } else {
                        "共 ${stats.trackCount} 首 · ${stats.totalPlayCount} 次播放"
                    },
                    modifier = Modifier.padding(start = 4.dp),
                )
            }

            items(
                items = displayedWidgets,
                key = { it.id },
                span = { config -> GridItemSpan(config.width.cellSpan(columns)) },
            ) { config ->
                val rowHeight = rowHeights[config.id]
                    ?: statsWidgetTargetHeight(config.id, config.height)
                // 非编辑态不套排序包装：它会逐项启用位移动画并上报位置，只是浏览时这些工作都用不上。
                if (editing) {
                    ReorderableItem(reorderState, key = config.id) { isDragging ->
                        StatsWidgetCell(
                            config = config,
                            rowHeight = rowHeight,
                            columns = columns,
                            stats = stats,
                            editing = true,
                            dragging = isDragging,
                            // 桌面端按下手柄即可拖动；触屏保留长按，避免误触。
                            handleModifier = if (LocalDesktopLayout.current) {
                                Modifier.draggableHandle(
                                    onDragStopped = { state.commitStatsLayout() },
                                )
                            } else {
                                Modifier.longPressDraggableHandle(
                                    onDragStarted = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragStopped = { state.commitStatsLayout() },
                                )
                            },
                            onPlay = onPlay,
                            onTune = { tuneWidgetId = config.id },
                            onHide = {
                                val current = state.statsLayout
                                state.updateStatsLayout(
                                    current.copy(
                                        widgets = current.widgets.map {
                                            if (it.id == config.id) it.copy(hidden = true) else it
                                        },
                                    ),
                                )
                                tuneWidgetId = null
                            },
                        )
                    }
                } else {
                    StatsWidgetCell(
                        config = config,
                        rowHeight = rowHeight,
                        columns = columns,
                        stats = stats,
                        editing = false,
                        dragging = false,
                        handleModifier = Modifier,
                        onPlay = onPlay,
                        onTune = {},
                        onHide = {},
                    )
                }
            }

            if (editing && hiddenWidgets.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HiddenWidgetsCard(
                        hidden = hiddenWidgets,
                        onRestore = { id ->
                            val current = state.statsLayout
                            state.updateStatsLayout(
                                current.copy(
                                    widgets = current.widgets.map {
                                        if (it.id == id) it.copy(hidden = false) else it
                                    },
                                ),
                            )
                        },
                    )
                }
            }
        }
    }

    val tuningConfig = tuneWidgetId?.let { id -> layout.widgets.firstOrNull { it.id == id } }
    if (tuningConfig != null) {
        StatsWidgetTuneSheet(
            config = tuningConfig,
            columns = columns,
            onWidthChange = { width ->
                val current = state.statsLayout
                state.updateStatsLayout(
                    current.copy(
                        widgets = current.widgets.map {
                            if (it.id == tuningConfig.id) it.copy(width = width) else it
                        },
                    ),
                )
            },
            onHeightChange = { height ->
                val current = state.statsLayout
                state.updateStatsLayout(
                    current.copy(
                        widgets = current.widgets.map {
                            if (it.id == tuningConfig.id) it.copy(height = height) else it
                        },
                    ),
                )
            },
            onHide = {
                val current = state.statsLayout
                state.updateStatsLayout(
                    current.copy(
                        widgets = current.widgets.map {
                            if (it.id == tuningConfig.id) it.copy(hidden = true) else it
                        },
                    ),
                )
                tuneWidgetId = null
            },
            onDismiss = { tuneWidgetId = null },
        )
    }
}

/** 离屏且尚未打开过统计页时的占位空快照，不读取状态中枢的实时统计。 */
private val EmptyListeningStats = ListeningStats()

/** 统计页单个组件的外框：编辑态顶部附带尺寸与拖动手柄，卡片内容按行高铺满。 */
@Composable
private fun StatsWidgetCell(
    config: StatsWidgetConfig,
    rowHeight: Dp,
    columns: Int,
    stats: ListeningStats,
    editing: Boolean,
    dragging: Boolean,
    handleModifier: Modifier,
    onPlay: (Track) -> Unit,
    onTune: () -> Unit,
    onHide: () -> Unit,
) {
    Column(
        modifier = if (dragging) {
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val scale = 1.02f
                    scaleX = scale
                    scaleY = scale
                    alpha = 0.94f
                }
        } else {
            Modifier.fillMaxWidth()
        },
    ) {
        if (editing) {
            StatsWidgetEditStrip(
                config = config,
                columns = columns,
                handleModifier = handleModifier,
                onTune = onTune,
                onHide = onHide,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight),
        ) {
            StatsWidgetContent(
                config = config,
                stats = stats,
                editing = editing,
                onPlay = onPlay,
            )
        }
    }
}

/** 按组件类型渲染对应卡片；卡片高度由所在行决定，内容按实测可用宽高自适应。 */
@Composable
private fun StatsWidgetContent(
    config: StatsWidgetConfig,
    stats: ListeningStats,
    editing: Boolean,
    onPlay: (Track) -> Unit,
) {
    val cardModifier = Modifier.fillMaxSize()
    when (config.id) {
        StatsWidgetToday -> TodayHero(stats = stats, modifier = cardModifier)
        StatsWidgetTotalTime -> MetricCard(
            icon = Icons.Rounded.Timer,
            label = "累计收听",
            value = formatListenDuration(stats.totalPlayedMs),
            caption = "曲库总时长 ${formatListenDuration(stats.totalDurationMs)}",
            modifier = cardModifier,
        )
        StatsWidgetPlayCount -> MetricCard(
            icon = Icons.Rounded.GraphicEq,
            label = "播放次数",
            value = "${stats.totalPlayCount}",
            caption = "平均每首 ${averagePlays(stats)} 次",
            modifier = cardModifier,
        )
        StatsWidgetWeekly -> WeeklyCard(daily = stats.daily, modifier = cardModifier)
        StatsWidgetHeatmap -> HeatmapCard(heatmap = stats.heatmap, modifier = cardModifier)
        StatsWidgetArtists -> ArtistCard(artists = stats.topArtists, modifier = cardModifier)
        StatsWidgetTracks -> TrackCard(
            tracks = stats.topTracks,
            onPlay = if (editing) null else onPlay,
            modifier = cardModifier,
        )
        StatsWidgetRecent -> RecentCard(
            records = stats.recent,
            onPlay = if (editing) null else onPlay,
            modifier = cardModifier,
        )
    }
}

/** 卡片内容宽度低于该值时使用窄布局，隐藏次要列并改为两行。 */
private val NarrowContentWidth = 190.dp

/** 今日收听主卡片，同时显示连续收听天数。 */
@Composable
private fun TodayHero(stats: ListeningStats, modifier: Modifier = Modifier) {
    val entrance = rememberEntrance()
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    SectionCard(
        modifier = modifier,
        title = "今日收听",
        titleColor = content.copy(alpha = 0.7f),
        titleStyle = MaterialTheme.typography.labelLarge,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
        titleTrailing = {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = content.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            val compactWidth = maxWidth < NarrowContentWidth
            val valueStyle = when {
                maxHeight >= 112.dp && !compactWidth -> FollowTypeEmphasized.displayMedium
                maxHeight >= 76.dp && !compactWidth -> FollowTypeEmphasized.displaySmall
                else -> FollowTypeEmphasized.titleLarge
            }
            val showStreak = maxHeight >= 64.dp
            val peakMs = stats.daily.maxOfOrNull { it.listenedMs } ?: 0L
            val showPeak = maxHeight >= 118.dp && !compactWidth && peakMs > 0L
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatListenDuration(stats.todayPlayedMs),
                    style = valueStyle,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { (stats.todayPeakRatio * entrance.value).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = content,
                    trackColor = content.copy(alpha = 0.16f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                if (showStreak || showPeak) {
                    Column {
                        if (showStreak) {
                            Text(
                                text = if (stats.streakDays > 0) {
                                    "连续 ${stats.streakDays} 天有收听记录"
                                } else {
                                    "今天还没有播放记录"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = content.copy(alpha = 0.72f),
                            )
                        }
                        if (showPeak) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "近七日最高 ${formatListenDuration(peakMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = content.copy(alpha = 0.72f),
                            )
                        }
                    }
                }
            }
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
    modifier: Modifier = Modifier,
) {
    SectionCard(
        modifier = modifier,
        title = label,
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleStyle = FollowTypeEmphasized.labelLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
        titleTrailing = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            val compactWidth = maxWidth < NarrowContentWidth
            val valueStyle = when {
                maxHeight >= 76.dp && !compactWidth -> FollowTypeEmphasized.headlineSmall
                maxHeight >= 44.dp -> FollowTypeEmphasized.titleLarge
                else -> FollowTypeEmphasized.titleMedium
            }
            val showCaption = maxHeight >= 44.dp
            val captionMaxLines = if (maxHeight >= 76.dp) 3 else 2
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = if (showCaption) Arrangement.SpaceBetween else Arrangement.Center,
            ) {
                Text(
                    text = value,
                    style = valueStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showCaption) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = captionMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 近七日柱状图，柱高按窗口内最大值归一化，图表填满卡片剩余高度。 */
@Composable
private fun WeeklyCard(daily: List<DailyListening>, modifier: Modifier = Modifier) {
    val entrance = rememberEntrance()
    val peak = daily.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L
    val primary = MaterialTheme.colorScheme.primary
    SectionCard(
        modifier = modifier,
        title = "近七日",
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleStyle = FollowTypeEmphasized.titleSmall,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            val compactWidth = maxWidth < NarrowContentWidth
            Column(modifier = Modifier.fillMaxSize()) {
                StackedBarChart(
                    bars = daily.mapIndexed { index, entry ->
                        BarStack(
                            values = listOf(entry.listenedMs.toFloat()),
                            dimmed = index != daily.lastIndex,
                        )
                    },
                    segmentColors = listOf(primary),
                    // 入场时逐步抬高坐标上限，柱子随之从零长到目标高度。
                    maxTotal = peak.toFloat() / entrance.value.coerceAtLeast(0.01f),
                    barWidthFraction = 0.7f,
                    gridColor = Color.Transparent,
                    dimmedAlpha = 0.34f,
                    cornerRadius = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    daily.forEachIndexed { index, _ ->
                        val label = if (compactWidth) {
                            if (index == daily.lastIndex) "今" else ""
                        } else {
                            dayLabel(index, daily.lastIndex)
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** 常听艺人：按可用高度决定显示条数，窄卡片改为名称与时长一行、进度条一行。 */
@Composable
private fun ArtistCard(artists: List<ArtistListening>, modifier: Modifier = Modifier) {
    val peak = artists.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L
    val primary = MaterialTheme.colorScheme.primary
    SectionCard(
        modifier = modifier,
        title = "常听艺人",
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleStyle = FollowTypeEmphasized.titleSmall,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
        titleTrailing = {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = primary,
                modifier = Modifier.size(18.dp),
            )
        },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            val compactWidth = maxWidth < NarrowContentWidth
            val rowHeight = if (compactWidth) 40.dp else 30.dp
            val visibleCount = (maxHeight.value / rowHeight.value).toInt().coerceIn(1, artists.size)
            Column(modifier = Modifier.fillMaxWidth()) {
                artists.take(visibleCount).forEach { artist ->
                    val progress = { (artist.listenedMs.toFloat() / peak).coerceIn(0.04f, 1f) }
                    if (compactWidth) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = artist.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = formatListenDuration(artist.listenedMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = progress,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp),
                                color = primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round,
                                gapSize = 0.dp,
                                drawStopIndicator = {},
                            )
                        }
                    } else {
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
                            LinearProgressIndicator(
                                progress = progress,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp),
                                color = primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round,
                                gapSize = 0.dp,
                                drawStopIndicator = {},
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
    }
}

/** 听得最多：按可用高度决定显示条数，窄卡片隐藏封面与尾部时长。 */
@Composable
private fun TrackCard(
    tracks: List<TrackListening>,
    onPlay: ((Track) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        modifier = modifier,
        title = "听得最多",
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleStyle = FollowTypeEmphasized.titleSmall,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
        titleTrailing = {
            Icon(
                imageVector = Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            val compactWidth = maxWidth < NarrowContentWidth
            val rowHeight = 48.dp
            val visibleCount = (maxHeight.value / rowHeight.value).toInt().coerceIn(1, tracks.size)
            Column(modifier = Modifier.fillMaxWidth()) {
                tracks.take(visibleCount).forEachIndexed { index, entry ->
                    val trailing: (@Composable () -> Unit)? = if (compactWidth) {
                        null
                    } else {
                        {
                            Text(
                                text = formatListenDuration(entry.listenedMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ListRow(
                        title = entry.track.title,
                        subtitle = "${entry.track.displayArtist.ifBlank { "未知艺人" }} · ${entry.playCount} 次",
                        leading = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(18.dp),
                                )
                                if (!compactWidth) {
                                    CoverArt(
                                        url = entry.track.coverUrl,
                                        modifier = Modifier.size(38.dp),
                                        cornerRadius = FollowRadius.small,
                                    )
                                }
                            }
                        },
                        trailing = trailing,
                        onClick = onPlay?.let { play -> { play(entry.track) } },
                        titleStyle = MaterialTheme.typography.bodyMedium,
                        subtitleStyle = MaterialTheme.typography.labelSmall,
                        subtitleMaxLines = 1,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/** 最近播放：按可用高度决定显示条数，窄卡片隐藏相对时间。 */
@Composable
private fun RecentCard(
    records: List<RecentPlay>,
    onPlay: ((Track) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val nowMs = kotlin.time.Clock.System.now().toEpochMilliseconds()
    SectionCard(
        modifier = modifier,
        title = "最近播放",
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleStyle = FollowTypeEmphasized.titleSmall,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            val compactWidth = maxWidth < NarrowContentWidth
            val rowHeight = 30.dp
            val visibleCount = (maxHeight.value / rowHeight.value).toInt().coerceIn(1, records.size)
            Column(modifier = Modifier.fillMaxWidth()) {
                records.take(visibleCount).forEach { entry ->
                    val trailing: (@Composable () -> Unit)? = if (compactWidth) {
                        null
                    } else {
                        {
                            Text(
                                text = formatRelativeTime(entry.record.startedAtMs, nowMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ListRow(
                        title = entry.track.title,
                        trailing = trailing,
                        onClick = onPlay?.let { play -> { play(entry.track) } },
                        titleStyle = MaterialTheme.typography.bodyMedium,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AllHiddenHint() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "所有组件已隐藏",
            style = FollowTypeEmphasized.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "点右上角编辑按钮，在已隐藏的组件里恢复。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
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
 * 收听热力图：按周对齐、每列七天，格子按当日收听时长分五档着色。
 *
 * 分档使用绝对分钟数而非相对峰值，否则数据较少时大多数格子都会是最亮档。
 * 格子边长同时受可用宽高约束：按宽度排满当前卡片，卡片越宽显示越多周；
 * 宽度放不下十二格时按高度定格子并少显示几周，始终不横向溢出。
 * 整张图只画在一块画布上：按天拆成可组合项时三百多个格子各自的语义节点，
 * 会把统计页的首次组合与语义树刷新各拖到几十毫秒。
 */
@Composable
private fun HeatmapCard(heatmap: List<List<DailyListening>>, modifier: Modifier = Modifier) {
    val totalWeeks = heatmap.size
    val primary = MaterialTheme.colorScheme.primary
    val zeroColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val legendColors = remember(primary, zeroColor) { heatmapLegendColors(primary, zeroColor) }

    SectionCard(
        modifier = modifier,
        title = "收听热力图",
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleStyle = FollowTypeEmphasized.titleSmall,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            val compactWidth = maxWidth < NarrowContentWidth
            val spacing = if (compactWidth) 3.dp else 4.dp
            val legendBlock = 26.dp
            // 预留 2dp 余量，抵消逐格取整的像素误差，避免出现横向滚动或裁切。
            val usableWidth = (maxWidth - 2.dp).coerceAtLeast(1.dp)
            val cellByHeight = ((maxHeight - legendBlock - spacing * 6f) / 7f)
                .coerceIn(10.dp, 30.dp)
            val twelveWeekCell = (usableWidth - spacing * 11f) / 12f
            val cellSize = when {
                twelveWeekCell < 14.dp -> cellByHeight
                cellByHeight > twelveWeekCell * 1.25f -> cellByHeight
                else -> minOf(cellByHeight, twelveWeekCell)
            }
            val fitWeeks = (
                (usableWidth.value + spacing.value) / (cellSize.value + spacing.value) + 0.0001f
                ).toInt().coerceAtLeast(1)
            val shownWeeks = minOf(totalWeeks, fitWeeks).coerceAtLeast(1)
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    HeatmapGrid(
                        weeks = heatmap,
                        shownWeeks = shownWeeks,
                        cellSize = cellSize,
                        spacing = spacing,
                        colors = legendColors,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "少",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        legendColors.forEach { color ->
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
                    if (!compactWidth) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "$shownWeeks 周 · 每格一天",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 热力图本体：把最近 [shownWeeks] 周画在一块画布上，整张图只对外给出一句说明。 */
// 逐格拆成组件会让语义树停在三百多个节点
// agents see: .agents/memories/codes/ui-App.md#统计墙热力图用单块画布
@Composable
private fun HeatmapGrid(
    weeks: List<List<DailyListening>>,
    shownWeeks: Int,
    cellSize: Dp,
    spacing: Dp,
    colors: List<Color>,
) {
    // 没有数据时不占位，避免卡片里留出一块空白
    if (weeks.isEmpty()) return
    val summary = remember(weeks, shownWeeks) {
        val from = (weeks.size - shownWeeks).coerceAtLeast(0)
        val trackedDays = weeks.drop(from).sumOf { week -> week.count { it.listenedMs > 0L } }
        "收听热力图：最近 $shownWeeks 周，其中 $trackedDays 天有收听记录"
    }
    Canvas(
        modifier = Modifier
            .size(
                width = cellSize * shownWeeks + spacing * (shownWeeks - 1),
                height = cellSize * 7 + spacing * 6,
            )
            .semantics { contentDescription = summary },
    ) {
        val cell = cellSize.toPx()
        val gap = spacing.toPx()
        val radius = CornerRadius(minOf(HeatmapCellCorner.toPx(), cell / 2f))
        val from = (weeks.size - shownWeeks).coerceAtLeast(0)
        for (weekIndex in from until weeks.size) {
            val week = weeks[weekIndex]
            val x = (weekIndex - from) * (cell + gap)
            for (day in 0 until 7) {
                val level = heatLevel(week.getOrNull(day)?.listenedMs ?: 0L)
                drawRoundRect(
                    color = colors[level],
                    topLeft = Offset(x, day * (cell + gap)),
                    size = Size(cell, cell),
                    cornerRadius = radius,
                )
            }
        }
    }
}

/** 热力图格子的圆角，与卡片内其他组件的圆角保持一致。 */
private val HeatmapCellCorner = 4.dp

/** 五档色阶：零值为容器色，其余四档与日历热力图的强度映射保持一致。 */
private fun heatmapLegendColors(primary: Color, zeroColor: Color): List<Color> =
    listOf(zeroColor) + (1..4).map { level -> primary.copy(alpha = 0.25f + 0.75f * level / 4f) }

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
