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

/**
 * 趋势页：只读的地区榜单。
 *
 * 榜单条目没有音频地址，曲库中存在同名曲目时才可直接播放，其余条目会提示需要先导入数据源。
 * 地区规则固定为中国大陆。
 */
@Composable
fun TrendsScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val chart = state.chart
    val topBar = rememberFollowTopBarState()

    // 提前算好每行的本地匹配：曲库归一化只做一次，逐行各自遍历会重复归一化整库。
    val localMatches = remember(chart.entries, state.library.tracks) {
        val matcher = LocalTrackMatcher(state.library.tracks)
        chart.entries.associateWith { entry -> matcher.match(entry) }
    }

    val clipboard = LocalClipboardManager.current
    var selected by remember { mutableStateOf<ChartEntry?>(null) }

    LaunchedEffect(chart.chart) {
        if (chart.entries.isEmpty() && !chart.loading && chart.failure == null) {
            state.loadChart()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "趋势",
            state = topBar,
            actions = {
                TextButton(onClick = { state.loadChart() }, enabled = !chart.loading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("刷新")
                }
                LanLinkTopBarAction(state = state)
            },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBar.nestedScrollConnection)
                .topEdgeFade(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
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
                chart.loading && chart.entries.isEmpty() -> item(key = "loading") {
                    LoadingCard()
                }

                chart.failure != null && chart.entries.isEmpty() -> item(key = "failure") {
                    FailureCard(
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
private fun LoadingCard() {
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "正在拉取榜单",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FailureCard(message: String, onRetry: () -> Unit) {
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
                    text = "榜单拉取失败",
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
