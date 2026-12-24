package dev.follow.music.ui.state

import dev.follow.music.core.LinkPlayback
import dev.follow.music.core.LinkPlaylistSummary

/**
 * 设备管理列表中的一台设备。
 *
 * 未配对设备来自 mDNS 扫描；已配对设备额外保留在线状态、远端播放快照与对方歌单。
 * 设备离线时保留最后一次播放快照，重新上线后由轮询覆盖。
 */
data class LanLinkDeviceView(
    val id: String,
    val name: String,
    val platform: String,
    val address: String = "",
    val port: Int = 0,
    val paired: Boolean = false,
    val linkEnabled: Boolean = true,
    val online: Boolean = false,
    val playback: LinkPlayback = LinkPlayback(),
    val playlists: List<LinkPlaylistSummary> = emptyList(),
    val lastSeenMs: Long = 0L,
    val error: String? = null,
) {
    /** 可用于连接的局域网地址；地址或端口缺失时为 null。 */
    val addressLine: String?
        get() {
            if (address.isBlank() || port <= 0) return null
            return "$address:$port"
        }
}

/** 等待本机输入配对码的互联请求。 */
data class IncomingLinkRequest(
    val requestId: String,
    val fromId: String,
    val fromName: String,
    val fromPlatform: String,
    val fromPort: Int,
    val remoteAddress: String,
    val proof: String,
    val receivedAtMs: Long,
)

/** 本机发起、等待对方确认的互联请求；[code] 需要用户在对方设备上输入。 */
data class OutgoingLinkRequest(
    val requestId: String,
    val peerId: String,
    val peerName: String,
    val peerPlatform: String,
    val code: String,
    val createdAtMs: Long,
)
