package dev.follow.music.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.LibrarySort
import dev.follow.music.core.Track
import dev.follow.music.core.filterTracks
import dev.follow.music.core.formatListenDuration
import dev.follow.music.core.sortTracks
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.FollowTopBarState
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.components.rememberPlaybackFraction
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.SelectionAction
import dev.follow.music.ui.components.SelectionActionBar
import dev.follow.music.ui.components.TagBadge
import dev.follow.music.ui.state.BatchState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.PlayingUi
import dev.follow.music.ui.state.ImportState
import dev.follow.music.ui.state.LibraryPage
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.currentIsDarkTheme
import dev.follow.music.ui.theme.rememberFluidColors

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
    // 搜索词不落盘，切页时清空
    // agents see: .agents/memories/codes/ui-HomeHeader.md#首次进入页面的搜索与导入入口
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    // 外部状态（返回自歌单详情、点徽章）与滑动互相同步，避免两边各记一份页码。
    LaunchedEffect(page) {
        if (pagerState.currentPage != page.ordinal) pagerState.animateScrollToPage(page.ordinal)
    }
    LaunchedEffect(pagerState.currentPage) {
        val target = LibraryPage.entries[pagerState.currentPage]
        if (state.libraryPage != target) state.selectLibraryPage(target)
    }
    // 搜索只服务曲目页：离开时收起并清空，回来不残留过滤条件。
    LaunchedEffect(page) {
        if (page != LibraryPage.Tracks) {
            searchOpen = false
            query = ""
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "Follow",
            state = topBar,
            actions = {
                when (page) {
                    LibraryPage.Tracks -> Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) query = ""
                            },
                        ) {
                            Icon(
                                imageVector = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = if (searchOpen) "关闭搜索" else "搜索曲库",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { state.openImportSheet() }) {
                            Icon(
                                imageVector = Icons.Rounded.AddLink,
                                contentDescription = "导入音乐",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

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

        AnimatedVisibility(
            visible = page == LibraryPage.Tracks && searchOpen,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            LibrarySearchField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
        }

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
                    query = query,
                )

                LibraryPage.Playlists -> PlaylistsPage(state = state)
            }
        }
    }
}

/** 顶栏展开的搜索框：输入即过滤，清空后回到聚合头部。 */
@Composable
private fun LibrarySearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text("搜索曲名、艺人或专辑") },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "清空搜索")
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        singleLine = true,
        shape = RoundedCornerShape(FollowRadius.large),
        textStyle = MaterialTheme.typography.bodyLarge,
    )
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

/** 曲目页：聚合头部、搜索过滤、排序、曲目列表或网格，以及多选批量横条。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TracksPage(
    state: FollowAppState,
    playing: State<PlayingUi>,
    topBar: FollowTopBarState,
    gridMode: Boolean,
    query: String,
) {
    // 分享导入的占位曲目只在所属歌单里出现，曲目页不拿它充数。
    val tracks = remember(state.library.tracks) {
        state.library.tracks.filterNot { it.pendingSource }
    }
    // 过滤与排序一次算完：搜索框每敲一个字都重建这份列表，排序也在这一步落定。
    val sort = state.librarySort
    val visibleTracks = remember(tracks, query, sort) {
        sortTracks(filterTracks(tracks, query), sort)
    }
    val searching = query.isNotBlank()
    val visibleDurationMs = remember(visibleTracks) { visibleTracks.sumOf { it.durationMs } }
    // 聚合块的入场只在首次进入曲目页时播一次，滚动回来或切页回来都不重播。
    var homeEntered by rememberSaveable { mutableStateOf(false) }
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
                totalCount = visibleTracks.size,
                onSelectAll = { selectedIds = visibleTracks.map { it.id }.toSet() },
                onClearSelection = { selectedIds = emptySet() },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        // 头部渐层随内容滚走，这里把它铺在列表后面：髡列表的横向留白不影响它铺满全宽。
        val surface = MaterialTheme.colorScheme.surface
        val dark = currentIsDarkTheme
        val fluid = rememberFluidColors(LocalArtworkPalette.current)
        val wash = remember(fluid.lead, surface, dark) {
            Brush.verticalGradient(
                listOf(
                    fluid.lead.copy(alpha = if (dark) 0.34f else 0.22f),
                    surface.copy(alpha = 0f),
                ),
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (tracks.isNotEmpty() && !searching) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HomeWashHeight)
                        .background(wash),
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
                    if (tracks.isEmpty()) {
                        item(key = "guide", span = { GridItemSpan(maxLineSpan) }) {
                            EmptyLibraryGuide(state = state)
                        }
                    } else {
                        if (!searching) {
                            item(key = "home", span = { GridItemSpan(maxLineSpan) }) {
                                HomeHeader(
                                    state = state,
                                    tracks = tracks,
                                    playEntrance = !homeEntered,
                                    onEntranceEnd = { homeEntered = true },
                                )
                            }
                        }

                        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                            LibraryHeader(
                                count = visibleTracks.size,
                                totalDurationMs = visibleDurationMs,
                                sort = sort,
                                onSort = { state.selectLibrarySort(it) },
                                grid = gridMode,
                                onToggleGrid = { state.toggleLibraryGrid() },
                                onPlayAll = { state.playAll() },
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }

                        if (visibleTracks.isEmpty()) {
                            item(key = "no-match", span = { GridItemSpan(maxLineSpan) }) {
                                NoMatchHint()
                            }
                        } else {
                            items(visibleTracks, key = { it.id }) { track ->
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
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (tracks.isEmpty()) {
                        item(key = "guide") { EmptyLibraryGuide(state = state) }
                    } else {
                        if (!searching) {
                            item(key = "home") {
                                HomeHeader(
                                    state = state,
                                    tracks = tracks,
                                    playEntrance = !homeEntered,
                                    onEntranceEnd = { homeEntered = true },
                                )
                            }
                        }

                        item(key = "header") {
                            LibraryHeader(
                                count = visibleTracks.size,
                                totalDurationMs = visibleDurationMs,
                                sort = sort,
                                onSort = { state.selectLibrarySort(it) },
                                grid = gridMode,
                                onToggleGrid = { state.toggleLibraryGrid() },
                                onPlayAll = { state.playAll() },
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }

                        if (visibleTracks.isEmpty()) {
                            item(key = "no-match") { NoMatchHint() }
                        } else {
                            items(visibleTracks, key = { it.id }) { track ->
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

/**
 * 曲库标题区：大字标题、数量与总时长摘要，右侧排序菜单与视图切换。
 *
 * 全部播放单独一行放在摘要旁：标题行的宽度留给两个图标，窄屏不会把标题挤断。
 */
@Composable
private fun LibraryHeader(
    count: Int,
    totalDurationMs: Long,
    sort: LibrarySort,
    onSort: (LibrarySort) -> Unit,
    grid: Boolean,
    onToggleGrid: () -> Unit,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "曲库",
                style = FollowTypeEmphasized.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            LibrarySortMenu(sort = sort, onSort = onSort)
            LibraryViewToggle(grid = grid, onToggle = onToggleGrid)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = librarySummary(count, totalDurationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count > 0) {
                TextButton(onClick = onPlayAll) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("全部播放")
                }
            }
        }
    }
}

/** 曲库摘要：首数与总时长；总时长缺失时只给首数。 */
private fun librarySummary(count: Int, totalDurationMs: Long): String =
    if (totalDurationMs > 0L) "$count 首 · ${formatListenDuration(totalDurationMs)}" else "$count 首"

/** 排序入口：图标按钮加下拉菜单，当前方式用勾标记。 */
@Composable
private fun LibrarySortMenu(
    sort: LibrarySort,
    onSort: (LibrarySort) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Rounded.SwapVert,
                contentDescription = "排序：${sort.label}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            LibrarySort.entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry.label) },
                    trailingIcon = if (entry == sort) {
                        { Icon(Icons.Rounded.Check, contentDescription = "当前排序") }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onSort(entry)
                    },
                )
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
    var menuOpen by remember { mutableStateOf(false) }

    // 当前播放行用 primary 容器，与多选行的 secondary 容器分开；两种高亮不叠色。
    val rowColor = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        active -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val titleColor = when {
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val detailColor = when {
        selected -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.76f)
        active -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(FollowRadius.largeIncreased),
        color = rowColor,
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else actions.play(track) },
                onLongClick = onToggleSelect,
            ),
    ) {
        Box {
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
                    modifier = Modifier.size(if (active) 56.dp else 52.dp),
                    cornerRadius = FollowRadius.medium,
                )

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            // 不填满剩余宽度：徽标紧跟标题，不漂到行尾；标题过长时先截断标题。
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (track.isLocal) {
                            Spacer(Modifier.width(8.dp))
                            // 行被选中或正在播放时底色变重，徽章需要换色才看得出来。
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
                        color = detailColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                if (active) {
                    PlayingBars(
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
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

            // 进度线压在行底部：只在当前播放行出现，订阅点收在这一小组合里。
            if (active) {
                PlaybackLine(
                    durationMs = track.durationMs,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

/**
 * 当前播放行底部的细进度线。
 *
 * 进度订阅只在这一小组合里，逐次进度刷新不会让整行重组。
 */
@Composable
private fun PlaybackLine(
    durationMs: Long,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val visible = LocalTabContentVisible.current
    val fraction = rememberPlaybackFraction(durationMs = durationMs, enabled = { visible })
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 5.dp)
            .height(2.dp)
            .clip(CapsuleShape)
            .background(color.copy(alpha = 0.22f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(color),
        )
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

/**
 * 空库引导：三步说明加两个主按钮。
 *
 * 曲库为空时占据首屏，替代原来的空状态图标与已展开的导入面板；
 * 失败提示写在这里，剪贴板里没有链接时用户正好能看到。
 */
@Composable
private fun EmptyLibraryGuide(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    Surface(
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = "曲库还是空的",
                style = FollowTypeEmphasized.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            GuideStep(index = 1, text = "在哔哩哔哩里复制分享链接或 BV 号")
            GuideStep(index = 2, text = "回到这里粘贴，解析完成后自动加入曲库")
            GuideStep(index = 3, text = "点曲目即可播放，歌词会自动匹配")
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = { state.importFromClipboard(clipboard.getText()?.text) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("粘贴链接")
                }
                FilledTonalButton(
                    onClick = { state.chooseLocalAudioFiles() },
                    enabled = !state.localImportBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.localImportBusy) "正在导入" else "导入本地")
                }
            }
            ImportStatusLine(importState = state.importState)
        }
    }
}

/** 引导里的一步：圆形序号加一句说明。 */
@Composable
private fun GuideStep(index: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(22.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "$index",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 搜索无结果时的占位。 */
@Composable
private fun NoMatchHint() {
    Text(
        text = "没有匹配的曲目，换个关键词试试",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
    )
}

/** 头部渐层的高度：向下淡出到 surface，超过这个高度不再有可见颜色。 */
private val HomeWashHeight = 260.dp
