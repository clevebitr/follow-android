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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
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
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.ImportState
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 曲库页：导入面板 + 曲目列表。
 *
 * 顶部是随滚动折叠的大标题顶栏；解析面板在曲库已有曲目时自动收成一行，
 * 点一下才展开完整输入框，空库时始终展开，省掉一次多余的点按。
 *
 * 行组件只接收曲目与一组稳定的回调，任意一首曲目变化时其余行都能跳过重组。
 */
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
    val topBar = rememberFollowTopBarState()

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

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "Follow",
            state = topBar,
        )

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
            item(key = "caption") {
                FollowSectionCaption(
                    text = "把正在听什么摆到屏幕上",
                    modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
                )
            }

            item(key = "import") {
                ImportPanel(
                    value = state.input,
                    onValueChange = { state.input = it },
                    loading = importState is ImportState.Loading,
                    hasTracks = tracks.isNotEmpty(),
                    onSubmit = { state.submitInput(state.input) },
                    onPaste = { state.importFromClipboard(clipboard.getText()?.text) },
                )
            }

            item(key = "import-status") {
                ImportStatusLine(importState = importState)
            }

            item(key = "library-header") {
                LibraryHeader(
                    count = tracks.size,
                    onPlayAll = { state.playAll() },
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
                        actions = actions,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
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

@Composable
private fun ImportStatusLine(importState: ImportState) {
    AnimatedVisibility(
        visible = importState is ImportState.Failure || importState is ImportState.Success,
        enter = fadeIn() + scaleIn(initialScale = 0.96f),
        exit = fadeOut() + scaleOut(targetScale = 0.96f),
    ) {
        val failure = importState as? ImportState.Failure
        Text(
            text = failure?.message ?: "已加入：${(importState as? ImportState.Success)?.title.orEmpty()}",
            style = MaterialTheme.typography.bodySmall,
            color = if (failure != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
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

@Composable
private fun TrackRow(
    track: Track,
    active: Boolean,
    isPlaying: Boolean,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        onClick = { actions.play(track) },
        shape = RoundedCornerShape(FollowRadius.largeIncreased),
        color = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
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
