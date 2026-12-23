package dev.follow.music.ui.state

import dev.follow.music.core.LanPushPayload
import dev.follow.music.lan.DlnaRenderer
import dev.follow.music.lan.LanFollowPeer

/**
 * 推送面板状态。
 *
 * [payload] 是打开面板时固化的推送内容，扫描与发送期间不随曲库变化；
 * [trackId] 仅在单曲推送时非空，供 DLNA 投送解析可播放源使用。
 */
data class PushPanelState(
    val visible: Boolean = false,
    val payload: LanPushPayload? = null,
    val trackId: String? = null,
    val title: String = "",
    val subtitle: String = "",
    val followDevices: List<LanFollowPeer> = emptyList(),
    val dlnaDevices: List<DlnaRenderer> = emptyList(),
    val scanning: Boolean = false,
    val scanFinished: Boolean = false,
    val sendingKey: String? = null,
    val sentKeys: Set<String> = emptySet(),
    val scanFailure: String? = null,
)

/** 等待用户确认的局域网推送。 */
data class IncomingLanPush(
    val id: String,
    val payload: LanPushPayload,
    val senderAddress: String,
)

/** 局域网服务运行状态，供设置页与错误提示查询。 */
data class LanHostStatus(
    val running: Boolean = false,
    val advertising: Boolean = false,
    val port: Int? = null,
    val deviceName: String = "",
    val localAddress: String? = null,
    val error: String? = null,
) {
    /** 本机可供其他设备访问的推送地址；未运行时为 null。 */
    val addressLine: String?
        get() {
            val address = localAddress?.takeIf { it.isNotBlank() } ?: return null
            val activePort = port?.takeIf { running } ?: return null
            return "$address:$activePort"
        }
}
