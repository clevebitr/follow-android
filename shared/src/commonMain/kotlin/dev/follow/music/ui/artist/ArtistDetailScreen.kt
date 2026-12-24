package dev.follow.music.ui.artist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.follow.music.core.ArtistAlbum
import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.ArtistStat
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.LocalTrackMatcher
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.Track
import dev.follow.music.core.formatDate
import dev.follow.music.core.formatListenDuration
import dev.follow.music.core.formatYear
import dev.follow.music.core.imageUrlFor
import dev.follow.music.core.statFor
import dev.follow.music.core.topListenTrackForArtist
import dev.follow.music.platform.openBilibiliSearch
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.DetailEmptyCaption
import dev.follow.music.ui.components.DetailFailureRow
import dev.follow.music.ui.components.DetailLoadingRow
import dev.follow.music.ui.components.DetailSectionTitle
import dev.follow.music.ui.components.ExpandableDescription
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.MediaSheetAction
import dev.follow.music.ui.components.MetricCell
import dev.follow.music.ui.components.MetricRow
import dev.follow.music.ui.components.RemoteMediaSheet
import dev.follow.music.ui.components.RemoteSongRow
import dev.follow.music.ui.components.roundedHoverClickable
import dev.follow.music.ui.desktop.LocalDesktopLayout
import dev.follow.music.ui.state.ArtistDetailState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.WindowWidthClass
import dev.follow.music.ui.state.openAlbum
import dev.follow.music.ui.state.popDetail
import dev.follow.music.ui.state.refreshTopDetail
import dev.follow.music.ui.state.loadMoreArtistAlbums
import dev.follow.music.ui.state.loadMoreArtistSongs
import dev.follow.music.ui.state.playRemoteSong

// 详情页接近底部时自动加载下一页
// agents see: .agents/memories/codes/ui-ArtistDetail.md#详情层与分页
/**
 * 艺术家详情页：简介、专辑与歌曲。
 *
 * 以全屏模态层显示在当前界面之上，底部分区与播放页状态保持不变；
 * 专辑横排与歌曲列表滚动到接近末尾时自动加载下一页。
 */
@Composable
fun ArtistDetailScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val detail = state.artistDetail
    val window = LocalWindowSize.current
    val bottomInset = LocalBottomBarsInset.current.value
    val clipboard = LocalClipboardManager.current
    var selectedSong by remember { mutableStateOf<RemoteSong?>(null) }

    val localMatches = remember(detail.songs, state.library.tracks) {
        val matcher = LocalTrackMatcher(state.library.tracks)
        detail.songs.associateWith { song -> matcher.match(song.title, song.displayArtist) }
    }
    val artistName = detail.profile?.name?.takeIf { it.isNotBlank() } ?: detail.name
    val artistStat = remember(state.library.artistStats, artistName) {
        state.library.artistStats.statFor(artistName)
    }
    val topTrack = remember(state.library.tracks, artistName) {
        topListenTrackForArtist(state.library.tracks, artistName)
    }

    val listState = rememberLazyListState()
    val albumRowState = rememberLazyListState()

    val nearSongEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearSongEnd, detail.songsHasMore, detail.loadingMoreSongs, detail.songsFailure) {
        if (nearSongEnd && detail.songsHasMore && !detail.loadingMoreSongs && detail.songsFailure == null) {
            state.loadMoreArtistSongs()
        }
    }

    val nearAlbumEnd by remember {
        derivedStateOf {
            val info = albumRowState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 2
        }
    }
    LaunchedEffect(nearAlbumEnd, detail.albumsHasMore, detail.loadingMoreAlbums, detail.albumsFailure) {
        if (nearAlbumEnd && detail.albumsHasMore && !detail.loadingMoreAlbums && detail.albumsFailure == null) {
            state.loadMoreArtistAlbums()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        // 顶栏图标需跟随主题前景色，不指定时在没有外层 Surface 的情况下会显示为黑色。
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = window.contentMaxWidth)
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { state.popDetail() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                    Text(
                        text = detail.name.ifBlank { "艺术家" },
                        style = FollowTypeEmphasized.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    )
                    IconButton(onClick = { state.refreshTopDetail() }, enabled = !detail.refreshing) {
                        if (detail.refreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                        }
                    }
                }

                val twoColumn = LocalDesktopLayout.current &&
                    window.widthClass == WindowWidthClass.Expanded
                if (twoColumn) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.38f)
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 28.dp + bottomInset),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ArtistHeader(detail.profile, detail.name, detail.profileLoading, detail.profileFailure) {
                                state.refreshTopDetail()
                            }
                            ArtistStatsCard(artistStat = artistStat, topTrack = topTrack)
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(0.62f).fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp + bottomInset),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            artistAlbumsSection(detail = detail, albumRowState = albumRowState, state = state)
                            artistSongsSection(
                                detail = detail,
                                localMatches = localMatches,
                                state = state,
                                onSelectSong = { selectedSong = it },
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .widthIn(max = window.contentMaxWidth)
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "header") {
                            ArtistHeader(detail.profile, detail.name, detail.profileLoading, detail.profileFailure) {
                                state.refreshTopDetail()
                            }
                        }
                        item(key = "stats") {
                            ArtistStatsCard(artistStat = artistStat, topTrack = topTrack)
                        }
                        artistAlbumsSection(detail = detail, albumRowState = albumRowState, state = state)
                        artistSongsSection(
                            detail = detail,
                            localMatches = localMatches,
                            state = state,
                            onSelectSong = { selectedSong = it },
                        )
                    }
                }
            }
        }

        selectedSong?.let { song ->
            val matched = localMatches[song]
            RemoteMediaSheet(
                title = song.title,
                subtitle = listOf(song.displayArtist, song.albumName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                coverUrl = song.coverUrl,
                localMatched = matched != null,
                onPlayLocal = {
                    state.playRemoteSong(song)
                    selectedSong = null
                },
                onSearchOnBilibili = {
                    openBilibiliSearch("${song.title} ${song.displayArtist}".trim())
                    selectedSong = null
                },
                onCopyKeyword = {
                    clipboard.setText(AnnotatedString("${song.title} ${song.displayArtist}".trim()))
                    state.showNotice("已复制歌名与艺人")
                    selectedSong = null
                },
                extraActions = listOfNotNull(
                    song.albumName.takeIf { it.isNotBlank() }?.let { albumName ->
                        MediaSheetAction(
                            label = "查看专辑",
                            icon = Icons.Rounded.Album,
                            onClick = {
                                selectedSong = null
                                state.openAlbum(
                                    albumId = song.albumId,
                                    name = albumName,
                                    artist = song.artists.firstOrNull()?.name.orEmpty(),
                                )
                            },
                        )
                    },
                ),
                onDismiss = { selectedSong = null },
            )
        }
    }
}

/** 头部卡片：头像、名字、别名、作品数量与可展开的简介。 */
@Composable
private fun ArtistHeader(
    profile: ArtistProfile?,
    fallbackName: String,
    loading: Boolean,
    failure: String?,
    onRetry: () -> Unit,
) {
    when {
        profile != null -> InfoCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtistAvatar(avatarUrl = profile.avatarUrl, name = profile.name.ifBlank { fallbackName })
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name.ifBlank { fallbackName },
                        style = FollowTypeEmphasized.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.alias.isNotBlank()) {
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = profile.alias,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val counts = buildList {
                        if (profile.albumCount > 0) add("${profile.albumCount} 张专辑")
                        if (profile.musicCount > 0) add("${profile.musicCount} 首单曲")
                    }
                    if (counts.isNotEmpty()) {
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = counts.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (profile.hasBrief) {
                Spacer(Modifier.size(12.dp))
                ExpandableDescription(text = profile.brief, collapsedLines = 6)
            }
        }

        loading -> DetailLoadingRow("正在获取歌手资料")

        failure != null -> DetailFailureRow(
            message = failure,
            title = "歌手资料拉取失败",
            onRetry = onRetry,
        )

        else -> InfoCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = fallbackName,
                style = FollowTypeEmphasized.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
    }
}

/** 收听统计卡片：收听总时长、第一次收听日期与最常听的曲目。 */
@Composable
private fun ArtistStatsCard(artistStat: ArtistStat?, topTrack: Track?) {
    InfoCard(title = "收听统计", modifier = Modifier.fillMaxWidth()) {
        val listenedMs = artistStat?.listenedMs ?: 0L
        val firstAt = artistStat?.firstListenedAtMs ?: 0L
        MetricRow {
            MetricCell(
                value = formatListenDuration(listenedMs),
                label = "收听总时长",
                modifier = Modifier.weight(1f),
            )
            MetricCell(
                value = "${artistStat?.playCount ?: 0} 次",
                label = "播放次数",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.size(14.dp))
        // 日期占满一行，避免在两个窄格中被截断年份或月份。
        MetricCell(
            value = if (firstAt > 0L) formatDate(firstAt) else "—",
            label = if (firstAt > 0L) "第一次收听" else "还没有收听记录",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(10.dp))
        MetricCell(
            value = topTrack?.title ?: "—",
            label = if (topTrack != null) "最常听的曲目 · 播放 ${topTrack.playCount} 次" else "最常听的曲目",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ArtistAvatar(avatarUrl: String?, name: String) {
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarUrl != null) {
            AsyncImage(
                model = imageUrlFor(avatarUrl, ImageThumbMedium),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = name.take(1).ifBlank { "—" },
                style = FollowTypeEmphasized.headlineMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 横向专辑卡片：方形封面与名称、年份、曲目数。 */
@Composable
private fun AlbumCard(album: ArtistAlbum, onClick: () -> Unit) {
    // 整列加圆角会切掉底部文字的左下角
    // agents see: .agents/memories/codes/ui-ArtistDetail.md#组件排版与细节
    Column(
        modifier = Modifier
            .width(132.dp)
            .roundedHoverClickable(
                shape = RoundedCornerShape(FollowRadius.large),
                overlay = true,
                onClick = onClick,
            ),
    ) {
        CoverArt(
            url = album.coverUrl,
            modifier = Modifier.size(132.dp),
            cornerRadius = FollowRadius.large,
            thumbnailSizePx = ImageThumbMedium,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = album.name,
            style = FollowTypeEmphasized.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = buildList {
            formatYear(album.publishTimeMs).takeIf { it.isNotBlank() }?.let(::add)
            if (album.songCount > 0) add("${album.songCount} 首")
        }
        if (meta.isNotEmpty()) {
            Spacer(Modifier.size(2.dp))
            Text(
                text = meta.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 专辑横排末尾的加载提示与手动加载或重试入口。 */
@Composable
private fun AlbumLoadMore(loading: Boolean, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(width = 96.dp, height = 132.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            TextButton(onClick = onClick) { Text(label) }
        }
    }
}


/** 专辑区块：横排专辑卡片与加载更多入口，单栏与桌面分栏共用。 */
private fun LazyListScope.artistAlbumsSection(
    detail: ArtistDetailState,
    albumRowState: LazyListState,
    state: FollowAppState,
) {
    item(key = "albums") {
        Column(modifier = Modifier.fillMaxWidth()) {
            DetailSectionTitle("专辑")
            when {
                detail.albums.isNotEmpty() -> {
                    LazyRow(
                        state = albumRowState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(detail.albums, key = { it.id }) { album ->
                            AlbumCard(
                                album = album,
                                onClick = {
                                    state.openAlbum(
                                        albumId = album.id,
                                        name = album.name,
                                        artist = album.artists.firstOrNull()?.name.orEmpty(),
                                    )
                                },
                            )
                        }
                        if (detail.albumsHasMore || detail.albumsFailure != null) {
                            item(key = "albums-more") {
                                AlbumLoadMore(
                                    loading = detail.loadingMoreAlbums,
                                    label = if (detail.albumsFailure != null) "重试" else "加载更多",
                                    onClick = { state.loadMoreArtistAlbums() },
                                )
                            }
                        }
                    }
                }

                detail.albumsLoading -> DetailLoadingRow("正在拉取专辑")
                detail.albumsFailure != null -> DetailFailureRow(
                    message = detail.albumsFailure,
                    title = "专辑列表拉取失败",
                    onRetry = { state.refreshTopDetail() },
                )

                else -> DetailEmptyCaption("暂无专辑")
            }
        }
    }
}

/** 歌曲区块：标题、加载状态与歌曲列表，单栏与桌面分栏共用。 */
private fun LazyListScope.artistSongsSection(
    detail: ArtistDetailState,
    localMatches: Map<RemoteSong, Track?>,
    state: FollowAppState,
    onSelectSong: (RemoteSong) -> Unit,
) {
    item(key = "songs-title") {
        DetailSectionTitle(
            if (detail.songsTotal > 0) "歌曲 · ${detail.songsTotal} 首" else "歌曲",
        )
    }

    when {
        detail.songsLoading && detail.songs.isEmpty() -> item(key = "songs-loading") {
            DetailLoadingRow("正在拉取歌曲")
        }

        detail.songsFailure != null && detail.songs.isEmpty() -> item(key = "songs-failure") {
            DetailFailureRow(
                message = detail.songsFailure,
                title = "歌曲列表拉取失败",
                onRetry = { state.refreshTopDetail() },
            )
        }

        detail.songs.isEmpty() -> item(key = "songs-empty") {
            DetailEmptyCaption("暂无歌曲")
        }

        else -> {
            items(detail.songs, key = { it.id }) { song ->
                RemoteSongRow(
                    song = song,
                    localMatched = localMatches[song] != null,
                    onClick = { onSelectSong(song) },
                )
            }
            if (detail.loadingMoreSongs) {
                item(key = "songs-more") { DetailLoadingRow("正在加载更多歌曲") }
            } else if (detail.songsFailure != null) {
                item(key = "songs-more-failure") {
                    DetailFailureRow(
                        message = detail.songsFailure,
                        title = "加载更多失败",
                        onRetry = { state.loadMoreArtistSongs() },
                    )
                }
            }
        }
    }
}
