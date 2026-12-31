package dev.follow.music.ui.library

import dev.follow.music.ui.components.SheetColumn


import dev.follow.music.ui.components.FollowSheet


import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.formatDate
import dev.follow.music.core.formatListenDuration
import dev.follow.music.core.playableOnly
import dev.follow.music.core.playlistCoverOf
import dev.follow.music.platform.openBilibiliSearch
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.ExpandSource
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalExpandOrigins
import dev.follow.music.ui.components.MediaActionSheet
import dev.follow.music.ui.components.MediaSheetAction
import dev.follow.music.ui.components.MetricCell
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.desktop.LocalDesktopLayout
import dev.follow.music.ui.link.LanLinkTopBarAction
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.PlaylistDialogState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.state.back
import dev.follow.music.ui.state.closePlaylistExport
import dev.follow.music.ui.state.confirmPlaylistExport
import dev.follow.music.ui.state.deletePlaylist
import dev.follow.music.ui.state.navigateTo
import dev.follow.music.ui.state.openPlaylistEditor
import dev.follow.music.ui.state.openPushPanelForPlaylist
import dev.follow.music.ui.state.pickSharedPlaylist
import dev.follow.music.ui.state.playFromPlaylist
import dev.follow.music.ui.state.playPlaylist
import dev.follow.music.ui.state.playlistById
import dev.follow.music.ui.state.playlists
import dev.follow.music.ui.state.removeTrackFromPlaylist
import dev.follow.music.ui.state.resolvePlaylistMetadata
import dev.follow.music.ui.state.setPlaylistCover
import dev.follow.music.ui.state.startPlaylistRadio
import dev.follow.music.ui.state.togglePlaylistExport
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.WindowWidthClass

/**
 * 歌单页，展示自建歌单列表。
 *
 * 该页是曲库分区中的一页，与曲目页通过顶部分类徽章和左右滑动切换，
 * 因此不自带顶栏；新建与导入导出入口位于曲库页顶栏。
 * 歌单只保存曲目 id，曲目信息与播放进度仍由曲库统一维护。
 * 分享导入的歌单先以 `pendingMetadata` 状态存在，获取元数据后才转为普通歌单。
 */
@Composable
fun PlaylistsPage(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val playlists = state.playlists()
    val tracksById = remember(state.library.tracks) { state.library.tracks.associateBy { it.id } }
    // 预先计算封面与预览文字，避免在每个列表项中重复线性查找曲目。
    val covers = remember(playlists, tracksById) {
        playlists.associate { playlist -> playlist.id to playlistCoverOf(playlist, tracksById) }
    }
    val previews = remember(playlists, tracksById) {
        playlists.associate { playlist ->
            playlist.id to playlist.trackIds.take(3)
                .mapNotNull { id -> tracksById[id]?.title }
                .joinToString(" · ")
        }
    }

    if (playlists.isEmpty()) {
        Column(modifier = modifier.fillMaxSize()) {
            EmptyPlaylists(
                onCreate = { state.openPlaylistEditor() },
                onImport = { state.pickSharedPlaylist() },
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .topEdgeFade(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 16.dp,
            bottom = LocalBottomBarsInset.current.value + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(playlists, key = { it.id }) { playlist ->
            PlaylistRow(
                playlist = playlist,
                coverUrl = covers[playlist.id],
                preview = previews[playlist.id].orEmpty(),
                onClick = { state.navigateTo(Screen.PlaylistDetail(playlist.id)) },
                onPush = { state.openPushPanelForPlaylist(playlist.id) },
                onRename = { state.openPlaylistEditor(playlist) },
                onDelete = { state.deletePlaylist(playlist) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

/** 歌单页顶栏的更多菜单，提供导入与导出分享文件操作。 */
@Composable
fun PlaylistsMoreMenu(
    hasPlaylists: Boolean,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "更多",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("导入歌单") },
                onClick = { menuOpen = false; onImport() },
            )
            DropdownMenuItem(
                text = { Text("导出歌单") },
                enabled = hasPlaylists,
                onClick = { menuOpen = false; onExport() },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistRow(
    playlist: Playlist,
    coverUrl: String?,
    preview: String,
    onClick: () -> Unit,
    onPush: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var actionsOpen by remember { mutableStateOf(false) }

    val count = playlist.trackIds.size
    val createdLabel = if (playlist.createdAtMs > 0L) formatDate(playlist.createdAtMs) else null
    val subtitle = buildString {
        append("$count 首")
        if (playlist.pendingMetadata) append(" · 待获取元数据")
        if (createdLabel != null) append(" · 创建于 $createdLabel")
    }

    // 进入歌单详情时从这一行展开、封面变形到详情页大封面，需要行与封面在根坐标中的位置
    val origins = LocalExpandOrigins.current
    val density = LocalDensity.current
    val rowCornerPx = with(density) { FollowRadius.largeIncreased.toPx() }
    val coverCornerPx = with(density) { FollowRadius.large.toPx() }
    var rowRect by remember { mutableStateOf<Rect?>(null) }
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    fun reportBounds() {
        val row = rowRect ?: return
        origins?.record(
            playlist.id,
            ExpandSource(row, rowCornerPx, coverRect ?: Rect.Zero, coverCornerPx),
        )
    }
    Surface(
        shape = RoundedCornerShape(FollowRadius.largeIncreased),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                rowRect = coordinates.boundsInRoot()
                reportBounds()
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        origins?.request(playlist.id)
                        onClick()
                    },
                    onLongClick = { actionsOpen = true },
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                url = coverUrl,
                modifier = Modifier
                    .size(60.dp)
                    .onGloballyPositioned { coordinates ->
                        coverRect = coordinates.boundsInRoot()
                        reportBounds()
                    },
                cornerRadius = FollowRadius.large,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = FollowTypeEmphasized.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (playlist.pendingMetadata) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (preview.isNotBlank()) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("推送到…") }, onClick = { menuOpen = false; onPush() })
                    DropdownMenuItem(text = { Text("编辑信息") }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("删除歌单") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }

    if (actionsOpen) {
        MediaActionSheet(
            title = playlist.name,
            subtitle = subtitle,
            coverUrl = coverUrl,
            actions = listOf(
                MediaSheetAction(
                    label = "推送到…",
                    icon = Icons.Rounded.Send,
                    onClick = {
                        actionsOpen = false
                        onPush()
                    },
                ),
                MediaSheetAction(
                    label = "编辑信息",
                    icon = Icons.Rounded.Edit,
                    onClick = {
                        actionsOpen = false
                        onRename()
                    },
                ),
                MediaSheetAction(
                    label = "删除歌单",
                    icon = Icons.Rounded.RemoveCircleOutline,
                    destructive = true,
                    onClick = {
                        actionsOpen = false
                        onDelete()
                    },
                ),
            ),
            onDismiss = { actionsOpen = false },
        )
    }
}

@Composable
private fun EmptyPlaylists(
    onCreate: () -> Unit,
    onImport: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.PlaylistPlay,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "还没有歌单",
            style = FollowTypeEmphasized.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "新建一个歌单把曲子收进来，或导入别人分享的歌单文件。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = onCreate) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("新建歌单")
            }
            OutlinedButton(onClick = onImport) {
                Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("导入歌单")
            }
        }
    }
}

/**
 * 导出选择面板，勾选要分享的歌单后合成一份 JSON 文件。
 *
 * 导出文件只包含歌单名、简介及每首歌的标题、作者、专辑；
 * 界面在此说明这一点，避免用户误以为会包含音频或收听统计。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistExportSheet(state: FollowAppState) {
    val dialog = state.playlistExport
    if (!dialog.visible) return

    val playlists = state.playlists()
    val tracksById = remember(state.library.tracks) { state.library.tracks.associateBy { it.id } }
    val window = LocalWindowSize.current

    FollowSheet(onDismiss = { state.closePlaylistExport() }) {
        SheetColumn {
            Text(
                text = "导出歌单",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "只带歌单名、简介与每首歌的标题、作者、专辑，不含播放链接与收听统计。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = window.sheetListMaxHeight),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    val checked = playlist.id in dialog.selectedIds
                    Surface(
                        onClick = { state.togglePlaylistExport(playlist.id) },
                        shape = RoundedCornerShape(FollowRadius.medium),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { state.togglePlaylistExport(playlist.id) },
                            )
                            Spacer(Modifier.width(4.dp))
                            CoverArt(
                                url = playlistCoverOf(playlist, tracksById),
                                modifier = Modifier.size(36.dp),
                                cornerRadius = FollowRadius.small,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${playlist.trackIds.size} 首",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { state.closePlaylistExport() }) { Text("取消") }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = { state.confirmPlaylistExport() },
                    enabled = dialog.selectedIds.isNotEmpty(),
                ) {
                    Text("导出并分享")
                }
            }
        }
    }
}

/**
 * 歌单详情页，顶部为封面与信息区，下方为曲目列表。
 *
 * 封面默认取歌单中第一首带封面的曲目，点击封面可从歌单内曲目的封面中另选一张。
 * 没有音频源的占位曲目（分享导入遗留）只显示标题、作者与专辑，
 * 点击后打开通用操作面板，提示用户自行准备音频；应用内不提供音频来源。
 */
@Composable
fun PlaylistDetailScreen(
    state: FollowAppState,
    playlistId: String,
    modifier: Modifier = Modifier,
    /** 展开动效期间封面由变形层接管，页内的封面先隐藏，避免同一张图出现两份。 */
    hideHeaderCover: Boolean = false,
) {
    val playlist = state.playlistById(playlistId)
    val window = LocalWindowSize.current
    val bottomInset = LocalBottomBarsInset.current.value

    if (playlist == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("歌单不存在", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val tracks = remember(playlist, state.library.tracks) {
        val byId = state.library.tracks.associateBy { it.id }
        playlist.trackIds.mapNotNull { byId[it] }
    }
    val tracksById = remember(state.library.tracks) { state.library.tracks.associateBy { it.id } }
    val coverUrl = remember(playlist, tracksById) { playlistCoverOf(playlist, tracksById) }
    val playableTracks = tracks.playableOnly()
    val pendingCount = tracks.size - playableTracks.size

    val clipboard = LocalClipboardManager.current
    var selectedPlaceholder by remember { mutableStateOf<Track?>(null) }
    var coverPickerOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    // 歌单详情是曲库分区的下级页，不铺不透明底色，让整窗的环境色场透出来
    Column(modifier = modifier.fillMaxSize()) {
        // 顶栏只放返回与更多按钮；返回箭头显式使用主题色，避免显示为默认的纯黑色。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { state.back() }) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("以此开电台") },
                        onClick = { menuOpen = false; state.startPlaylistRadio(playlist.id) },
                    )
                    DropdownMenuItem(
                        text = { Text("推送到…") },
                        onClick = { menuOpen = false; state.openPushPanelForPlaylist(playlist.id) },
                    )
                    DropdownMenuItem(
                        text = { Text("编辑信息") },
                        onClick = { menuOpen = false; state.openPlaylistEditor(playlist) },
                    )
                    DropdownMenuItem(
                        text = { Text("删除歌单") },
                        onClick = { menuOpen = false; state.deletePlaylist(playlist) },
                    )
                }
            }
            // 收起动画期间歌单详情仍绘制，改由当前页面判定是否渲染胶囊
            LanLinkTopBarAction(
                state = state,
                active = state.screen == Screen.PlaylistDetail(playlistId),
            )
        }

        val twoColumn = LocalDesktopLayout.current &&
            window.widthClass == WindowWidthClass.Expanded
        if (twoColumn) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.38f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp + bottomInset),
                ) {
                    PlaylistHeader(
                        playlist = playlist,
                        trackCount = tracks.size,
                        pendingCount = pendingCount,
                        coverUrl = coverUrl,
                        metadataBusy = state.playlistMetadataBusy == playlist.id,
                        metadataEnabled = state.playlistMetadataBusy == null,
                        hasPlayable = playableTracks.isNotEmpty(),
                        hideCover = hideHeaderCover,
                        onPickCover = { coverPickerOpen = true },
                        onResolveMetadata = { state.resolvePlaylistMetadata(playlist.id) },
                        onPlay = { state.playPlaylist(playlist) },
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight()
                        .topEdgeFade(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp + bottomInset),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    playlistTracksSection(
                        playlist = playlist,
                        tracks = tracks,
                        state = state,
                        onOpenPlaceholder = { selectedPlaceholder = it },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .topEdgeFade(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 4.dp,
                    bottom = LocalBottomBarsInset.current.value + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "header") {
                    PlaylistHeader(
                        playlist = playlist,
                        trackCount = tracks.size,
                        pendingCount = pendingCount,
                        coverUrl = coverUrl,
                        metadataBusy = state.playlistMetadataBusy == playlist.id,
                        metadataEnabled = state.playlistMetadataBusy == null,
                        hasPlayable = playableTracks.isNotEmpty(),
                        hideCover = hideHeaderCover,
                        onPickCover = { coverPickerOpen = true },
                        onResolveMetadata = { state.resolvePlaylistMetadata(playlist.id) },
                        onPlay = { state.playPlaylist(playlist) },
                    )
                }
                playlistTracksSection(
                    playlist = playlist,
                    tracks = tracks,
                    state = state,
                    onOpenPlaceholder = { selectedPlaceholder = it },
                )
            }
        }
    }

    if (coverPickerOpen) {
        PlaylistCoverSheet(
            playlist = playlist,
            tracks = tracks,
            onSelect = { cover ->
                state.setPlaylistCover(playlist.id, cover)
                coverPickerOpen = false
            },
            onDismiss = { coverPickerOpen = false },
        )
    }

    selectedPlaceholder?.let { track ->
        val subtitle = listOf(track.displayArtist, track.album)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { "未知作者" }
        val searchKeyword = listOf(track.title, track.displayArtist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val copyText = listOf(track.title, track.displayArtist, track.album)
            .filter { it.isNotBlank() }
            .joinToString(" ")

        MediaActionSheet(
            title = track.title,
            subtitle = subtitle,
            coverUrl = track.coverUrl,
            badge = if (playlist.pendingMetadata) {
                "先点「获取元数据」补全信息，再到哔哩哔哩自行准备音频"
            } else {
                "本机没有音频源，请自行准备后在曲库导入链接"
            },
            actions = listOf(
                MediaSheetAction(
                    label = "在哔哩哔哩上搜索",
                    icon = Icons.Rounded.OpenInNew,
                    onClick = {
                        openBilibiliSearch(searchKeyword)
                        selectedPlaceholder = null
                    },
                ),
                MediaSheetAction(
                    label = "复制歌曲信息",
                    icon = Icons.Rounded.ContentCopy,
                    onClick = {
                        clipboard.setText(AnnotatedString(copyText))
                        state.showNotice("已复制歌曲信息")
                        selectedPlaceholder = null
                    },
                ),
            ),
            onDismiss = { selectedPlaceholder = null },
        )
    }
}

/** 歌单详情头部，展示封面、名称、简介、指标与操作按钮。 */
@Composable
private fun PlaylistHeader(
    playlist: Playlist,
    trackCount: Int,
    pendingCount: Int,
    coverUrl: String?,
    metadataBusy: Boolean,
    metadataEnabled: Boolean,
    hasPlayable: Boolean,
    hideCover: Boolean,
    onPickCover: () -> Unit,
    onResolveMetadata: () -> Unit,
    onPlay: () -> Unit,
) {
    // 上报封面矩形作为条目展开动效的终点
    val origins = LocalExpandOrigins.current
    val coverCornerPx = with(LocalDensity.current) { FollowRadius.extraLarge.toPx() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            onClick = onPickCover,
            shape = RoundedCornerShape(FollowRadius.extraLarge),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.size(168.dp),
        ) {
            Box {
                CoverArt(
                    url = coverUrl,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coordinates ->
                            origins?.recordTarget(
                                playlist.id,
                                ExpandSource(coordinates.boundsInRoot(), coverCornerPx),
                            )
                        }
                        .graphicsLayer { alpha = if (hideCover) 0f else 1f },
                    cornerRadius = FollowRadius.extraLarge,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "更换封面",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(7.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = playlist.name,
            style = FollowTypeEmphasized.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (playlist.description.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = playlist.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        if (playlist.createdAtMs > 0L) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "创建于 ${formatDate(playlist.createdAtMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(14.dp))

        InfoCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                MetricCell(
                    value = "$trackCount 首",
                    label = if (pendingCount > 0) "曲目 · 待补音频源 $pendingCount 首" else "曲目",
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    value = formatListenDuration(playlist.listenedMs),
                    label = "歌单收听时长",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        when {
            playlist.pendingMetadata -> FilledTonalButton(
                onClick = onResolveMetadata,
                enabled = metadataEnabled,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (metadataBusy) "获取中…" else "获取元数据")
            }

            hasPlayable -> FilledTonalButton(onClick = onPlay) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("播放")
            }
        }
    }
}

/** 封面选择面板，从歌单内已有曲目的封面中选择一张，或改回自动选择。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistCoverSheet(
    playlist: Playlist,
    tracks: List<Track>,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = remember(tracks) { tracks.filter { !it.coverUrl.isNullOrBlank() } }
    val autoCover = remember(tracks) { tracks.firstNotNullOfOrNull { it.coverUrl?.takeIf { url -> url.isNotBlank() } } }
    val selectedCover = playlist.coverUrl

    val window = LocalWindowSize.current

    FollowSheet(onDismiss = onDismiss) {
        SheetColumn {
            Text(
                text = "歌单封面",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "不指定时取歌单里第一首带封面的曲目。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = window.sheetListMaxHeight),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "auto") {
                    CoverOptionRow(
                        title = "自动（第一首曲目）",
                        coverUrl = autoCover,
                        selected = selectedCover.isNullOrBlank(),
                        onClick = { onSelect(null) },
                    )
                }
                if (candidates.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = "歌单里还没有带封面的曲目，导入链接补齐后这里会自动取用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    items(candidates, key = { "track-${it.id}" }) { track ->
                        CoverOptionRow(
                            title = track.title,
                            coverUrl = track.coverUrl,
                            selected = selectedCover != null && selectedCover == track.coverUrl,
                            onClick = { track.coverUrl?.let(onSelect) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    }
}

@Composable
private fun CoverOptionRow(
    title: String,
    coverUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(FollowRadius.medium),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                url = coverUrl,
                modifier = Modifier.size(44.dp),
                cornerRadius = FollowRadius.small,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "当前封面",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** 歌单详情中的曲目行，布局与曲库曲目行相同，但不带菜单。 */
@Composable
private fun PlaylistTrackRow(
    track: Track,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onPlay,
        shape = RoundedCornerShape(FollowRadius.largeIncreased),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                url = track.coverUrl,
                modifier = Modifier.size(52.dp),
                cornerRadius = FollowRadius.medium,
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
                Text(
                    text = track.displayArtist.ifBlank { "未知来源" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.RemoveCircleOutline,
                    contentDescription = "移出歌单",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 占位曲目行，只显示标题、作者与专辑，并按歌单状态提示下一步操作。 */
@Composable
private fun PlaceholderTrackRow(
    track: Track,
    pendingMetadata: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(FollowRadius.largeIncreased),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 占位行使用空封面，以与正式曲目行保持相同的左边界。
            CoverArt(
                url = null,
                modifier = Modifier.size(52.dp),
                cornerRadius = FollowRadius.medium,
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
                Text(
                    text = listOf(track.displayArtist, track.album)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                        .ifBlank { "未知作者" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (pendingMetadata) "需要获取元数据" else "需要音频源 · 点按自行准备",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.RemoveCircleOutline,
                    contentDescription = "移出歌单",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 新建或编辑歌单的对话框，编辑既有歌单时可以同时修改简介。 */
@Composable
fun PlaylistNameDialog(
    dialog: PlaylistDialogState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!dialog.visible || dialog.pickerTrackId != null) return

    val editing = dialog.playlistId != null

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing) "编辑歌单" else "新建歌单") },
        text = {
            Column {
                OutlinedTextField(
                    value = dialog.name,
                    onValueChange = onNameChange,
                    singleLine = true,
                    placeholder = { Text("歌单名") },
                )
                if (editing) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = dialog.description,
                        onValueChange = onDescriptionChange,
                        minLines = 2,
                        maxLines = 4,
                        placeholder = { Text("简介（可留空）") },
                    )
                }
                dialog.message?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}


/** 歌单曲目区块：空态与曲目行，单栏与桌面分栏共用。 */
private fun LazyListScope.playlistTracksSection(
    playlist: Playlist,
    tracks: List<Track>,
    state: FollowAppState,
    onOpenPlaceholder: (Track) -> Unit,
) {
    if (tracks.isEmpty()) {
        item(key = "empty") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "歌单里还没有歌",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    } else {
        items(tracks, key = { it.id }) { track ->
            if (track.pendingSource) {
                PlaceholderTrackRow(
                    track = track,
                    pendingMetadata = playlist.pendingMetadata,
                    onOpen = { onOpenPlaceholder(track) },
                    onRemove = { state.removeTrackFromPlaylist(playlist.id, track.id) },
                    modifier = Modifier.animateItem(),
                )
            } else {
                PlaylistTrackRow(
                    track = track,
                    onPlay = { state.playFromPlaylist(playlist, track) },
                    onRemove = { state.removeTrackFromPlaylist(playlist.id, track.id) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}
