package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 局域网互联协议版本；接收端遇到更高版本时拒绝执行。 */
const val LAN_LINK_PROTOCOL_VERSION = 1

/** 互联请求的签名头名称，取值格式为 `v1:<设备标识>:<毫秒时间戳>:<签名>`。 */
const val LAN_LINK_AUTH_HEADER = "x-follow-link-auth"

/** 互联接口请求体上限，与推送接口一致。 */
const val LAN_LINK_MAX_BODY_BYTES = 1024 * 1024

/** mDNS TXT 记录中表示已开启互联的属性键。 */
const val LAN_LINK_PROPERTY_ENABLED = "link"

/** 配对码位数。 */
const val LAN_LINK_PIN_LENGTH = 6

/** 配对请求的有效期。 */
const val LAN_LINK_PAIR_TIMEOUT_MS = 120_000L

/** 请求签名允许的时间偏差。 */
const val LAN_LINK_AUTH_TOLERANCE_MS = 300_000L

/** 配对请求路径。 */
const val LAN_LINK_PATH_PAIR_REQUEST = "/follow/link/pair/request"
const val LAN_LINK_PATH_PAIR_ACCEPT = "/follow/link/pair/accept"
const val LAN_LINK_PATH_STATE = "/follow/link/state"
const val LAN_LINK_PATH_COMMAND = "/follow/link/command"
const val LAN_LINK_PATH_PUSH = "/follow/link/push"
const val LAN_LINK_PATH_PLAYLIST = "/follow/link/playlist"

private const val AUTH_VERSION = "v1"
private const val MAX_DEVICE_TEXT_CHARS = 120
private const val MAX_ID_CHARS = 160

/** 远端控制指令类型；使用字符串常量传输，便于旧版本忽略未知指令。 */
object LinkCommandType {
    const val TOGGLE = "toggle"
    const val PLAY = "play"
    const val PAUSE = "pause"
    const val NEXT = "next"
    const val PREVIOUS = "previous"
    const val SEEK = "seek"
    const val CYCLE_REPEAT = "cycle_repeat"
    const val PLAY_PLAYLIST = "play_playlist"
    const val PLAY_TRACK = "play_track"
    const val HANDOFF = "handoff"

    val all: Set<String> = setOf(
        TOGGLE, PLAY, PAUSE, NEXT, PREVIOUS, SEEK, CYCLE_REPEAT,
        PLAY_PLAYLIST, PLAY_TRACK, HANDOFF,
    )
}

/** 发起方发出的配对联接请求，[proof] 由配对码与双方设备标识推导。 */
@Serializable
data class LinkPairRequest(
    val version: Int = LAN_LINK_PROTOCOL_VERSION,
    val requestId: String,
    val fromId: String,
    val fromName: String = "",
    val fromPlatform: String = "",
    val fromPort: Int = 0,
    val proof: String,
)

/** 接收方确认配对后回传给发起方的应答，[proof] 证明接收方输入了正确的配对码。 */
@Serializable
data class LinkPairAccept(
    val version: Int = LAN_LINK_PROTOCOL_VERSION,
    val requestId: String,
    val fromId: String,
    val fromName: String = "",
    val fromPlatform: String = "",
    val fromPort: Int = 0,
    val proof: String,
)

/** 设备当前播放状态，供互联面板展示与远程进度控制使用。 */
@Serializable
data class LinkPlayback(
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val coverUrl: String? = null,
    val pageUrl: String = "",
    val bvid: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queueCount: Int = 0,
    val repeatMode: String = "",
) {
    val hasTrack: Boolean get() = title.isNotBlank()
}

/**
 * 互联设备共享的一张歌单摘要。
 *
 * 状态轮询只返回编号、名称与曲目数；用户拉取歌单时再单独请求完整曲目元数据，
 * 避免每次轮询都传输大量曲目条目。
 */
@Serializable
data class LinkPlaylistSummary(
    val id: String,
    val name: String,
    val description: String = "",
    val trackCount: Int = 0,
    val tracks: List<LanPushTrack> = emptyList(),
)

/** 按歌单编号拉取对方歌单完整元数据的请求。 */
@Serializable
data class LinkPlaylistRequest(
    val version: Int = LAN_LINK_PROTOCOL_VERSION,
    val playlistId: String,
)

/** 返回一张歌单的完整曲目元数据。 */
@Serializable
data class LinkPlaylistResponse(
    val version: Int = LAN_LINK_PROTOCOL_VERSION,
    val playlist: LinkPlaylistSummary,
)

/** 响应 `/follow/link/state` 的设备状态快照。 */
@Serializable
data class LinkStateResponse(
    val version: Int = LAN_LINK_PROTOCOL_VERSION,
    val deviceId: String = "",
    val deviceName: String = "",
    val platform: String = "",
    val playback: LinkPlayback = LinkPlayback(),
    val playlists: List<LinkPlaylistSummary> = emptyList(),
    val updatedAtMs: Long = 0L,
)

/** 发送给已配对设备的远程控制指令。 */
@Serializable
data class LinkCommand(
    val version: Int = LAN_LINK_PROTOCOL_VERSION,
    val type: String,
    val positionMs: Long = 0L,
    val playlistId: String = "",
    val trackId: String = "",
    val handoff: LinkPlayback? = null,
)

/** 已配对设备之间直接推送歌单或曲目的信封，内部复用推送载荷。 */
@Serializable
data class LinkPushEnvelope(
    val version: Int = LAN_LINK_PROTOCOL_VERSION,
    val payload: LanPushPayload,
)

// 密钥由配对码与请求编号推导，双方各自计算而不是在网络上传输
// agents see: .agents/memories/codes/core-LanLink.md#配对证明与密钥推导
/** 配对请求证明：由配对码与双方设备标识推导，不在网络上传输配对码。 */
fun linkPairProof(requestId: String, code: String, requesterId: String, responderId: String): String =
    linkSha256Hex("follow-pair|$requestId|$code|$requesterId|$responderId")

/** 配对确认证明，使用不同前缀避免与请求证明互相替换。 */
fun linkPairAcceptProof(requestId: String, code: String, requesterId: String, responderId: String): String =
    linkSha256Hex("follow-pair-accept|$requestId|$code|$requesterId|$responderId")

/** 由配对码推导互联密钥；双方推导出同一密钥，密钥本身不经过网络传输。 */
fun linkKeyFor(requestId: String, code: String, requesterId: String, responderId: String): String =
    linkSha256Hex("follow-link-key|$requestId|$code|$requesterId|$responderId")

/** 计算一次互联请求的签名。 */
fun signLinkRequest(
    keyHex: String,
    method: String,
    path: String,
    timestampMs: Long,
    body: String,
): String = linkHmacSha256Hex(keyHex, "${method.uppercase()}\n$path\n$timestampMs\n$body")

/** 构造请求头值，供发送方附加到互联接口请求上。 */
fun linkAuthHeaderValue(
    deviceId: String,
    keyHex: String,
    method: String,
    path: String,
    timestampMs: Long,
    body: String,
): String {
    val signature = signLinkRequest(keyHex, method, path, timestampMs, body)
    return "$AUTH_VERSION:$deviceId:$timestampMs:$signature"
}

/** 解析出的请求签名信息。 */
data class ParsedLinkAuth(
    val deviceId: String,
    val timestampMs: Long,
    val signature: String,
)

/** 解析签名头；格式不符时返回 null。 */
fun parseLinkAuthHeader(value: String?): ParsedLinkAuth? {
    val parts = value?.trim()?.split(':') ?: return null
    if (parts.size != 4 || parts[0] != AUTH_VERSION) return null
    val deviceId = parts[1].trim()
    if (deviceId.isEmpty() || deviceId.length > MAX_ID_CHARS) return null
    val timestamp = parts[2].toLongOrNull() ?: return null
    val signature = parts[3].trim()
    if (signature.length != 64) return null
    return ParsedLinkAuth(deviceId, timestamp, signature)
}

// 签名覆盖方法、路径、时间戳与正文，时间偏差超限即拒绝
// agents see: .agents/memories/codes/core-LanLink.md#请求签名与重放窗口
/**
 * 校验请求签名并在通过时返回调用方信息。
 *
 * 时间戳偏差超过容差或签名不一致时返回 null，由调用方以 401 响应。
 */
fun verifyLinkAuth(
    keyHex: String,
    method: String,
    path: String,
    headerValue: String?,
    body: String,
    nowMs: Long,
    toleranceMs: Long = LAN_LINK_AUTH_TOLERANCE_MS,
): ParsedLinkAuth? {
    val parsed = parseLinkAuthHeader(headerValue) ?: return null
    val delta = nowMs - parsed.timestampMs
    if (delta > toleranceMs || delta < -toleranceMs) return null
    val expected = signLinkRequest(keyHex, method, path, parsed.timestampMs, body)
    if (!linkConstantTimeEquals(expected, parsed.signature)) return null
    return parsed
}

/** 长度固定的字符串比较，避免按字符提前返回泄露摘要前缀。 */
fun linkConstantTimeEquals(a: String, b: String): Boolean {
    if (a.length != b.length) return false
    var diff = 0
    for (index in a.indices) {
        diff = diff or (a[index].code xor b[index].code)
    }
    return diff == 0
}

fun encodeLinkPairRequest(value: LinkPairRequest): String =
    LanPushJson.encodeToString(LinkPairRequest.serializer(), value)

fun decodeLinkPairRequest(text: String): LinkPairRequest? {
    val value = runCatching { LanPushJson.decodeFromString(LinkPairRequest.serializer(), text) }.getOrNull()
        ?: return null
    if (!value.isWellFormed()) return null
    return value
}

private fun LinkPairRequest.isWellFormed(): Boolean =
    version in 1..LAN_LINK_PROTOCOL_VERSION &&
        requestId.length in 1..MAX_ID_CHARS &&
        fromId.length in 1..MAX_ID_CHARS &&
        fromName.length <= MAX_DEVICE_TEXT_CHARS &&
        fromPlatform.length <= MAX_DEVICE_TEXT_CHARS &&
        fromPort in 0..65535 &&
        proof.length == 64

fun encodeLinkPairAccept(value: LinkPairAccept): String =
    LanPushJson.encodeToString(LinkPairAccept.serializer(), value)

fun decodeLinkPairAccept(text: String): LinkPairAccept? {
    val value = runCatching { LanPushJson.decodeFromString(LinkPairAccept.serializer(), text) }.getOrNull()
        ?: return null
    if (
        value.version !in 1..LAN_LINK_PROTOCOL_VERSION ||
        value.requestId.length !in 1..MAX_ID_CHARS ||
        value.fromId.length !in 1..MAX_ID_CHARS ||
        value.fromName.length > MAX_DEVICE_TEXT_CHARS ||
        value.fromPlatform.length > MAX_DEVICE_TEXT_CHARS ||
        value.fromPort !in 0..65535 ||
        value.proof.length != 64
    ) {
        return null
    }
    return value
}

fun encodeLinkStateResponse(value: LinkStateResponse): String =
    LanPushJson.encodeToString(LinkStateResponse.serializer(), value)

fun decodeLinkStateResponse(text: String): LinkStateResponse? {
    val value = runCatching { LanPushJson.decodeFromString(LinkStateResponse.serializer(), text) }.getOrNull()
        ?: return null
    if (value.version !in 1..LAN_LINK_PROTOCOL_VERSION) return null
    return value
}

fun encodeLinkCommand(value: LinkCommand): String =
    LanPushJson.encodeToString(LinkCommand.serializer(), value)

fun decodeLinkCommand(text: String): LinkCommand? {
    val value = runCatching { LanPushJson.decodeFromString(LinkCommand.serializer(), text) }.getOrNull()
        ?: return null
    if (value.version !in 1..LAN_LINK_PROTOCOL_VERSION) return null
    if (value.type !in LinkCommandType.all) return null
    return value
}

fun encodeLinkPushEnvelope(value: LinkPushEnvelope): String =
    LanPushJson.encodeToString(LinkPushEnvelope.serializer(), value)

fun decodeLinkPushEnvelope(text: String): LinkPushEnvelope? {
    val value = runCatching { LanPushJson.decodeFromString(LinkPushEnvelope.serializer(), text) }.getOrNull()
        ?: return null
    if (value.version !in 1..LAN_LINK_PROTOCOL_VERSION) return null
    return value
}

fun encodeLinkPlaylistRequest(value: LinkPlaylistRequest): String =
    LanPushJson.encodeToString(LinkPlaylistRequest.serializer(), value)

fun decodeLinkPlaylistRequest(text: String): LinkPlaylistRequest? {
    val value = runCatching { LanPushJson.decodeFromString(LinkPlaylistRequest.serializer(), text) }.getOrNull()
        ?: return null
    if (value.version !in 1..LAN_LINK_PROTOCOL_VERSION) return null
    if (value.playlistId.isBlank() || value.playlistId.length > MAX_ID_CHARS) return null
    return value
}

fun encodeLinkPlaylistResponse(value: LinkPlaylistResponse): String =
    LanPushJson.encodeToString(LinkPlaylistResponse.serializer(), value)

fun decodeLinkPlaylistResponse(text: String): LinkPlaylistResponse? {
    val value = runCatching { LanPushJson.decodeFromString(LinkPlaylistResponse.serializer(), text) }.getOrNull()
        ?: return null
    if (value.version !in 1..LAN_LINK_PROTOCOL_VERSION) return null
    return value
}

/**
 * 把本机歌单转换为互联状态中的歌单摘要。
 *
 * 只携带元数据与来源链接，不传音频地址；单张歌单限制曲目数，避免状态响应过大。
 */
fun linkPlaylistSummaries(
    playlists: List<Playlist>,
    tracksById: Map<String, Track>,
    maxPlaylists: Int = 100,
    maxTracksPerPlaylist: Int = 500,
    includeTracks: Boolean = true,
): List<LinkPlaylistSummary> = playlists.take(maxPlaylists).map { playlist ->
    if (!includeTracks) {
        val count = playlist.trackIds.count { tracksById.containsKey(it) }
        return@map LinkPlaylistSummary(
            id = playlist.id,
            name = playlist.name,
            description = playlist.description,
            trackCount = count,
        )
    }
    val mapped = playlist.trackIds.asSequence()
        .mapNotNull { id -> tracksById[id] }
        .map { track ->
            LanPushTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                pageUrl = track.pageUrl,
                bvid = track.bvid,
            )
        }
        .toList()
    LinkPlaylistSummary(
        id = playlist.id,
        name = playlist.name,
        description = playlist.description,
        trackCount = mapped.size,
        tracks = mapped.take(maxTracksPerPlaylist),
    )
}
