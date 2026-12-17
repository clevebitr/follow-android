package dev.follow.music.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.Track
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.FollowTopBarState
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.SelectionAction
import dev.follow.music.ui.components.SelectionActionBar
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.components.TagBadge
import dev.follow.music.ui.state.BatchState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.PlayingUi
import dev.follow.music.ui.state.ImportState
import dev.follow.music.ui.state.LibraryPage
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize

/**
 * 曲库分区：曲目与歌单两页。
 *
 * 顶部分类徽章与左右滑动都能换页，页内各自滚动；多选与批量任务的横条固定在曲目页顶部。
 * 歌单不再是独立分区，也不再有自己的顶栏，避免出现「分区里套分区」的导航层级。
 *
 * 行组件只接收曲目与一组稳定的回调，任意一首曲目变化时其余行都能跳过重组。
 */
@Composable
fun LibraryScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val page = state.libraryPage
    val pagerState = rememberPagerState(initialPage = page.ordinal, pageCount = { LibraryPage.entries.size })
    val topBar = rememberFollowTopBarState()

    // 外部状态（返回自歌单详情、点徽章）与滑动互相同步，避免两边各记一份页码。
    LaunchedEffect(page) {
        if (pagerState.currentPage != page.ordinal) pagerState.animateScrollToPage(page.ordinal)
    }
    LaunchedEffect(pagerState.currentPage) {
        val target = LibraryPage.entries[pagerState.currentPage]
        if (state.libraryPage != target) state.selectLibraryPage(target)
    }

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "Follow",
            state = topBar,
            actions = {
                when (page) {
                    LibraryPage.Tracks -> LibraryViewToggle(
                        grid = state.libraryGrid,
                        onToggle = { state.toggleLibraryGrid() },
                    )

                    LibraryPage.Playlists -> Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { state.openPlaylistEditor() }) {
                            Icon(Icons.Rounded.Add, contentDescription = "新建歌单")
                        }
                        PlaylistsMoreMenu(
                            hasPlaylists = state.playlists().isNotEmpty(),
                            onImport = { state.pickSharedPlaylist() },
                            onExport = { state.openPlaylistExport() },
                        )
                    }
                }
            },
        )

        LibraryPageChips(
            current = page,
            onSelect = { target -> state.selectLibraryPage(target) },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { index ->
            when (LibraryPage.entries[index]) {
                LibraryPage.Tracks -> TracksPage(
                    state = state,
                    playing = state.playingUi,
                    topBar = topBar,
                    gridMode = state.libraryGrid,
                )

                LibraryPage.Playlists -> PlaylistsPage(state = state)
            }
        }
    }
}

/** 曲库分区的分类徽章：曲名与歌单两枚，带条目数量。 */
@Composable
private fun LibraryPageChips(
    current: LibraryPage,
    onSelect: (LibraryPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LibraryPage.entries.forEach { entry ->
            FilterChip(
                selected = entry == current,
                onClick = { onSelect(entry) },
                label = { Text(entry.label) },
            )
        }
    }
}

/** 曲目页：导入面板、曲目列表或网格，以及多选批量横条。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TracksPage(
    state: FollowAppState,
    playing: State<PlayingUi>,
    topBar: FollowTopBarState,
    gridMode: Boolean,
) {
    val clipboard = LocalClipboardManager.current
    val importState = state.importState
    // 分享导入的占位曲目只在所属歌单里出现，曲目页不拿它充数。
    val tracks = remember(state.library.tracks) {
        state.library.tracks.filterNot { it.pendingSource }
    }
    val batch = state.batch
    val window = LocalWindowSize.current

    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedIds.isNotEmpty()

    val actions = remember(state) {
        LibraryActions(
            play = { track -> state.play(track) },
            resume = { track -> state.resumeFrom(track) },
            resumePoint = { track -> state.resumePointOf(track) },
            edit = { track -> state.openEditTrack(track) },
            match = { track -> state.openMatch(track) },
            addToPlaylist = { track -> state.openPlaylistPicker(track) },
            move = { track, delta -> state.moveTrack(track, delta) },
            remove = { track -> state.removeTrack(track) },
        )
    }

    fun toggleSelection(track: Track) {
        selectedIds = if (track.id in selectedIds) selectedIds - track.id else selectedIds + track.id
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (selectionMode || batch.running || batch.message != null) {
            BatchBar(
                state = state,
                batch = batch,
                selectedIds = selectedIds,
                totalCount = tracks.size,
                onSelectAll = { selectedIds = tracks.map { it.id }.toSet() },
                onClearSelection = { selectedIds = emptySet() },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        if (gridMode) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = window.libraryTileMinSize),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(topBar.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 4.dp,
                    bottom = LocalBottomBarsInset.current + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                    LibraryHeaderBlock(
                        state = state,
                        importState = importState,
                        clipboard = clipboard,
                        tracks = tracks,
                    )
                }

                if (tracks.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { EmptyLibraryHint() }
                } else {
                    items(tracks, key = { it.id }) { track ->
                        LibraryGridCell(
                            track = track,
                            playing = playing,
                            selectionMode = selectionMode,
                            selected = track.id in selectedIds,
                            actions = actions,
                            onToggleSelect = { toggleSelection(track) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(topBar.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 4.dp,
                    bottom = LocalBottomBarsInset.current + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "header") {
                    LibraryHeaderBlock(
                        state = state,
                        importState = importState,
                        clipboard = clipboard,
                        tracks = tracks,
                    )
                }

                if (tracks.isEmpty()) {
                    item(key = "empty") { EmptyLibraryHint() }
                } else {
                    items(tracks, key = { it.id }) { track ->
                        TrackRow(
                            track = track,
                            playing = playing,
                            selectionMode = selectionMode,
                            selected = track.id in selectedIds,
                            actions = actions,
                            onToggleSelect = { toggleSelection(track) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

/** 顶栏里的列表 / 网格切换按钮。 */
@Composable
private fun LibraryViewToggle(grid: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (grid) Icons.Rounded.ViewList else Icons.Rounded.GridView,
            contentDescription = if (grid) "切换为列表视图" else "切换为网格视图",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 列表与网格共用的头部：说明、导入面板、导入结果与曲库标题。
 *
 * 两种视图都把它当作一个整体项插入，避免同一块内容写两遍。
 */
@Composable
private fun LibraryHeaderBlock(
    state: FollowAppState,
    importState: ImportState,
    clipboard: ClipboardManager,
    tracks: List<Track>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ImportPanel(
            value = state.input,
            onValueChange = { state.input = it },
            loading = importState is ImportState.Loading,
            localImporting = state.localImportBusy,
            hasTracks = tracks.isNotEmpty(),
            onSubmit = { state.submitInput(state.input) },
            onPaste = { state.importFromClipboard(clipboard.getText()?.text) },
            onImportLocal = { state.chooseLocalAudioFiles() },
        )

        ImportStatusLine(importState = importState)

        LibraryHeader(
            count = tracks.size,
            onPlayAll = { state.playAll() },
        )
    }
}

/**
 * 多选与批量操作的横条。
 *
 * 选中态下给全选与两个批量动作；任务执行期间只留取消，进度条走真实完成比例。
 */
@Composable
private fun BatchBar(
    state: FollowAppState,
    batch: BatchState,
    selectedIds: Set<String>,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedCount = selectedIds.size
    val title = when {
        batch.running -> "${batch.kind?.label.orEmpty()} ${batch.done}/${batch.total}"
        selectedCount > 0 -> "已选 $selectedCount 首"
        else -> "上次批量任务"
    }
    val detail = when {
        batch.running -> batch.currentTitle
        selectedCount > 0 -> "长按其他曲目可继续多选"
        else -> batch.message.orEmpty()
    }

    SelectionActionBar(
        title = title,
        detail = detail,
        progress = if (batch.running) batch.progress else null,
        onClose = {
            onClearSelection()
            if (!batch.running) state.dismissBatch() else state.cancelBatch()
        },
        modifier = modifier,
    ) {
        if (batch.running) {
            SelectionAction(text = "取消任务", onClick = { state.cancelBatch() })
            return@SelectionActionBar
        }

        if (selectedCount > 0) {
            SelectionAction(
                text = "全选",
                onClick = onSelectAll,
                enabled = selectedCount < totalCount,
            )
            SelectionAction(
                text = "解析音轨",
                onClick = {
                    state.startBatchResolve(selectedIds.toList())
                    onClearSelection()
                },
            )
            SelectionAction(
                text = "匹配元数据",
                onClick = {
                    state.startBatchMetadata(selectedIds.toList())
                    onClearSelection()
                },
            )
        }
    }
}

/**
 * 网格里的一个曲目格：封面在上、标题在下，右上角叠选中标记。
 *
 * 与列表行共用同一组回调，点击行为随多选状态切换。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGridCell(
    track: Track,
    playing: State<PlayingUi>,
    selectionMode: Boolean,
    selected: Boolean,
    actions: LibraryActions,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot = playing.value
    val active = track.id == snapshot.trackId
    val isPlaying = snapshot.isPlaying
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FollowRadius.largeIncreased))
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else actions.play(track) },
                onLongClick = onToggleSelect,
            )
            .padding(4.dp),
    ) {
        Box {
            CoverArt(
                url = track.coverUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                cornerRadius = FollowRadius.large,
                // 网格格子在宽屏上会放大，用中等边长而不是列表小缩略图。
                thumbnailSizePx = ImageThumbMedium,
            )

            if (active) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                ) {
                    if (isPlaying) {
                        PlayingBars(color = Color.White)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            ) {
                SelectionMark(selected = selected, visible = selectionMode)
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (track.isLocal) {
                Spacer(Modifier.width(6.dp))
                TagBadge(text = "本地")
            }
        }
        Text(
            text = track.displayArtist.ifBlank { "未知来源" },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 多选标记：未选中时是空心圆，选中后填强调色并显示勾。 */
@Composable
private fun SelectionMark(selected: Boolean, visible: Boolean) {
    if (!visible) return

    Surface(
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.size(20.dp),
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** 曲库行的回调集合。用 @Stable 包住，行组件才能稳定跳过重组。 */
@Stable
private class LibraryActions(
    val play: (Track) -> Unit,
    val resume: (Track) -> Unit,
    val resumePoint: (Track) -> Long,
    val edit: (Track) -> Unit,
    val match: (Track) -> Unit,
    val addToPlaylist: (Track) -> Unit,
    val move: (Track, Int) -> Unit,
    val remove: (Track) -> Unit,
)

/**
 * 解析面板。
 *
 * 曲库为空时保持展开；已有曲目时收成一行，点开才出现输入框。
 * 收起状态用 rememberSaveable 记住，滚动或切分区回来不会莫名展开。
 */
@Composable
private fun ImportPanel(
    value: String,
    onValueChange: (String) -> Unit,
    loading: Boolean,
    localImporting: Boolean,
    hasTracks: Boolean,
    onSubmit: () -> Unit,
    onPaste: () -> Unit,
    onImportLocal: () -> Unit,
) {
    var userExpanded by rememberSaveable(hasTracks) { mutableStateOf(false) }
    val expanded = !hasTracks || userExpanded

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.animateContentSize()) {
            if (expanded) {
                Column(modifier = Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("粘贴哔哩哔哩分享链接或 BV 号") },
                        trailingIcon = {
                            if (value.isNotEmpty()) {
                                IconButton(onClick = { onValueChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                        shape = RoundedCornerShape(FollowRadius.large),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge,
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(onClick = onPaste) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("粘贴")
                        }

                        Spacer(Modifier.weight(1f))

                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "解析中",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            FilledIconButton(
                                onClick = onSubmit,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = "解析")
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onImportLocal,
                            enabled = !localImporting,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (localImporting) "正在导入本地歌曲" else "导入本地歌曲")
                        }
                        if (hasTracks) {
                            TextButton(onClick = { userExpanded = false }) {
                                Icon(
                                    imageVector = Icons.Rounded.ExpandLess,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("收起")
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { userExpanded = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddLink,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "导入新歌",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "支持分享链接、BV 号与本地音频文件",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 导入失败的就地提示。
 *
 * 解析进度与成功结果都在底部导入面板里呈现；失败除了面板提示，也在输入区下方留在原地，
 * 用户往往要对照输入框重试。
 */
@Composable
private fun ImportStatusLine(importState: ImportState) {
    val failure = importState as? ImportState.Failure

    AnimatedVisibility(
        visible = failure != null,
        enter = fadeIn() + scaleIn(initialScale = 0.96f),
        exit = fadeOut() + scaleOut(targetScale = 0.96f),
    ) {
        Text(
            text = failure?.message.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

@Composable
private fun LibraryHeader(
    count: Int,
    onPlayAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 2.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "曲库",
            style = FollowTypeEmphasized.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$count 首",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        if (count > 0) {
            TextButton(onClick = onPlayAll) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("全部播放")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    track: Track,
    playing: State<PlayingUi>,
    selectionMode: Boolean,
    selected: Boolean,
    actions: LibraryActions,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot = playing.value
    val active = track.id == snapshot.trackId
    val isPlaying = snapshot.isPlaying
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(FollowRadius.largeIncreased),
        color = when {
            selected || active -> MaterialTheme.colorScheme.secondaryContainer
            else -> Color.Transparent
        },
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else actions.play(track) },
                onLongClick = onToggleSelect,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionMark(selected = selected, visible = selectionMode)

            if (selectionMode) {
                Spacer(Modifier.width(10.dp))
            }

            CoverArt(
                url = track.coverUrl,
                modifier = Modifier.size(52.dp),
                cornerRadius = FollowRadius.medium,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (active) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // 不填满剩余宽度：徽标紧跟标题，不漂到行尾；标题过长时先截断标题。
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (track.isLocal) {
                        Spacer(Modifier.width(8.dp))
                        // 行被选中或正在播放时底色也是 secondaryContainer，徽章需要换色才看得出来。
                        val highlighted = active || selected
                        TagBadge(
                            text = "本地",
                            containerColor = if (highlighted) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = if (highlighted) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        track.displayArtist.ifBlank { "未知来源" },
                        track.album.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(8.dp))

            if (active && isPlaying) {
                PlayingBars(color = MaterialTheme.colorScheme.primary)
            } else {
                Text(
                    text = formatDuration(track.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    // 续播不再自动发生，暂停过的曲目在这里给一个明确入口。
                    val resumePoint = actions.resumePoint(track)
                    if (resumePoint > 0L) {
                        DropdownMenuItem(
                            text = { Text("继续上次 · ${formatDuration(resumePoint)}") },
                            onClick = { menuOpen = false; actions.resume(track) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("编辑歌曲信息") },
                        onClick = { menuOpen = false; actions.edit(track) },
                    )
                    DropdownMenuItem(
                        text = { Text("匹配元数据") },
                        onClick = { menuOpen = false; actions.match(track) },
                    )
                    DropdownMenuItem(
                        text = { Text("加入歌单") },
                        onClick = { menuOpen = false; actions.addToPlaylist(track) },
                    )
                    DropdownMenuItem(
                        text = { Text("上移一位") },
                        onClick = { menuOpen = false; actions.move(track, -1) },
                    )
                    DropdownMenuItem(
                        text = { Text("下移一位") },
                        onClick = { menuOpen = false; actions.move(track, 1) },
                    )
                    DropdownMenuItem(
                        text = { Text("移出曲库") },
                        onClick = { menuOpen = false; actions.remove(track) },
                    )
                }
            }
        }
    }
}

/**
 * 正在播放的律动条。
 *
 * 只在绘制阶段推进相位，不逐帧触发布局；分区不可见时停掉帧循环，
 * 否则它会在被播放页盖住时仍以屏幕帧率重绘。
 */
@Composable
private fun PlayingBars(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val visible = LocalTabContentVisible.current
    val timeMs = remember { mutableLongStateOf(0L) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        val base = timeMs.longValue
        var startNanos = 0L
        var lastTickNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (startNanos == 0L) {
                    startNanos = nanos
                    lastTickNanos = nanos
                }
                if (nanos - lastTickNanos >= BarsFrameIntervalNanos) {
                    timeMs.longValue = base + (nanos - startNanos) / 1_000_000L
                    lastTickNanos = nanos
                }
            }
        }
    }

    Canvas(
        modifier = modifier
            .width(PlayingBarsWidth)
            .height(PlayingBarsHeight),
    ) {
        val now = timeMs.longValue
        val barWidth = PlayingBarWidth.toPx()
        val gap = PlayingBarGap.toPx()
        val radius = CornerRadius(barWidth / 2f)
        for (index in PlayingBarDelaysMs.indices) {
            val period = PlayingBarPeriodMs
            val raw = (now - PlayingBarDelaysMs[index]) % period
            val phase = (if (raw < 0) raw + period else raw) / PlayingBarUpMs
            val up = if (phase <= 1f) phase else 2f - phase
            val height = size.height * (PlayingBarMinScale + (1f - PlayingBarMinScale) * up)
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(left, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = radius,
            )
        }
    }
}

private val PlayingBarsWidth = 15.dp
private val PlayingBarsHeight = 18.dp
private val PlayingBarWidth = 3.dp
private val PlayingBarGap = 3.dp
private val PlayingBarDelaysMs = longArrayOf(0L, 160L, 320L)
private const val PlayingBarUpMs = 520f
private const val PlayingBarPeriodMs = 1_040L
private const val PlayingBarMinScale = 0.35f
private const val BarsFrameIntervalNanos = 33_000_000L

@Composable
private fun EmptyLibraryHint() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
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
            text = "曲库还是空的",
            style = FollowTypeEmphasized.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "在哔哩哔哩里复制分享链接，回到这里粘贴即可开始播放。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
