package dev.follow.music.ui.trends

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.ChartEntry
import dev.follow.music.core.DiscoveryEntry
import dev.follow.music.core.LocalTrackMatcher
import dev.follow.music.core.MusicChart
import dev.follow.music.core.Track
import dev.follow.music.platform.openBilibiliSearch
import dev.follow.music.ui.components.ClickableArtistNames
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.MediaSheetAction
import dev.follow.music.ui.components.RemoteMediaSheet
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.link.LanLinkTopBarAction
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.state.selectChart
import dev.follow.music.ui.state.loadChart
import dev.follow.music.ui.state.playChartEntry
import dev.follow.music.ui.state.openArtist
import dev.follow.music.ui.state.openAlbum
import dev.follow.music.ui.state.openArtistPicker
import dev.follow.music.ui.state.loadDiscovery

/** 发现页的两个标签页。 */
private enum class DiscoverTab(val label: String) {
    New("发现新歌"),
    Charts("热门榜单"),
}

/**
 * 发现页：同风格新歌推荐与只读的地区榜单。
 *
 * 新歌候选来自常听艺人与曲风标签，只展示元数据；榜单条目同样没有音频地址，
 * 曲库中存在同名曲目时才可直接播放，其余条目引导到哔哩哔哩查找音源。
 * 榜单地区规则固定为中国大陆。
 */
@Composable
fun TrendsScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val chart = state.chart
    val discovery = state.discovery
    val topBar = rememberFollowTopBarState()

    // 提前算好每行的本地匹配：曲库归一化只做一次，逐行各自遍历会重复归一化整库。
    val localMatches = remember(chart.entries, state.library.tracks) {
        val matcher = LocalTrackMatcher(state.library.tracks)
        chart.entries.associateWith { entry -> matcher.match(entry) }
    }

    val clipboard = LocalClipboardManager.current
    var selected by remember { mutableStateOf<ChartEntry?>(null) }
    var selectedDiscovery by remember { mutableStateOf<DiscoveryEntry?>(null) }
    var selectedTab by remember { mutableStateOf(DiscoverTab.New) }
    val discoveryListState = rememberLazyListState()
    val chartListState = rememberLazyListState()

    LaunchedEffect(selectedTab, chart.chart) {
        if (
            selectedTab == DiscoverTab.Charts &&
            chart.entries.isEmpty() && !chart.loading && chart.failure == null
        ) {
            state.loadChart()
        }
    }
    LaunchedEffect(selectedTab) {
        if (
            selectedTab == DiscoverTab.New &&
            discovery.entries.isEmpty() && !discovery.loading && discovery.failure == null
        ) {
            state.loadDiscovery()
        }
    }

    val refreshing = if (selectedTab == DiscoverTab.New) discovery.loading else chart.loading
    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "发现",
            state = topBar,
            actions = {
                TextButton(
                    onClick = {
                        if (selectedTab == DiscoverTab.New) {
                            state.loadDiscovery()
                        } else {
                            state.loadChart()
                        }
                    },
                    enabled = !refreshing,
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(if (refreshing) "刷新中" else "刷新")
                }
                LanLinkTopBarAction(state = state)
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DiscoverTab.entries.forEach { option ->
                FilterChip(
                    selected = option == selectedTab,
                    onClick = { selectedTab = option },
                    label = { Text(option.label) },
                )
            }
        }

        when (selectedTab) {
            DiscoverTab.New -> LazyColumn(
                state = discoveryListState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(topBar.nestedScrollConnection)
                    .topEdgeFade(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = LocalBottomBarsInset.current.value + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "discovery-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "根据常听艺人与口味生成，点按条目查找音源",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { state.loadDiscovery() },
                            enabled = !discovery.loading,
                        ) { Text(if (discovery.loading) "换一批中…" else "换一批") }
                    }
                }

                val waiting = discovery.loading ||
                    (discovery.entries.isEmpty() && discovery.failure == null)
                if (waiting) {
                    item(key = "discovery-loading") {
                        LoadingCard(
                            text = if (discovery.entries.isEmpty()) "正在发现新歌" else "正在刷新推荐",
                        )
                    }
                }
                if (discovery.failure != null) {
                    item(key = "discovery-failure") {
                        FailureCard(
                            title = if (discovery.entries.isEmpty()) {
                                "发现新歌加载失败"
                            } else {
                                "刷新失败，显示上次结果"
                            },
                            message = discovery.failure.orEmpty(),
                            onRetry = { state.loadDiscovery() },
                        )
                    }
                }
                if (discovery.entries.isNotEmpty()) {
                    itemsIndexed(
                        items = discovery.entries,
                        key = { index, entry -> "discover-$index-${entry.title}-${entry.artist}" },
                    ) { _, entry ->
                        DiscoveryRow(
                            entry = entry,
                            onClick = { selectedDiscovery = entry },
                        )
                    }
                }
            }

            DiscoverTab.Charts -> LazyColumn(
                state = chartListState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(topBar.nestedScrollConnection)
                    .topEdgeFade(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = LocalBottomBarsInset.current.value + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "caption") {
                    FollowSectionCaption(
                        text = "${chart.region} · 网易云音乐",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                item(key = "chips") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (option in MusicChart.entries) {
                            FilterChip(
                                selected = option == chart.chart,
                                onClick = { state.selectChart(option) },
                                label = { Text(option.title) },
                            )
                        }
                    }
                }

                when {
                    (chart.loading && chart.entries.isEmpty()) ||
                        (chart.entries.isEmpty() && chart.failure == null) -> item(key = "loading") {
                        LoadingCard()
                    }

                    chart.failure != null && chart.entries.isEmpty() -> item(key = "failure") {
                        FailureCard(
                            title = "榜单拉取失败",
                            message = chart.failure.orEmpty(),
                            onRetry = { state.loadChart() },
                        )
                    }

                    else -> itemsIndexed(
                        items = chart.entries,
                        key = { index, entry -> "${index}-${entry.title}-${entry.artist}" },
                    ) { _, entry ->
                        ChartRow(
                            entry = entry,
                            localMatch = localMatches[entry],
                            onClick = { selected = entry },
                            onArtistClick = { artist -> state.openArtist(artist.name, artist.id) },
                        )
                    }
                }
            }
        }
    }

    selectedDiscovery?.let { entry ->
        RemoteMediaSheet(
            title = entry.title,
            subtitle = listOf(entry.artist, entry.album).filter { it.isNotBlank() }.joinToString(" · "),
            coverUrl = entry.coverUrl,
            badge = entry.reason.ifBlank { null },
            localMatched = false,
            onPlayLocal = {},
            onSearchOnBilibili = {
                openBilibiliSearch("${entry.title} ${entry.artist}".trim())
                selectedDiscovery = null
            },
            onCopyKeyword = {
                clipboard.setText(AnnotatedString("${entry.title} ${entry.artist}".trim()))
                state.showNotice("已复制歌名与艺人")
                selectedDiscovery = null
            },
            extraActions = buildList {
                if (entry.artistRefs.isNotEmpty()) {
                    add(
                        MediaSheetAction(
                            label = "查看艺术家",
                            icon = Icons.Rounded.Person,
                            onClick = {
                                selectedDiscovery = null
                                state.openArtistPicker(entry.artistRefs)
                            },
                        ),
                    )
                }
                if (entry.album.isNotBlank()) {
                    add(
                        MediaSheetAction(
                            label = "查看专辑",
                            icon = Icons.Rounded.Album,
                            onClick = {
                                selectedDiscovery = null
                                state.openAlbum(
                                    albumId = entry.albumId,
                                    name = entry.album,
                                    artist = entry.artists.firstOrNull()?.name.orEmpty(),
                                )
                            },
                        ),
                    )
                }
            },
            onDismiss = { selectedDiscovery = null },
        )
    }

    selected?.let { entry ->
        RemoteMediaSheet(
            title = entry.title,
            subtitle = listOf(entry.artist, entry.album).filter { it.isNotBlank() }.joinToString(" · "),
            coverUrl = entry.coverUrl,
            badge = "第 ${entry.rank} 位",
            localMatched = localMatches[entry] != null,
            onPlayLocal = {
                state.playChartEntry(entry)
                selected = null
            },
            onSearchOnBilibili = {
                openBilibiliSearch("${entry.title} ${entry.artist}".trim())
                selected = null
            },
            onCopyKeyword = {
                clipboard.setText(AnnotatedString("${entry.title} ${entry.artist}".trim()))
                state.showNotice("已复制歌名与艺人")
                selected = null
            },
            extraActions = buildList {
                if (entry.artistRefs.isNotEmpty()) {
                    add(
                        MediaSheetAction(
                            label = "查看艺术家",
                            icon = Icons.Rounded.Person,
                            onClick = {
                                selected = null
                                state.openArtistPicker(entry.artistRefs)
                            },
                        ),
                    )
                }
                if (entry.album.isNotBlank()) {
                    add(
                        MediaSheetAction(
                            label = "查看专辑",
                            icon = Icons.Rounded.Album,
                            onClick = {
                                selected = null
                                state.openAlbum(
                                    albumId = entry.albumId,
                                    name = entry.album,
                                    artist = entry.artists.firstOrNull()?.name.orEmpty(),
                                )
                            },
                        ),
                    )
                }
            },
            onDismiss = { selected = null },
        )
    }
}

/** 发现新歌条目行：展示封面、曲目信息与推荐原因。 */
@Composable
private fun DiscoveryRow(
    entry: DiscoveryEntry,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(FollowRadius.large),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                url = entry.coverUrl,
                modifier = Modifier.size(44.dp),
                cornerRadius = FollowRadius.small,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(entry.artist, entry.album)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.reason.isNotBlank()) {
                    Text(
                        text = entry.reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 榜单条目行，包含名次、封面、曲名与艺人，末尾标出本机曲库是否已有该曲目。 */
@Composable
private fun ChartRow(
    entry: ChartEntry,
    localMatch: Track?,
    onClick: () -> Unit,
    onArtistClick: (ArtistRef) -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(FollowRadius.large),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.rank.toString(),
                style = FollowTypeEmphasized.titleSmall,
                color = if (entry.rank <= 3) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.width(24.dp),
            )

            CoverArt(
                url = entry.coverUrl,
                modifier = Modifier.size(44.dp),
                cornerRadius = FollowRadius.small,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ClickableArtistNames(
                    artists = entry.artistRefs,
                    onSelect = onArtistClick,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    separatorColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    suffix = entry.album.takeIf { it.isNotBlank() },
                )
            }

            Spacer(Modifier.width(10.dp))

            if (localMatch != null) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "在曲库中播放",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = "需数据源",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = 44.dp),
                )
            }
        }
    }
}

@Composable
private fun LoadingCard(text: String = "正在拉取榜单") {
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FailureCard(
    message: String,
    onRetry: () -> Unit,
    title: String = "榜单拉取失败",
) {
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        TextButton(onClick = onRetry) { Text("重试") }
    }
}

/** 榜单条目的操作面板：本机有匹配曲目时可播放，否则可复制关键词到哔哩哔哩搜索。 */
