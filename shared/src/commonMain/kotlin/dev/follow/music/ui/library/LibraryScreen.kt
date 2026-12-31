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
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.LibrarySort
import dev.follow.music.core.Track
import dev.follow.music.data.LibraryState
import dev.follow.music.core.filterTracks
import dev.follow.music.core.formatListenDuration
import dev.follow.music.core.sortTracks
import dev.follow.music.core.playableOnly
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.FollowTopBarState
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.LocalTabContentVisible
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.components.rememberPlaybackFraction
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.components.SelectionAction
import dev.follow.music.ui.components.SelectionActionBar
import dev.follow.music.ui.components.TagBadge
import dev.follow.music.ui.link.LanLinkTopBarAction
import dev.follow.music.ui.state.BatchState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.PlayingUi
import dev.follow.music.ui.state.ImportState
import dev.follow.music.ui.state.LibraryPage
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.state.playlists
import dev.follow.music.ui.state.openPlaylistEditor
import dev.follow.music.ui.state.openPlaylistPicker
import dev.follow.music.ui.state.openPlaylistExport
import dev.follow.music.ui.state.pickSharedPlaylist
import dev.follow.music.ui.state.openEditTrack
import dev.follow.music.ui.state.openMatch
import dev.follow.music.ui.state.startBatchResolve
import dev.follow.music.ui.state.startBatchMetadata
import dev.follow.music.ui.state.cancelBatch
import dev.follow.music.ui.state.dismissBatch
import dev.follow.music.ui.state.openImportSheet
import dev.follow.music.ui.state.openPushPanelForTracks
import dev.follow.music.ui.state.importFromClipboard
import dev.follow.music.ui.state.chooseLocalAudioFiles
import dev.follow.music.ui.state.play
import dev.follow.music.ui.state.resumeFrom
import dev.follow.music.ui.state.resumePointOf
import dev.follow.music.ui.state.playAll
import dev.follow.music.ui.state.moveTrack
import dev.follow.music.ui.state.removeTrack
import dev.follow.music.ui.state.selectLibraryPage
import dev.follow.music.ui.state.libraryGrid
import dev.follow.music.ui.state.toggleLibraryGrid
import dev.follow.music.ui.state.librarySort
import dev.follow.music.ui.state.selectLibrarySort
import dev.follow.music.ui.state.startTrackRadio

/**
 * 曲库分区：曲目与歌单两页。
 *
 * 顶部分类徽章与左右滑动都能换页，页内各自滚动；多选与批量任务的横条固定在曲目页顶部。
 * 歌单页属于本分区，没有独立顶栏，避免出现分区嵌套的导航层级。
 *
 * 行组件只接收曲目与一组稳定的回调，单首曲目变化时其余行可以跳过重组。
 */
@Composable
fun LibraryScreen(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    val page = state.libraryPage
    val pagerState = rememberPagerState(initialPage = page.ordinal, pageCount = { LibraryPage.entries.size })
    val topBar = rememberFollowTopBarState()
    // 搜索词不保存到文件，切页时清空
    // agents see: .agents/memories/codes/ui-HomeHeader.md#首次进入页面的搜索与导入入口
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    // 展开搜索框后自动聚焦，桌面端可以直接输入。
    LaunchedEffect(searchOpen) {
        if (searchOpen) runCatching { searchFocusRequester.requestFocus() }
    }

    // 外部状态（从歌单详情返回、点击分类徽章）与左右滑动互相同步，避免两处各自保存页码。
    LaunchedEffect(page) {
        if (pagerState.currentPage != page.ordinal) pagerState.animateScrollToPage(page.ordinal)
    }
    LaunchedEffect(pagerState.currentPage) {
        val target = LibraryPage.entries[pagerState.currentPage]
        if (state.libraryPage != target) state.selectLibraryPage(target)
    }
    // 搜索仅用于曲目页：离开时收起并清空，返回时不会残留过滤条件。
    LaunchedEffect(page) {
        if (page != LibraryPage.Tracks) {
            searchOpen = false
            query = ""
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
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
                            LanLinkTopBarAction(state = state)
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
                            LanLinkTopBarAction(state = state)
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
                    focusRequester = searchFocusRequester,
                    onClose = {
                        searchOpen = false
                        query = ""
                    },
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
}

/** 顶栏展开的搜索框：输入内容直接作为过滤条件，清空后重新显示聚合头部。 */
@Composable
private fun LibrarySearchField(
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            // 搜索框内的 Esc 关闭搜索，避免被窗口级快捷键当成返回上一级。
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onClose()
                    true
                } else {
                    false
                }
            },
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

/** 曲库分区的分类徽章，点击切换曲目页与歌单页。 */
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

/** 曲目页：聚合头部、搜索过滤与排序结果、列表或网格，以及多选与批量横条。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TracksPage(
    state: FollowAppState,
    playing: State<PlayingUi>,
    topBar: FollowTopBarState,
    gridMode: Boolean,
    query: String,
) {
    // 播放页盖住曲库时不订阅曲库快照：起播与进度写入会替换整份 library，
    // 离屏列表随之重组会占用播放页展开动画的渲染时间。离开播放页后重新读取最新快照。
    // agents see: .agents/memories/codes/ui-HomeHeader.md#被播放页遮挡时的快照冻结
    val visible = LocalTabContentVisible.current
    val cachedLibrary = remember { arrayOfNulls<LibraryState>(1) }
    val library = if (visible) {
        state.library.also { cachedLibrary[0] = it }
    } else {
        cachedLibrary[0] ?: state.library
    }
    // 分享导入的占位曲目只在所属歌单中显示，曲目页将其排除。
    val tracks = remember(library.tracks) {
        library.tracks.playableOnly()
    }
    // 过滤与排序合并在一次计算中，搜索条件变化时重新生成列表。
    val sort = library.librarySort
    val visibleTracks = remember(tracks, query, sort) {
        sortTracks(filterTracks(tracks, query), sort)
    }
    val searching = query.isNotBlank()
    val visibleDurationMs = remember(visibleTracks) { visibleTracks.sumOf { it.durationMs } }
    // 聚合块的入场动画只在首次进入曲目页时播放，滚动或切页后返回不重播。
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
            radio = { track -> state.startTrackRadio(track) },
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

        // 列表与网格共用同一个懒网格，切换排列方式只改列数，滚动位置不会丢失。
        val gridState = rememberLazyGridState()
        LazyVerticalGrid(
            columns = if (gridMode) {
                GridCells.Adaptive(minSize = window.libraryTileMinSize)
            } else {
                GridCells.Fixed(1)
            },
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBar.nestedScrollConnection)
                .topEdgeFade(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(if (gridMode) 10.dp else 6.dp),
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
                        if (gridMode) {
                            LibraryGridCell(
                                track = track,
                                playing = playing,
                                selectionMode = selectionMode,
                                selected = track.id in selectedIds,
                                actions = actions,
                                onToggleSelect = { toggleSelection(track) },
                                modifier = Modifier.animateItem(),
                            )
                        } else {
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
            // 底栏留白放在钶表末尾的独立项里：底栏高度状态变化时只重组这一项，
            // 不把整张列表与聚合头部一起重组。
            item(key = "bottom-clearance", span = { GridItemSpan(maxLineSpan) }) {
                BottomBarsClearance(extra = 24.dp - if (gridMode) 10.dp else 6.dp)
            }
        }
    }
}

/** 钶表末尾的底栏留白：高度在自身组合内读取，不订阅在外层列表里。 */
@Composable
private fun BottomBarsClearance(extra: Dp) {
    val inset = LocalBottomBarsInset.current.value
    Spacer(Modifier.height((inset + extra).coerceAtLeast(0.dp)))
}

/** 列表与网格视图的切换按钮。 */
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
 * 多选与批量操作横条。
 *
 * 选中状态下提供全选与两个批量操作；任务执行期间只保留取消操作，进度显示实际完成比例。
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
                text = "推送到…",
                onClick = {
                    state.openPushPanelForTracks(selectedIds.toList())
                    onClearSelection()
                },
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
 * 网格里的一个曲目格：封面在上、标题在下，右上角显示选中标记。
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
                // 宽屏下网格格子会被放大，因此使用中等缩略图尺寸。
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

/** 多选标记：未选中时为空心圆，选中后填充强调色并显示勾。 */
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

/** 曲库行的回调集合；标注 @Stable 后行组件才能稳定跳过重组。 */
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
    val radio: (Track) -> Unit,
)

/**
 * 导入失败时就地显示的提示。
 *
 * 解析进度与成功结果由底部导入面板显示；失败信息另外留在输入区下方，
 * 便于用户对照输入内容重试。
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
 * 曲库标题区：标题、数量与总时长摘要，以及排序菜单、视图切换与全部播放按钮。
 *
 * 全部播放放在第二行与摘要同行，标题行只放排序与视图切换两个图标，窄屏下标题不会被挤断。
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

/** 曲库摘要：曲目数量与总时长；总时长缺失时只显示数量。 */
private fun librarySummary(count: Int, totalDurationMs: Long): String =
    if (totalDurationMs > 0L) "$count 首 · ${formatListenDuration(totalDurationMs)}" else "$count 首"

/** 排序菜单入口：图标按钮加下拉菜单，当前排序方式用勾标记。 */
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

    // 当前播放行使用 primaryContainer，多选行使用 secondaryContainer，两种高亮不会叠加。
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
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (selectionMode) onToggleSelect() else actions.play(track) },
                    onLongClick = onToggleSelect,
                ),
        ) {
            // 进度底色绘制在内容背后：已播放部分从左向右填充强调色，圆角由外层 Surface 裁剪。
            if (active) {
                PlaybackFill(
                    durationMs = track.durationMs,
                    modifier = Modifier.matchParentSize(),
                )
            }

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
                            // 标题不占满剩余宽度，使本地徽章紧跟标题；标题过长时优先截断标题。
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (track.isLocal) {
                            Spacer(Modifier.width(8.dp))
                            // 选中或播放时行底色变深，徽章改用 surface 背景以保持可见。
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
                            text = { Text("以此开电台") },
                            onClick = { menuOpen = false; actions.radio(track) },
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
}

// 进度订阅只影响底色，不让整行重组
// agents see: .agents/memories/codes/ui-HomeHeader.md#聚合块的入场与高度约束
/** 当前播放行的进度底色，已播放部分从左向右填充强调色。 */
@Composable
private fun PlaybackFill(
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    val visible = LocalTabContentVisible.current
    val fraction = rememberPlaybackFraction(durationMs = durationMs, enabled = { visible })
    val color = MaterialTheme.colorScheme.primary.copy(alpha = PlaybackFillAlpha)
    Box(
        modifier = modifier.drawBehind {
            if (fraction > 0f) {
                drawRect(color = color, size = Size(size.width * fraction, size.height))
            }
        },
    )
}

/** 进度底色的不透明度：既能分辨已播放部分，又不影响文字可读性。 */
private const val PlaybackFillAlpha = 0.22f

/**
 * 正在播放的律动条。
 *
 * 只在绘制阶段推进相位，不触发布局；分区不可见时停止帧循环，
 * 避免被播放页覆盖时仍按屏幕帧率重绘。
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
 * 空库引导：三步说明与两个主要按钮。
 *
 * 曲库为空时显示在首屏顶部；导入失败提示也放在这里，
 * 让剪贴板没有链接时也能看到失败原因。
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

/** 搜索无结果时的提示。 */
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
