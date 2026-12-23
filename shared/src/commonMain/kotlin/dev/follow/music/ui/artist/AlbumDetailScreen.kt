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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.LocalTrackMatcher
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.formatDate
import dev.follow.music.platform.openBilibiliSearch
import dev.follow.music.ui.components.ClickableArtistNames
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.DetailEmptyCaption
import dev.follow.music.ui.components.DetailFailureRow
import dev.follow.music.ui.components.DetailLoadingRow
import dev.follow.music.ui.components.DetailSectionTitle
import dev.follow.music.ui.components.ExpandableDescription
import dev.follow.music.ui.components.MediaSheetAction
import dev.follow.music.ui.components.RemoteMediaSheet
import dev.follow.music.ui.components.RemoteSongRow
import dev.follow.music.ui.desktop.LocalDesktopLayout
import dev.follow.music.ui.state.AlbumDetailState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.WindowWidthClass
import dev.follow.music.ui.state.openArtist
import dev.follow.music.ui.state.popDetail
import dev.follow.music.ui.state.refreshTopDetail
import dev.follow.music.ui.state.playRemoteSong

/**
 * 专辑详情页：封面、发行信息、简介与曲目列表。
 *
 * 顶栏与限宽规则与艺术家页一致；点击曲目行打开共用操作面板，
 * 面板为每位艺人提供入口，多艺人歌曲可分别进入对应艺术家页。
 */
@Composable
fun AlbumDetailScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val detailState = state.albumDetail
    val album = detailState.detail
    val window = LocalWindowSize.current
    val bottomInset = LocalBottomBarsInset.current.value
    val clipboard = LocalClipboardManager.current
    var selectedSong by remember { mutableStateOf<RemoteSong?>(null) }

    val songs = album?.songs.orEmpty()
    val localMatches = remember(songs, state.library.tracks) {
        val matcher = LocalTrackMatcher(state.library.tracks)
        songs.associateWith { song -> matcher.match(song.title, song.displayArtist) }
    }
    val listState = rememberLazyListState()

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        // 顶栏图标需要跟随主题前景色，未指定时在没有外层 Surface 的情况下会显示为黑色。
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
                        text = album?.name?.ifBlank { detailState.name }
                            ?: detailState.name.ifBlank { "专辑" },
                        style = FollowTypeEmphasized.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    )
                    IconButton(onClick = { state.refreshTopDetail() }, enabled = !detailState.refreshing) {
                        if (detailState.refreshing) {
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
                        ) {
                            if (album != null) {
                                AlbumHeader(
                                    coverUrl = album.coverUrl,
                                    name = album.name,
                                    artists = album.artists,
                                    publishTimeMs = album.publishTimeMs,
                                    company = album.company,
                                    songCount = album.songs.size,
                                    description = album.description,
                                    onSelectArtist = { artist -> state.openArtist(artist.name, artist.id) },
                                )
                            } else {
                                albumStatusRows(detailState, state)
                            }
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(0.62f).fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp + bottomInset),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            albumTracksSection(
                                album = album,
                                detailState = detailState,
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
                        if (album != null) {
                            item(key = "header") {
                                AlbumHeader(
                                    coverUrl = album.coverUrl,
                                    name = album.name,
                                    artists = album.artists,
                                    publishTimeMs = album.publishTimeMs,
                                    company = album.company,
                                    songCount = album.songs.size,
                                    description = album.description,
                                    onSelectArtist = { artist -> state.openArtist(artist.name, artist.id) },
                                )
                            }
                        }
                        albumTracksSection(
                            album = album,
                            detailState = detailState,
                            localMatches = localMatches,
                            state = state,
                            onSelectSong = { selectedSong = it },
                        )
                    }
                }
            }
        }

        selectedSong?.let { song ->
            RemoteMediaSheet(
                title = song.title,
                subtitle = listOf(song.displayArtist, song.albumName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                coverUrl = song.coverUrl ?: album?.coverUrl,
                localMatched = localMatches[song] != null,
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
                extraActions = song.artists.map { artist ->
                    MediaSheetAction(
                        label = if (song.artists.size == 1) "查看艺人" else "查看艺人 · ${artist.name}",
                        icon = Icons.Rounded.Person,
                        onClick = {
                            selectedSong = null
                            state.openArtist(artist.name, artist.id)
                        },
                    )
                },
                onDismiss = { selectedSong = null },
            )
        }
    }
}

/** 专辑头部，包含大封面、名称、可点击的艺人、发行信息与可展开说明。 */
@Composable
private fun AlbumHeader(
    coverUrl: String?,
    name: String,
    artists: List<dev.follow.music.core.ArtistRef>,
    publishTimeMs: Long,
    company: String,
    songCount: Int,
    description: String,
    onSelectArtist: (dev.follow.music.core.ArtistRef) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.size(4.dp))
        CoverArt(
            url = coverUrl,
            modifier = Modifier.size(148.dp),
            cornerRadius = FollowRadius.largeIncreased,
            // 专辑页封面显示为大图，需要请求原图。
            thumbnailSizePx = null,
        )

        Spacer(Modifier.size(14.dp))

        Text(
            text = name,
            style = FollowTypeEmphasized.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (artists.isNotEmpty()) {
            Spacer(Modifier.size(4.dp))
            ClickableArtistNames(
                artists = artists,
                onSelect = onSelectArtist,
                modifier = Modifier.fillMaxWidth(),
                style = FollowTypeEmphasized.bodyMedium,
                horizontalArrangement = Arrangement.Center,
            )
        }

        val meta = buildList {
            if (publishTimeMs > 0L) add(formatDate(publishTimeMs))
            if (songCount > 0) add("$songCount 首")
            if (company.isNotBlank()) add(company)
        }
        if (meta.isNotEmpty()) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = meta.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (description.isNotBlank()) {
            Spacer(Modifier.size(12.dp))
            ExpandableDescription(text = description, collapsedLines = 4)
        }
    }
}


/** 曲目区块：标题、状态行与曲目列表，单栏与桌面分栏共用。 */
private fun LazyListScope.albumTracksSection(
    album: dev.follow.music.core.AlbumDetail?,
    detailState: AlbumDetailState,
    localMatches: Map<RemoteSong, dev.follow.music.core.Track?>,
    state: FollowAppState,
    onSelectSong: (RemoteSong) -> Unit,
) {
    when {
        album != null -> {
            item(key = "tracks-title") {
                DetailSectionTitle(
                    if (album.songs.isNotEmpty()) "曲目 · ${album.songs.size} 首" else "曲目",
                )
            }

            if (album.songs.isEmpty()) {
                item(key = "tracks-empty") { DetailEmptyCaption("暂无曲目") }
            } else {
                itemsIndexed(album.songs, key = { _, song -> song.id }) { index, song ->
                    RemoteSongRow(
                        song = song,
                        localMatched = localMatches[song] != null,
                        leadingNumber = song.trackNumber.takeIf { it > 0 } ?: (index + 1),
                        onClick = { onSelectSong(song) },
                    )
                }
            }
        }

        detailState.loading -> item(key = "loading") {
            DetailLoadingRow("正在拉取专辑详情")
        }

        detailState.failure != null -> item(key = "failure") {
            DetailFailureRow(
                message = detailState.failure,
                title = "专辑详情拉取失败",
                onRetry = { state.refreshTopDetail() },
            )
        }

        else -> item(key = "empty") {
            DetailEmptyCaption(detailState.name.ifBlank { "专辑" })
        }
    }
}

/** 桌面分栏左栏在没有专辑详情时显示加载或失败状态。 */
@Composable
private fun albumStatusRows(
    detailState: AlbumDetailState,
    state: FollowAppState,
) {
    when {
        detailState.loading -> DetailLoadingRow("正在拉取专辑详情")
        detailState.failure != null -> DetailFailureRow(
            message = detailState.failure,
            title = "专辑详情拉取失败",
            onRetry = { state.refreshTopDetail() },
        )
        else -> DetailEmptyCaption(detailState.name.ifBlank { "专辑" })
    }
}
