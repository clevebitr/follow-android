package dev.follow.music.ui.link

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.LinkPlayback
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.LINK_ERROR_UNAUTHORIZED
import dev.follow.music.ui.state.LanLinkDeviceView
import dev.follow.music.ui.state.closeLinkPanel
import dev.follow.music.ui.state.linkCycleRepeat
import dev.follow.music.ui.state.linkHandoffTo
import dev.follow.music.ui.state.linkNext
import dev.follow.music.ui.state.linkPauseAllDevices
import dev.follow.music.ui.state.linkPlayPlaylist
import dev.follow.music.ui.state.linkPrevious
import dev.follow.music.ui.state.linkPullPlaylist
import dev.follow.music.ui.state.linkPushCurrentTrack
import dev.follow.music.ui.state.linkPushPlaylist
import dev.follow.music.ui.state.linkResumeAllDevices
import dev.follow.music.ui.state.linkSeek
import dev.follow.music.ui.state.linkTogglePlayback
import dev.follow.music.ui.state.toggleLinkPanel
import dev.follow.music.ui.state.unpairLanLink
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/** 互联胶囊是否应当显示：开启互联且至少配对过一台设备。 */
@Composable
fun rememberLanLinkCapsuleVisible(state: FollowAppState): Boolean =
    state.lanLinkSettings.enabled && state.lanLinkSettings.paired.isNotEmpty()

/**
 * 互联状态胶囊：手机端显示在顶栏上方，桌面端显示在侧边导航栏空白处。
 *
 * 只展示在线设备数与图标；点击由调用方展开或收起互联面板。
 */
@Composable
fun LanLinkCapsule(
    state: FollowAppState,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val devices = state.linkDevices.filter { it.paired }
    val online = devices.count { it.online }
    val dotColor = if (online > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val shape = if (compact) RoundedCornerShape(FollowRadius.large) else CapsuleShape
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        if (compact) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Devices,
                        contentDescription = if (expanded) "收起互联面板" else "展开互联面板",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                }
                Text(
                    text = "$online/${devices.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Icon(
                    imageVector = Icons.Rounded.Devices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "互联 $online/${devices.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 互联面板内容：在线设备概览、播放状态、播放控制、推送与歌单管理。
 *
 * 手机端显示在顶部胶囊展开后的浮层中，桌面端显示在侧边导航栏右侧的浮层中。
 */
@Composable
fun LinkPanelContent(
    state: FollowAppState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val devices = state.linkDevices.filter { it.paired }
    val online = devices.count { it.online }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "局域网音乐网络",
                    style = FollowTypeEmphasized.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (devices.isEmpty()) "尚未配对设备" else "$online / ${devices.size} 台设备在线",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭互联面板")
            }
        }

        if (devices.isEmpty()) {
            Text(
                text = "在「设置 → 局域网互联 → 设备管理」中选择设备发起互联，输入 6 位配对码后建立互联密钥。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }

        if (online >= 2) {
            Surface(
                shape = RoundedCornerShape(FollowRadius.largeIncreased),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "群控 $online 台在线设备",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { state.linkPauseAllDevices() }) { Text("全部暂停") }
                    TextButton(onClick = { state.linkResumeAllDevices() }) { Text("全部继续") }
                }
            }
        }

        devices.forEach { device ->
            key(device.id) {
                LinkDeviceCard(state = state, device = device)
            }
        }
    }
}

@Composable
private fun LinkDeviceCard(
    state: FollowAppState,
    device: LanLinkDeviceView,
) {
    var confirmUnpair by remember { mutableStateOf(false) }
    var playlistsExpanded by remember { mutableStateOf(false) }
    var dragPositionMs by remember(device.id) { mutableStateOf<Long?>(null) }

    Surface(
        shape = RoundedCornerShape(FollowRadius.largeIncreased),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (device.online) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                )
                Spacer(Modifier.size(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.name,
                        style = FollowTypeEmphasized.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(device.platform.ifBlank { "未知平台" })
                            append(if (device.online) " · 在线" else " · 离线")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { confirmUnpair = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.LinkOff,
                        contentDescription = "解除互联",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (!device.online) {
                Text(
                    text = if (device.error == LINK_ERROR_UNAUTHORIZED) {
                        "对方已不再信任本机，请点击右侧按钮解除互联后重新配对。"
                    } else {
                        "等待对方上线。请确认双方应用在前台并处于同一局域网。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                NowPlayingSection(device = device)
                PlaybackControlRow(state = state, device = device)
                ProgressControl(
                    device = device,
                    dragPositionMs = dragPositionMs,
                    onDrag = { dragPositionMs = it },
                    onDragFinished = {
                        dragPositionMs?.let { position ->
                            dragPositionMs = null
                            state.linkSeek(device.id, position)
                        }
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = { state.linkPushCurrentTrack(device.id) }) {
                        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("推送当前曲目")
                    }
                    TextButton(onClick = { state.linkHandoffTo(device.id) }) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("把播放交给它")
                    }
                }
                TextButton(onClick = { playlistsExpanded = !playlistsExpanded }) {
                    Icon(Icons.Rounded.PlaylistPlay, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(if (playlistsExpanded) "收起歌单管理" else "歌单管理")
                }
                AnimatedVisibility(
                    visible = playlistsExpanded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    PlaylistManagementSection(state = state, device = device)
                }
            }
        }
    }

    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text("解除互联？") },
            text = { Text("将删除与 ${device.name} 的共享密钥，对方设备不再受信任。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUnpair = false
                        state.unpairLanLink(device.id)
                    },
                ) { Text("解除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnpair = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun NowPlayingSection(device: LanLinkDeviceView) {
    val playback = device.playback
    Row(verticalAlignment = Alignment.CenterVertically) {
        CoverArt(
            url = playback.coverUrl,
            cornerRadius = FollowRadius.medium,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (playback.hasTrack) playback.title else "未在播放",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (playback.hasTrack) playback.artist.ifBlank { playback.album } else "对方设备空闲",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaybackControlRow(state: FollowAppState, device: LanLinkDeviceView) {
    val playing = device.playback.isPlaying
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        IconButton(onClick = { state.linkPrevious(device.id) }) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首")
        }
        IconButton(onClick = { state.linkTogglePlayback(device.id) }) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "暂停" else "播放",
            )
        }
        IconButton(onClick = { state.linkNext(device.id) }) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "下一首")
        }
        IconButton(onClick = { state.linkCycleRepeat(device.id) }) {
            Icon(Icons.Rounded.Repeat, contentDescription = "切换循环模式")
        }
    }
}

@Composable
private fun ProgressControl(
    device: LanLinkDeviceView,
    dragPositionMs: Long?,
    onDrag: (Long) -> Unit,
    onDragFinished: () -> Unit,
) {
    val playback = device.playback
    val duration = playback.durationMs.coerceAtLeast(0L)
    val shownPosition = (dragPositionMs ?: playback.positionMs).coerceAtLeast(0L)
    val progress = if (duration > 0L) {
        (shownPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column {
        Slider(
            value = progress,
            onValueChange = { fraction ->
                if (duration > 0L) onDrag((fraction * duration).toLong())
            },
            onValueChangeFinished = onDragFinished,
            enabled = duration > 0L,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = formatDuration(shownPosition),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = formatDuration(duration),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlaylistManagementSection(state: FollowAppState, device: LanLinkDeviceView) {
    val localPlaylists = state.library.playlists
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "推送本机歌单给对方",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (localPlaylists.isEmpty()) {
            Text(
                text = "本机还没有歌单",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            localPlaylists.forEach { playlist ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${playlist.name}（${playlist.trackIds.size} 首）",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { state.linkPushPlaylist(device.id, playlist.id) }) { Text("推送") }
                }
            }
        }
        Spacer(Modifier.size(2.dp))
        Text(
            text = "对方歌单",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (device.playlists.isEmpty()) {
            Text(
                text = "对方没有歌单",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            device.playlists.forEach { playlist ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${playlist.name}（${playlist.trackCount} 首）",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { state.linkPlayPlaylist(device.id, playlist.id) }) { Text("播放") }
                    TextButton(onClick = { state.linkPullPlaylist(device.id, playlist.id) }) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("拉取")
                    }
                }
            }
        }
    }
}

// 胶囊固定在根层，展开面板浮在内容之上
// agents see: .agents/memories/codes/ui-LinkPanel.md#顶部胶囊与桌面侧栏
/**
 * 手机端顶部互联胶囊宿主：不随顶栏标题滚动而移动。
 *
 * 收起时只占一颗胶囊；展开后在下方浮出互联面板，点击面板外区域收起。
 */
@Composable
fun LanLinkIslandHost(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    if (!rememberLanLinkCapsuleVisible(state)) return
    val expanded = state.linkPanelExpanded
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (expanded) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { state.closeLinkPanel() })
                    },
            )
        }
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LanLinkCapsule(
                state = state,
                expanded = expanded,
                onClick = { state.toggleLinkPanel() },
            )
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
            ) {
                Surface(
                    shape = RoundedCornerShape(FollowRadius.extraLarge),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .padding(top = 8.dp, start = 12.dp, end = 12.dp)
                        .widthIn(max = 380.dp)
                        .heightIn(max = 460.dp),
                ) {
                    LinkPanelContent(state = state, onClose = { state.closeLinkPanel() })
                }
            }
        }
    }
}
