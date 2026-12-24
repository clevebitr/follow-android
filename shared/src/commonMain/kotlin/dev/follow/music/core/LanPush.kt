package dev.follow.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 局域网设备类型对应的 mDNS 服务类型。 */
const val LAN_PUSH_SERVICE_TYPE = "_follow._tcp.local."

/** 局域网推送协议版本；接收端遇到更高版本或字段非法时拒绝。 */
const val LAN_PUSH_PROTOCOL_VERSION = 1

/** mDNS 服务 TXT 记录中的协议版本键。 */
const val LAN_PUSH_PROPERTY_PROTOCOL = "proto"

/** 单次推送允许携带的最大曲目数。 */
const val LAN_PUSH_MAX_TRACKS = 500

/** 单次推送请求体允许的最大字节数。 */
const val LAN_PUSH_MAX_BODY_BYTES = 1024 * 1024

private const val MAX_TITLE_CHARS = 300
private const val MAX_ARTIST_CHARS = 300
private const val MAX_ALBUM_CHARS = 300
private const val MAX_PLAYLIST_NAME_CHARS = 120
private const val MAX_PLAYLIST_DESCRIPTION_CHARS = 1000
private const val MAX_URL_CHARS = 2048

/**
 * 推送载荷中的单首曲目。
 *
 * 只携带展示用元数据与来源页面链接：接收端拿到链接后可自行解析音轨，
 * 音频直链带时效且绑定来源页，不进入载荷。
 */
@Serializable
data class LanPushTrack(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val pageUrl: String = "",
    val bvid: String? = null,
)

/** 推送载荷中的歌单：名称、简介与按顺序排列的曲目条目。 */
@Serializable
data class LanPushPlaylist(
    val name: String,
    val description: String = "",
    val tracks: List<LanPushTrack> = emptyList(),
)

/**
 * 局域网推送请求体。
 *
 * [playlist] 非空表示推送一张歌单并忽略顶层 [tracks]；为空时 [tracks] 表示选中的若干首曲目。
 * 字段含义变化时递增 [LAN_PUSH_PROTOCOL_VERSION]，旧版本接收端会拒绝导入。
 */
// 载荷只传来源链接，接收端自行解析
// agents see: .agents/memories/codes/core-LanPush.md#协议与导入规则
@Serializable
data class LanPushPayload(
    val version: Int = LAN_PUSH_PROTOCOL_VERSION,
    val senderName: String = "",
    val tracks: List<LanPushTrack> = emptyList(),
    val playlist: LanPushPlaylist? = null,
) {
    /** 载荷实际携带的曲目：歌单推送取歌单内条目，否则取顶层选择。 */
    val items: List<LanPushTrack>
        get() = playlist?.tracks ?: tracks

    /** 是否只有一首曲目且不是歌单推送；DLNA 投送只接受这一种形态。 */
    val isSingleTrack: Boolean
        get() = playlist == null && tracks.size == 1
}

/** 局域网 Follow 设备在 `/follow/info` 与 mDNS TXT 中暴露的信息。 */
@Serializable
data class FollowLanDeviceInfo(
    val id: String,
    val name: String,
    val platform: String,
    val protocolVersion: Int = LAN_PUSH_PROTOCOL_VERSION,
    /** 本机是否已开启局域网互联；仅用于设备列表提示，不改变推送接收开关。 */
    val linkEnabled: Boolean = false,
)

/** 推送载荷的编解码配置：忽略未知字段，便于后续版本增加可选字段。 */
internal val LanPushJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    // 默认值字段也要显式写出，避免 version 等协议字段在跨端传输时被省略。
    encodeDefaults = true
}

/** 把选中的本地曲库条目转换为推送载荷。 */
fun lanPushPayloadOf(
    tracks: List<Track>,
    senderName: String,
): LanPushPayload = LanPushPayload(
    version = LAN_PUSH_PROTOCOL_VERSION,
    senderName = senderName.trim(),
    tracks = tracks.map { track ->
        LanPushTrack(
            title = track.title,
            artist = track.artist,
            album = track.album,
            pageUrl = track.pageUrl,
            bvid = track.bvid,
        )
    },
)

/** 把一张歌单转换为推送载荷；曲库中不存在的条目跳过。 */
fun lanPushPayloadOfPlaylist(
    playlist: Playlist,
    tracksById: Map<String, Track>,
    senderName: String,
): LanPushPayload = LanPushPayload(
    version = LAN_PUSH_PROTOCOL_VERSION,
    senderName = senderName.trim(),
    playlist = LanPushPlaylist(
        name = playlist.name,
        description = playlist.description,
        tracks = playlist.trackIds.mapNotNull { id ->
            val track = tracksById[id] ?: return@mapNotNull null
            LanPushTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                pageUrl = track.pageUrl,
                bvid = track.bvid,
            )
        },
    ),
)

fun encodeLanPushPayload(payload: LanPushPayload): String =
    LanPushJson.encodeToString(LanPushPayload.serializer(), payload)

/**
 * 解析并校验推送载荷。
 *
 * 格式错误、版本高于当前支持、没有可导入曲目或超出数量/长度限制时返回 null，
 * 由调用方以 400 响应；不在解析阶段修改用户数据。
 */
fun decodeLanPushPayload(text: String): LanPushPayload? {
    val payload = runCatching {
        LanPushJson.decodeFromString(LanPushPayload.serializer(), text)
    }.getOrNull() ?: return null
    if (payload.version > LAN_PUSH_PROTOCOL_VERSION || payload.version <= 0) return null
    if (!payload.hasValidShape()) return null
    return payload
}

fun encodeFollowLanDeviceInfo(info: FollowLanDeviceInfo): String =
    LanPushJson.encodeToString(FollowLanDeviceInfo.serializer(), info)

fun decodeFollowLanDeviceInfo(text: String): FollowLanDeviceInfo? =
    runCatching { LanPushJson.decodeFromString(FollowLanDeviceInfo.serializer(), text) }.getOrNull()

private fun LanPushPayload.hasValidShape(): Boolean {
    val list = items
    if (list.isEmpty() || list.size > LAN_PUSH_MAX_TRACKS) return false
    if (senderName.length > MAX_TITLE_CHARS) return false
    val playlist = playlist
    if (playlist != null) {
        if (playlist.name.length > MAX_PLAYLIST_NAME_CHARS) return false
        if (playlist.description.length > MAX_PLAYLIST_DESCRIPTION_CHARS) return false
    }
    return list.all { entry ->
        entry.title.length <= MAX_TITLE_CHARS &&
            entry.artist.length <= MAX_ARTIST_CHARS &&
            entry.album.length <= MAX_ALBUM_CHARS &&
            entry.pageUrl.length <= MAX_URL_CHARS &&
            (entry.bvid?.length ?: 0) <= MAX_TITLE_CHARS
    }
}

/** 接收推送后写入曲库的结果：新增曲目、新增歌单与命中已有曲库的数量。 */
data class LanPushApplyResult(
    val newTracks: List<Track>,
    val newPlaylists: List<Playlist>,
    val reusedExistingCount: Int,
    val pendingTrackCount: Int,
)

/**
 * 把推送载荷合并进本机曲库。
 *
 * 单曲或多选曲目直接补充进曲库，已有曲目按来源链接或标题与作者复用而不重复添加；
 * 歌单推送新建一张歌单并保留原顺序，能匹配本机曲库的条目直接引用已有 id。
 * 没有来源链接的条目仍写入曲库并标记 [Track.pendingSource]，在歌单中提示用户自行准备音频。
 * 纯函数只返回增量，持久化由状态中枢完成。
 */
fun applyLanPushToLibrary(
    payload: LanPushPayload,
    existingTracks: List<Track>,
    existingPlaylists: List<Playlist>,
    nowMs: Long,
    idSeed: String,
): LanPushApplyResult {
    val workingTracks = existingTracks.toMutableList()
    val addedTracks = mutableListOf<Track>()
    val usedIds = existingTracks.mapTo(mutableSetOf()) { it.id }
    val playlist = payload.playlist
    val reusedIds = mutableListOf<String>()
    var reusedExisting = 0
    var pendingCount = 0

    fun uniqueId(preferred: String?): String {
        val base = preferred?.takeIf { it.isNotBlank() } ?: "lan-$idSeed"
        if (usedIds.add(base)) return base
        var index = 1
        while (true) {
            val candidate = "$base-$index"
            if (usedIds.add(candidate)) return candidate
            index++
        }
    }

    payload.items.forEach { raw ->
        val title = raw.title.trim()
        if (title.isEmpty()) return@forEach
        val artist = raw.artist.trim()
        val album = raw.album.trim()
        val pageUrl = raw.pageUrl.trim()
        val bvid = raw.bvid?.trim()?.takeIf { it.isNotEmpty() }
        val match = findLanPushMatch(workingTracks, title, artist, pageUrl, bvid)
        if (match != null) {
            reusedExisting++
            reusedIds += match.id
            return@forEach
        }

        val resolvedPageUrl = pageUrl.ifBlank { bvid?.let { "https://www.bilibili.com/video/$it" }.orEmpty() }
        val pending = resolvedPageUrl.isBlank() && bvid == null
        if (pending) pendingCount++
        val track = Track(
            id = uniqueId(bvid),
            bvid = bvid,
            pageUrl = resolvedPageUrl,
            title = title,
            artist = artist,
            album = album,
            addedAtMs = nowMs,
            metadataSource = "局域网推送",
            pendingSource = pending,
        ).withParsedArtists()
        workingTracks += track
        addedTracks += track
        reusedIds += track.id
    }

    val newPlaylists = if (playlist != null && reusedIds.isNotEmpty()) {
        val usedPlaylistIds = existingPlaylists.mapTo(mutableSetOf()) { it.id }
        var playlistId = "lan-pl-$idSeed"
        var suffix = 1
        while (!usedPlaylistIds.add(playlistId)) {
            playlistId = "lan-pl-$idSeed-$suffix"
            suffix++
        }
        listOf(
            Playlist(
                id = playlistId,
                name = playlist.name.trim().ifEmpty { "推送的歌单" },
                description = playlist.description.trim(),
                trackIds = reusedIds.distinct(),
                createdAtMs = nowMs,
            ),
        )
    } else {
        emptyList()
    }

    return LanPushApplyResult(
        newTracks = addedTracks,
        newPlaylists = newPlaylists,
        reusedExistingCount = reusedExisting,
        pendingTrackCount = pendingCount,
    )
}

private fun findLanPushMatch(
    tracks: List<Track>,
    title: String,
    artist: String,
    pageUrl: String,
    bvid: String?,
): Track? {
    if (bvid != null) {
        tracks.firstOrNull { it.bvid == bvid }?.let { return it }
    }
    if (pageUrl.isNotEmpty()) {
        tracks.firstOrNull { it.pageUrl == pageUrl }?.let { return it }
    }
    val normalizedTitle = normalizeMatchText(title)
    if (normalizedTitle.isEmpty()) return null
    val normalizedArtist = normalizeMatchText(artist)
    return tracks.playableOnly().firstOrNull { track ->
        normalizeMatchText(track.title) == normalizedTitle &&
            (normalizedArtist.isEmpty() || track.artists.any { nameMatches(it, normalizedArtist) })
    }
}
