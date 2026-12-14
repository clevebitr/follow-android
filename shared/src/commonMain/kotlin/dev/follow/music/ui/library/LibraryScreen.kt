package dev.follow.music.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.Track
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.SelectionAction
import dev.follow.music.ui.components.SelectionActionBar
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.BatchState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.ImportState
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 曲库页：导入面板 + 曲目列表。
 *
 * 支持列表与网格两种视图，长按进入多选后可批量重新解析音轨或匹配元数据；
 * 批量任务串行执行，进度与当前曲目固定在列表上方的横条里，不随滚动消失。
 *
 * 行组件只接收曲目与一组稳定的回调，任意一首曲目变化时其余行都能跳过重组。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    state: FollowAppState,
    playingTrackId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val importState = state.importState
    val tracks = state.library.tracks
    val batch = state.batch
    val topBar = rememberFollowTopBarState()

    var gridMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedIds.isNotEmpty()

    val actions = remember(state) {
        LibraryActions(
            play = { track -> state.play(track) },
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

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "Follow",
            state = topBar,
            actions = {
                IconButton(onClick = { gridMode = !gridMode }) {
                    Icon(
                        imageVector = if (gridMode) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                        contentDescription = if (gridMode) "切换为列表视图" else "切换为网格视图",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )

        if (selectionMode || batch.running || batch.message != null) {
            BatchBar(
                state = state,
                batch = batch,
                selectedIds = selectedIds,
                totalCount = tracks.size,
                onSelectAll = { selectedIds = tracks.map { it.id }.toSet() },
                onClearSelection = { selectedIds = emptySet() },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (gridMode) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(topBar.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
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
                            active = track.id == playingTrackId,
                            isPlaying = isPlaying,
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
                    start = 16.dp,
                    end = 16.dp,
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
                            active = track.id == playingTrackId,
                            isPlaying = isPlaying,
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
        FollowSectionCaption(
            text = "把正在听什么摆到屏幕上",
            modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
        )

        ImportPanel(
            value = state.input,
            onValueChange = { state.input = it },
            loading = importState is ImportState.Loading,
            hasTracks = tracks.isNotEmpty(),
            onSubmit = { state.submitInput(state.input) },
            onPaste = { state.importFromClipboard(clipboard.getText()?.text) },
        )

        ImportStatusLine(importState = importState)

        LibraryHeader(
            count = tracks.size,
            onPlayAll = { state.playAll() },
        )

        PlaylistShelf(state = state)
    }
}

/**
 * 曲库内的歌单入口。
 *
 * 歌单不再是独立分区：这里横向列出全部歌单，点卡片进详情，
 * 右侧给「全部」与「新建」，曲目多的时候不必先滚到底部再找歌单。
 */
@Composable
private fun PlaylistShelf(state: FollowAppState) {
    val playlists = state.library.playlists

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "歌单",
                style = FollowTypeEmphasized.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${playlists.size} 个",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            if (playlists.isNotEmpty()) {
                TextButton(onClick = { state.navigateTo(Screen.Playlists) }) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text("全部")
                }
            }
            TextButton(onClick = { state.openPlaylistEditor() }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(2.dp))
                Text("新建")
            }
        }

        if (playlists.isEmpty()) {
            Text(
                text = "还没有歌单，新建一个把喜欢的曲目收在一起",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
            return@Column
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(playlists, key = { it.id }) { playlist ->
                PlaylistCard(
                    name = playlist.name,
                    count = playlist.trackIds.size,
                    onClick = { state.navigateTo(Screen.PlaylistDetail(playlist.id)) },
                )
            }
        }
    }
}

/** 歌单卡片：名称与曲目数，作为曲库页的横向入口，详情页另有一整行列表。 */
@Composable
private fun PlaylistCard(
    name: String,
    count: Int,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(FollowRadius.large),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.width(132.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Icon(
                imageVector = Icons.Rounded.QueueMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$count 首",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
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
        modifier = modifier,
    ) {
        if (batch.running) {
            SelectionAction(text = "取消", onClick = { state.cancelBatch() })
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

        SelectionAction(
            text = "退出",
            onClick = {
                onClearSelection()
                state.dismissBatch()
            },
        )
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
    active: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    actions: LibraryActions,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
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

        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.artist.ifBlank { "未知来源" },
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
    hasTracks: Boolean,
    onSubmit: () -> Unit,
    onPaste: () -> Unit,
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

                    if (hasTracks) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                            text = "粘贴链接导入新歌",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "支持分享链接、BV 号与 b23.tv 短链",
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
 * 成功结果由 Snackbar 告知，不占用列表空间；失败必须留在原地，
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
    active: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    actions: LibraryActions,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        track.artist.ifBlank { "未知来源" },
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

/** 正在播放的跳动条，用无限过渡的三根高低柱表示播放状态。 */
@Composable
private fun PlayingBars(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "playing-bars")
    val phases = listOf(0, 160, 320)

    Row(
        modifier = modifier.height(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        phases.forEach { delayMs ->
            val scale by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520, easing = LinearEasing, delayMillis = delayMs),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar-$delayMs",
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(scale)
                    .clip(CapsuleShape)
                    .background(color),
            )
        }
    }
}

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
