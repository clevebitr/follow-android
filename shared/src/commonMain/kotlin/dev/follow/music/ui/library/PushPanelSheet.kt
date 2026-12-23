package dev.follow.music.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.lan.DlnaRenderer
import dev.follow.music.lan.LanFollowPeer
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.components.FollowSheetTopShape
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.LoadingIndicator
import dev.follow.music.ui.components.SheetColumn
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.closePushPanel
import dev.follow.music.ui.state.pushToDlna
import dev.follow.music.ui.state.pushToFollow
import dev.follow.music.ui.state.rescanPushDevices
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 推送面板。
 *
 * 从底部弹出后同时扫描同一网络内的 Follow 设备与 DLNA 渲染器；
 * Follow 设备接收整批曲目或歌单，DLNA 设备只接受单曲投送。
 * 面板中的设备列表在扫描完成后固定，发送期间禁用其他操作并显示当前发送项进度。
 */
@Composable
fun PushPanelSheet(state: FollowAppState) {
    val panel = state.push
    if (!panel.visible) return
    val payload = panel.payload ?: return
    val canCastToDlna = payload.isSingleTrack && panel.trackId != null
    val sendingAny = panel.sendingKey != null
    val noLinkCount = payload.items.count { it.pageUrl.isBlank() && it.bvid.isNullOrBlank() }

    FollowSheet(
        onDismiss = { state.closePushPanel() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = FollowSheetTopShape,
    ) {
        SheetColumn(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "推送到…",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "查找同一网络中的 Follow 与 DLNA 设备",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { state.closePushPanel() }) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
            }

            InfoCard(title = "推送内容") {
                Text(
                    text = panel.title,
                    style = FollowTypeEmphasized.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (panel.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = panel.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "只发送标题、艺人、专辑与来源链接，不传输音频文件。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (noLinkCount > 0) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "其中 $noLinkCount 首没有来源链接，接收方会保存为待补源条目。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (panel.scanning) {
                LoadingIndicator(
                    text = "正在查找局域网设备",
                    detail = "同时等待 Follow 设备与 DLNA 渲染器响应",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (panel.followDevices.isNotEmpty()) {
                ListSection(title = "Follow 设备") {
                    panel.followDevices.forEachIndexed { index, device ->
                        FollowDeviceItem(
                            device = device,
                            sending = panel.sendingKey == followSendKey(device),
                            sent = ("follow:${device.id}:${device.address}:${device.port}") in panel.sentKeys,
                            enabled = !sendingAny,
                            divider = index < panel.followDevices.lastIndex,
                            onClick = { state.pushToFollow(device) },
                        )
                    }
                }
            }

            if (panel.dlnaDevices.isNotEmpty()) {
                ListSection(title = "DLNA 设备") {
                    panel.dlnaDevices.forEachIndexed { index, renderer ->
                        DlnaDeviceItem(
                            renderer = renderer,
                            canCast = canCastToDlna,
                            sending = panel.sendingKey == "dlna:${renderer.id}",
                            sent = ("dlna:${renderer.id}") in panel.sentKeys,
                            enabled = !sendingAny && canCastToDlna,
                            divider = index < panel.dlnaDevices.lastIndex,
                            onClick = { state.pushToDlna(renderer) },
                        )
                    }
                }
            }

            if (!panel.scanning && panel.followDevices.isEmpty() && panel.dlnaDevices.isEmpty()) {
                InfoCard(title = "没有发现可推送的设备") {
                    Text(
                        text = "请确认对方 Follow 位于前台并已开启「允许推送歌曲/歌单到本设备」，" +
                            "DLNA 设备与手机或电脑连接在同一局域网。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FilledTonalButton(
                onClick = { state.rescanPushDevices() },
                enabled = !panel.scanning && !sendingAny,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("重新扫描")
            }
        }
    }
}

private fun followSendKey(device: LanFollowPeer): String =
    "follow:${device.id}:${device.address}:${device.port}"

@Composable
private fun FollowDeviceItem(
    device: LanFollowPeer,
    sending: Boolean,
    sent: Boolean,
    enabled: Boolean,
    divider: Boolean,
    onClick: () -> Unit,
) {
    ListSectionItem(
        title = device.name,
        detail = listOf(
            device.platform.takeIf { it.isNotBlank() } ?: "Follow 设备",
            "${device.address}:${device.port}",
        ).joinToString(" · "),
        icon = Icons.Rounded.Devices,
        divider = divider,
        trailing = {
            when {
                sending -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                sent -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "已发送",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                else -> Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        onClick = if (enabled) onClick else null,
    )
}

@Composable
private fun DlnaDeviceItem(
    renderer: DlnaRenderer,
    canCast: Boolean,
    sending: Boolean,
    sent: Boolean,
    enabled: Boolean,
    divider: Boolean,
    onClick: () -> Unit,
) {
    ListSectionItem(
        title = renderer.name,
        detail = if (canCast) {
            renderer.address
        } else {
            "${renderer.address} · 仅支持单曲投送"
        },
        icon = Icons.Rounded.Cast,
        divider = divider,
        trailing = {
            when {
                sending -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                sent -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "已投送",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                else -> Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        onClick = if (enabled) onClick else null,
    )
}
