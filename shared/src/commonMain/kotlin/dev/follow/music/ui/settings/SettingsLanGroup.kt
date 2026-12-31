package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import dev.follow.music.ui.components.ListSectionSubgroup
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.LINK_ERROR_UNAUTHORIZED
import dev.follow.music.ui.state.cancelOutgoingLinkRequest
import dev.follow.music.ui.state.requestLanLink
import dev.follow.music.ui.state.requestLanNetworkPermission
import dev.follow.music.ui.state.rescanLanLinkDevices
import dev.follow.music.ui.state.setLanLinkEnabled
import dev.follow.music.ui.state.setLanReceiveEnabled
import dev.follow.music.ui.state.unpairLanLink

/** 局域网互通分组的帮助说明：互联与推送共用同一套服务、广播与权限。 */
private val LanHelp = HelpContent(
    title = "局域网互通说明",
    paragraphs = listOf(
        "开启局域网互联：应用位于前台时启动局域网服务并在 mDNS 中广播本机，同时扫描同一网络中的 Follow 设备。",
        "允许推送歌曲/歌单到本设备：开启后其他 Follow 可以发现本机并发送推送；关闭后不再接收，本机发送功能仍可使用。",
        "配对流程：在设备管理中选择对方发起互联，本机生成 6 位配对码；在对方设备弹出的互联面板中输入该配对码即可建立共享密钥。",
        "互联后可以查看和控制对方播放与进度、互推歌曲与歌单、拉取对方歌单、把本机播放交给对方继续，并支持多设备群控。",
        "推送只发送标题、艺人、专辑与来源页面链接，接收方确认后写入曲库；DLNA 仅支持单曲投送，媒体流由本机代理转发。",
        "应用退到后台或关闭开关后停止服务与广播；互联密钥只保存在本机数据库，配对码 2 分钟内有效。",
    ),
)

/** 设备管理分组的帮助说明。 */
private val LanDeviceHelp = HelpContent(
    title = "设备管理说明",
    paragraphs = listOf(
        "设备列表展示当前局域网中发现的所有 Follow 设备，已配对设备即使暂未发现也会保留并显示上次已知地址。",
        "在线状态由定时轮询判断；对方退到后台或关闭应用后本机会显示为离线，重新上线后自动恢复。",
        "解除互联会删除本机保存的共享密钥，对方设备不再受信任；需要重新配对才能再次控制。",
    ),
)

/**
 * 局域网互通设置分组。
 *
 * 互联与推送共用内嵌服务、mDNS 广播与本地网络权限，因此合并为一张卡片：
 * 服务与开关统一展示监听地址与权限入口，下方设备管理列出扫描与已配对设备。
 */
@Composable
internal fun SettingsLanGroup(state: FollowAppState) {
    val linkEnabled = state.lanLinkSettings.enabled
    val receiveEnabled = state.lanPushSettings.receiveEnabled
    val status = state.lanStatus
    val permissionGranted = state.lanPermissionGranted

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        ListSection(
            title = "局域网互通",
            help = LanHelp,
            contentPadding = PaddingValues(8.dp),
        ) {
            ListSectionSubgroup(title = "服务与开关") {
                ListSectionItem(
                    title = "开启局域网互联",
                    detail = when {
                        !permissionGranted -> "需要授予本地网络访问权限才能发现和连接局域网设备"
                        !linkEnabled -> "关闭时本机不广播、不扫描，也不能被其他设备配对"
                        status.advertising && status.addressLine != null -> "正在监听 ${status.addressLine}"
                        status.error != null -> status.error
                        status.running -> "正在注册局域网服务…"
                        else -> "等待应用进入前台后启动服务"
                    },
                    icon = Icons.Rounded.Devices,
                    divider = true,
                    trailing = {
                        Switch(
                            checked = linkEnabled,
                            onCheckedChange = { state.setLanLinkEnabled(it) },
                        )
                    },
                    onClick = { state.setLanLinkEnabled(!linkEnabled) },
                )
                ListSectionItem(
                    title = "允许推送歌曲/歌单到本设备",
                    detail = when {
                        !receiveEnabled -> "关闭时其他设备无法发现本机，也不能接收推送"
                        !permissionGranted -> "需要授予本地网络访问权限才能被发现和接收推送"
                        status.advertising && status.addressLine != null -> "正在监听 ${status.addressLine}"
                        status.error != null -> status.error
                        status.running -> "正在注册局域网服务…"
                        else -> "等待应用进入前台后启动服务"
                    },
                    icon = Icons.Rounded.Devices,
                    divider = true,
                    trailing = {
                        Switch(
                            checked = receiveEnabled,
                            onCheckedChange = { state.setLanReceiveEnabled(it) },
                        )
                    },
                    onClick = { state.setLanReceiveEnabled(!receiveEnabled) },
                )
                ListSectionItem(
                    title = "本机局域网地址",
                    detail = when {
                        !permissionGranted -> "需要先授予本地网络访问权限"
                        !linkEnabled && !receiveEnabled -> "${status.deviceName} · 未开启互联与推送接收"
                        status.addressLine != null -> "${status.deviceName} · ${status.addressLine}"
                        status.error != null -> status.error
                        else -> "${status.deviceName} · 正在启动"
                    },
                    monospaceDetail = true,
                    icon = Icons.Rounded.Router,
                    divider = !permissionGranted,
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

            Spacer(Modifier.height(8.dp))

            ListSectionSubgroup(title = "设备管理") {
                val devices = state.linkDevices
                if (devices.isEmpty()) {
                    ListSectionItem(
                        title = when {
                            !permissionGranted -> "需要授予本地网络访问权限"
                            !linkEnabled -> "开启局域网互联后显示局域网中的设备"
                            state.linkScanning -> "正在扫描局域网设备…"
                            else -> "暂未发现局域网设备"
                        },
                        detail = when {
                            !permissionGranted -> "点击上方「授予本地网络访问权限」或重新打开开关"
                            linkEnabled -> "请确认双方处在同一局域网且应用在前台"
                            else -> null
                        },
                        icon = Icons.Rounded.Search,
                        divider = false,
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
                        !linkEnabled -> "需先开启局域网互联"
                        state.linkScanning -> "正在扫描 mDNS 与已配对设备"
                        else -> "立即刷新设备列表与在线状态"
                    },
                    icon = Icons.Rounded.Refresh,
                    divider = false,
                    onClick = { state.rescanLanLinkDevices() },
                )
            }
        }
    }
}
