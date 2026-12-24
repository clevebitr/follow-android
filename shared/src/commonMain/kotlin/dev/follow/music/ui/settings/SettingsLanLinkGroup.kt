package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.LINK_ERROR_UNAUTHORIZED
import dev.follow.music.ui.state.cancelOutgoingLinkRequest
import dev.follow.music.ui.state.requestLanLink
import dev.follow.music.ui.state.requestLanNetworkPermission
import dev.follow.music.ui.state.rescanLanLinkDevices
import dev.follow.music.ui.state.setLanLinkEnabled
import dev.follow.music.ui.state.unpairLanLink

/** 局域网互联分组的帮助说明。 */
private val LanLinkHelp = HelpContent(
    title = "局域网互联说明",
    paragraphs = listOf(
        "开启局域网互联：应用位于前台时启动局域网服务并在 mDNS 中广播本机，同时扫描同一网络中的 Follow 设备。",
        "配对流程：在一台设备的设备管理中选择对方并发起互联，本机生成 6 位配对码；在对方设备弹出的互联面板中输入该配对码，双方各自推导出同一个互联密钥并保存。",
        "互联密钥只保存在本机数据库，不经过网络传输；配对码 2 分钟内有效，配对失败或超时后重新发起即可。",
        "建立互联后可以查看对方的播放状态、远程控制播放与进度、推送歌曲与歌单、拉取对方歌单，也可以把本机播放交给对方继续。",
        "支持同时配对多台设备，互联面板提供全部暂停与全部继续的群控入口。",
    ),
)

/** 设备管理分组的帮助说明。 */
private val LanLinkDeviceHelp = HelpContent(
    title = "设备管理说明",
    paragraphs = listOf(
        "设备列表展示当前局域网中发现的所有 Follow 设备，已配对设备即使暂未发现也会保留并显示上次已知地址。",
        "在线状态由定时轮询判断；对方退到后台或关闭应用后本机会显示为离线，重新上线后自动恢复。",
        "解除互联会删除本机保存的共享密钥，对方设备不再受信任；需要重新配对才能再次控制。",
    ),
)

/**
 * 局域网互联设置分组。
 *
 * 上半部分控制互联开关并展示本机监听地址；下半部分是设备管理，
 * 列出扫描到的全部局域网设备与已配对设备，并提供发起互联与解除互联入口。
 */
@Composable
internal fun SettingsLanLinkGroup(state: FollowAppState) {
    val enabled = state.lanLinkSettings.enabled
    val status = state.lanStatus
    val permissionGranted = state.lanPermissionGranted
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        ListSection(title = "局域网互联", help = LanLinkHelp) {
            ListSectionItem(
                title = "开启局域网互联",
                detail = when {
                    !permissionGranted -> "需要授予本地网络访问权限才能发现和连接局域网设备"
                    !enabled -> "关闭时本机不广播、不扫描，也不能被其他设备配对"
                    status.advertising && status.addressLine != null -> "正在监听 ${status.addressLine}"
                    status.error != null -> status.error
                    status.running -> "正在注册局域网服务…"
                    else -> "等待应用进入前台后启动服务"
                },
                icon = Icons.Rounded.Devices,
                divider = true,
                trailing = {
                    Switch(
                        checked = enabled,
                        onCheckedChange = { state.setLanLinkEnabled(it) },
                    )
                },
                onClick = { state.setLanLinkEnabled(!enabled) },
            )
            ListSectionItem(
                title = "本机互联地址",
                detail = when {
                    !permissionGranted -> "需要先授予本地网络访问权限"
                    !enabled -> "${status.deviceName} · 未开启互联"
                    status.addressLine != null -> "${status.deviceName} · ${status.addressLine}"
                    else -> "${status.deviceName} · 正在启动"
                },
                monospaceDetail = true,
                icon = Icons.Rounded.Router,
            )
            if (!permissionGranted) {
                ListSectionItem(
                    title = "授予本地网络访问权限",
                    detail = "Android 17 起搜索局域网设备与连接对端端口需要该权限",
                    icon = Icons.Rounded.Lock,
                    divider = false,
                    onClick = { state.requestLanNetworkPermission() },
                )
            }
        }

        ListSection(title = "设备管理", help = LanLinkDeviceHelp) {
            val devices = state.linkDevices
            if (devices.isEmpty()) {
                ListSectionItem(
                    title = when {
                        !permissionGranted -> "需要授予本地网络访问权限"
                        !enabled -> "开启局域网互联后显示局域网中的设备"
                        state.linkScanning -> "正在扫描局域网设备…"
                        else -> "暂未发现局域网设备"
                    },
                    detail = when {
                        !permissionGranted -> "点击上方「授予本地网络访问权限」或重新打开开关"
                        enabled -> "请确认双方处在同一局域网且应用在前台"
                        else -> null
                    },
                    icon = Icons.Rounded.Search,
                    divider = devices.isNotEmpty(),
                )
            } else {
                devices.forEachIndexed { index, device ->
                    val outgoing = state.outgoingLinkRequest?.takeIf { it.peerId == device.id }
                    val incoming = state.incomingLinkRequests.any { it.fromId == device.id }
                    val statusText = when {
                        device.paired && device.online -> "已互联 · 在线"
                        device.paired && device.error == LINK_ERROR_UNAUTHORIZED -> "已互联 · 需重新配对"
                        device.paired -> "已互联 · 离线"
                        outgoing != null -> "等待对方输入配对码"
                        incoming -> "等待本机输入配对码"
                        !device.linkEnabled -> "未开启互联"
                        else -> "可互联"
                    }
                    ListSectionItem(
                        title = device.name,
                        detail = buildString {
                            append(device.platform.ifBlank { "未知平台" })
                            device.addressLine?.let { append(" · ").append(it) }
                            append(" · ").append(statusText)
                        },
                        icon = if (device.paired) Icons.Rounded.Link else Icons.Rounded.Devices,
                        divider = index != devices.lastIndex,
                        trailing = {
                            when {
                                device.paired -> TextButton(onClick = { state.unpairLanLink(device.id) }) {
                                    Text("解除")
                                }
                                outgoing != null -> TextButton(onClick = { state.cancelOutgoingLinkRequest() }) {
                                    Text("取消")
                                }
                                incoming -> Text(
                                    text = "待确认",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                device.linkEnabled -> TextButton(
                                    onClick = { state.requestLanLink(device.id) },
                                    enabled = state.outgoingLinkRequest == null,
                                ) { Text("互联") }
                                else -> Text(
                                    text = "未开启",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                }
            }
            ListSectionItem(
                title = "重新扫描",
                detail = when {
                    !permissionGranted -> "需先授予本地网络访问权限"
                    !enabled -> "需先开启局域网互联"
                    state.linkScanning -> "正在扫描 mDNS 与已配对设备"
                    else -> "立即刷新设备列表与在线状态"
                },
                icon = Icons.Rounded.Refresh,
                divider = false,
                onClick = { state.rescanLanLinkDevices() },
            )
        }
        Spacer(Modifier.height(0.dp))
    }
}
