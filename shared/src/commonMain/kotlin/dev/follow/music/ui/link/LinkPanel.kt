package dev.follow.music.ui.link

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.follow.music.core.LinkPlayback
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.desktop.LocalDesktopLayout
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
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import kotlinx.coroutines.flow.first

/** 手机端胶囊高度与顶栏图标按钮同高。 */
private val LanLinkCapsuleHeight = 48.dp

/** 面板顶边相对状态栏的偏移，与 64dp 顶栏行高对齐，位于胶囊下方 8dp。 */
private val LanLinkPanelTopPadding = 64.dp
private val LinkPanelMaxWidth = 380.dp
private val LinkPanelMaxHeight = 460.dp
private const val LinkPanelScrimAlpha = 0.24f

/** 收起动画与播放页缩回胶囊共用同一时长和缓动曲线。 */
private val LinkPanelCloseSpec: FiniteAnimationSpec<Float> =
    tween(durationMillis = 240, easing = EmphasizedEasing)

/** 展开到该进度前不绘制面板底色与内容，避免起点处与透明胶囊重叠时出现突兀色块。 */
private fun panelContentReveal(progress: Float): Float =
    ((progress.coerceIn(0f, 1f) - 0.25f) / 0.55f).coerceIn(0f, 1f)

/** 手机端胶囊在根坐标中的矩形，供面板展开动效作为起点。 */
@Stable
class LanLinkAnchor {
    var bounds by mutableStateOf(Rect.Zero)
}

/** 顶栏胶囊位置的传递通道；为空时胶囊入口与面板宿主不渲染。 */
val LocalLanLinkAnchor = compositionLocalOf<LanLinkAnchor?> { null }

/** 当前页面是否属于前台分区；播放页展开期间底部分区仍需显示胶囊，由外层自然遮住。 */
val LocalLinkCapsuleActive = compositionLocalOf { true }

/** 互联胶囊是否应当显示：开启互联且至少配对过一台设备。 */
@Composable
fun rememberLanLinkCapsuleVisible(state: FollowAppState): Boolean =
    state.lanLinkSettings.enabled && state.lanLinkSettings.paired.isNotEmpty()

/**
 * 互联状态胶囊：手机端嵌入顶栏动作区且无背景，桌面端显示在侧边导航栏空白处。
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
    if (compact) {
        Surface(
            shape = RoundedCornerShape(FollowRadius.large),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = modifier
                .clip(RoundedCornerShape(FollowRadius.large))
                .clickable(
                    onClickLabel = if (expanded) "收起互联面板" else "展开互联面板",
                    onClick = onClick,
                ),
        ) {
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
        }
        return
    }
    Row(
        modifier = modifier
            .clip(CapsuleShape)
            .clickable(
                onClickLabel = if (expanded) "收起互联面板" else "展开互联面板",
                onClick = onClick,
            )
            .height(LanLinkCapsuleHeight)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Icon(
            imageVector = Icons.Rounded.Devices,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "$online/${devices.size}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * 顶栏动作区里的互联胶囊入口，应放在页面原有动作之后。
 *
 * 桌面端由侧边导航栏胶囊接管，后台分页不重复渲染也不上报位置。
 */
@Composable
fun LanLinkTopBarAction(
    state: FollowAppState,
    active: Boolean = true,
) {
    if (LocalDesktopLayout.current || !active || !LocalLinkCapsuleActive.current) return
    if (state.onboardingVisible || !rememberLanLinkCapsuleVisible(state)) return
    val anchor = LocalLanLinkAnchor.current ?: return
    LanLinkCapsule(
        state = state,
        expanded = state.linkPanelExpanded,
        onClick = { state.toggleLinkPanel() },
        modifier = Modifier.onGloballyPositioned { coordinates ->
            anchor.bounds = coordinates.boundsInRoot()
        },
    )
}

/**
 * 互联面板内容：在线设备概览、播放状态、播放控制、推送与歌单管理。
 *
 * 手机端显示在顶部胶囊展开后的浮层中，桌面端显示在侧边导航栏右侧的浮层中。
 * 桌面端传入 `collapsibleControls = false`，设备控制区保持常显。
 */
@Composable
fun LinkPanelContent(
    state: FollowAppState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    collapsibleControls: Boolean = true,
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
                LinkDeviceCard(
                    state = state,
                    device = device,
                    collapsibleControls = collapsibleControls,
                )
            }
        }
    }
}

@Composable
private fun LinkDeviceCard(
    state: FollowAppState,
    device: LanLinkDeviceView,
    collapsibleControls: Boolean,
) {
    var confirmUnpair by remember { mutableStateOf(false) }
    var playlistsExpanded by remember { mutableStateOf(false) }
    var controlsExpanded by remember { mutableStateOf(!collapsibleControls) }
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
                if (collapsibleControls) {
                    // 控制区默认折叠，避免多台设备时面板内容过长
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FollowRadius.medium))
                            .clickable { controlsExpanded = !controlsExpanded }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "播放控制",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (controlsExpanded) {
                                Icons.Rounded.ExpandLess
                            } else {
                                Icons.Rounded.ExpandMore
                            },
                            contentDescription = if (controlsExpanded) "收起播放控制" else "展开播放控制",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedVisibility(
                    visible = controlsExpanded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                Icon(
                                    Icons.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("推送当前曲目")
                            }
                            TextButton(onClick = { state.linkHandoffTo(device.id) }) {
                                Icon(
                                    Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("把播放交给它")
                            }
                        }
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

// 面板固定在根层，从胶囊位置变形展开，浮在内容之上
// agents see: .agents/memories/codes/ui-LinkPanel.md#顶部胶囊与桌面侧栏
/**
 * 手机端互联面板宿主：面板固定在根层，不随顶栏标题折叠滚动而移动。
 *
 * 胶囊位于各页面顶栏右侧；展开后从胶囊矩形向左下方弹簧变形为面板，点击面板外区域收起。
 * 收起进度归零后移除面板，动效期间各项插值只在绘制阶段读取。
 */
@Composable
fun LanLinkIslandHost(
    state: FollowAppState,
    modifier: Modifier = Modifier,
) {
    if (!rememberLanLinkCapsuleVisible(state)) return
    val anchor = LocalLanLinkAnchor.current ?: return
    val expanded = state.linkPanelExpanded
    // 收起动画期间面板保持组合，动画结束再移除
    var panelPresent by remember { mutableStateOf(expanded) }
    val progress = remember { Animatable(0f) }
    var panelOrigin by remember { mutableStateOf(Offset.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val window = LocalWindowSize.current
    val density = LocalDensity.current
    val capsuleRadiusPx = with(density) { (LanLinkCapsuleHeight / 2).toPx() }
    val panelRadiusPx = with(density) { FollowRadius.extraLarge.toPx() }
    val borderPx = with(density) { 1.dp.toPx() }
    val panelColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val panelClip = remember { Path() }

    LaunchedEffect(expanded) {
        if (expanded) {
            if (!panelPresent) {
                panelPresent = true
                panelSize = IntSize.Zero
                progress.snapTo(0f)
            }
            // 面板完成首次测量后再启动插值，否则缺少终点矩形
            snapshotFlow { panelSize != IntSize.Zero }.first { it }
            progress.animateTo(1f, FollowMotion.slowSpatial)
        } else if (panelPresent) {
            progress.animateTo(0f, LinkPanelCloseSpec)
            panelPresent = false
            panelSize = IntSize.Zero
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (panelPresent) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        drawRect(Color.Black.copy(alpha = LinkPanelScrimAlpha * progress.value))
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { state.closeLinkPanel() })
                    },
            )
        }
        // 限宽约束写在填充尺寸之前，面板右边缘与限宽后的顶栏右边缘对齐
        Box(
            modifier = Modifier
                .widthIn(max = window.contentMaxWidth)
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = LanLinkPanelTopPadding),
            contentAlignment = Alignment.TopEnd,
        ) {
            if (panelPresent) {
                Box(modifier = Modifier.padding(end = 12.dp)) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = LinkPanelMaxWidth)
                            .heightIn(max = LinkPanelMaxHeight)
                            .onGloballyPositioned { coordinates ->
                                panelOrigin = coordinates.positionInRoot()
                                panelSize = coordinates.size
                            }
                            .drawWithContent {
                                if (panelSize == IntSize.Zero) return@drawWithContent
                                val p = progress.value.coerceIn(0f, 1f)
                                val capsuleBounds = anchor.bounds
                                val target = Rect(
                                    left = 0f,
                                    top = 0f,
                                    right = size.width,
                                    bottom = size.height,
                                )
                                val source = Rect(
                                    left = capsuleBounds.left - panelOrigin.x,
                                    top = capsuleBounds.top - panelOrigin.y,
                                    right = capsuleBounds.right - panelOrigin.x,
                                    bottom = capsuleBounds.bottom - panelOrigin.y,
                                )
                                val rect = lerpPanelRect(source, target, p)
                                val radius = capsuleRadiusPx + (panelRadiusPx - capsuleRadiusPx) * p
                                val corner = CornerRadius(radius, radius)
                                // 容器底色与投影随进度淡入，收起到底时透明胶囊下不会残留色块
                                val shellAlpha = p
                                // 投影随容器矩形变化，Surface 阴影只跟随固定布局尺寸
                                val spread = 4.dp.toPx()
                                drawRoundRect(
                                    color = Color.Black.copy(alpha = 0.10f * shellAlpha),
                                    topLeft = Offset(rect.left - spread, rect.top - spread * 0.5f),
                                    size = Size(rect.width + spread * 2, rect.height + spread * 2),
                                    cornerRadius = CornerRadius(radius + spread, radius + spread),
                                )
                                drawRoundRect(
                                    color = panelColor.copy(alpha = panelColor.alpha * shellAlpha),
                                    topLeft = rect.topLeft,
                                    size = rect.size,
                                    cornerRadius = corner,
                                )
                                // 描边在展开中段最明显，两端都淡出
                                val borderAlpha = 0.5f * shellAlpha * (1f - p)
                                if (borderAlpha > 0.001f) {
                                    drawRoundRect(
                                        color = borderColor.copy(alpha = borderAlpha),
                                        topLeft = rect.topLeft,
                                        size = rect.size,
                                        cornerRadius = corner,
                                        style = Stroke(width = borderPx),
                                    )
                                }
                                panelClip.reset()
                                panelClip.addRoundRect(RoundRect(rect, corner))
                                val contentScope = this
                                clipPath(panelClip) {
                                    with(contentScope) { drawContent() }
                                }
                            },
                    ) {
                        LinkPanelContent(
                            state = state,
                            onClose = { state.closeLinkPanel() },
                            modifier = Modifier.graphicsLayer {
                                alpha = panelContentReveal(progress.value)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** 在胶囊矩形与面板矩形之间插值，[progress] 为 0 时与胶囊重合。 */
private fun lerpPanelRect(from: Rect, to: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        left = from.left + (to.left - from.left) * p,
        top = from.top + (to.top - from.top) * p,
        right = from.right + (to.right - from.right) * p,
        bottom = from.bottom + (to.bottom - from.bottom) * p,
    )
}
