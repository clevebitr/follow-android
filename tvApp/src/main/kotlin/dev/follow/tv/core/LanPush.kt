package dev.follow.tv.core

import org.json.JSONArray
import org.json.JSONObject

const val LAN_PUSH_SERVICE_TYPE = "_follow._tcp.local."
const val LAN_PUSH_PROTOCOL_VERSION = 1
const val LAN_PUSH_PROPERTY_PROTOCOL = "proto"
const val LAN_PUSH_MAX_TRACKS = 500
const val LAN_PUSH_MAX_BODY_BYTES = 1024 * 1024

private const val MAX_TEXT_CHARS = 300
private const val MAX_PLAYLIST_NAME_CHARS = 120
private const val MAX_PLAYLIST_DESCRIPTION_CHARS = 1000
private const val MAX_URL_CHARS = 2048

/** 推送载荷中的单首曲目。 */
data class LanPushTrack(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val pageUrl: String = "",
    val bvid: String? = null,
)

/** 推送载荷中的歌单。 */
data class LanPushPlaylist(
    val name: String,
    val description: String = "",
    val tracks: List<LanPushTrack> = emptyList(),
)

/** 局域网推送请求体，字段与手机/桌面端完全一致。 */
data class LanPushPayload(
    val version: Int = LAN_PUSH_PROTOCOL_VERSION,
    val senderName: String = "",
    val tracks: List<LanPushTrack> = emptyList(),
    val playlist: LanPushPlaylist? = null,
) {
    val items: List<LanPushTrack> get() = playlist?.tracks ?: tracks
    val isSingleTrack: Boolean get() = playlist == null && tracks.size == 1
}

data class LanPushApplyResult(
    val newTracks: List<TvTrack>,
    val newPlaylists: List<TvPlaylist>,
    val reusedExistingCount: Int,
    val pendingTrackCount: Int,
)

fun encodeLanPushPayload(payload: LanPushPayload): String = JSONObject().apply {
    put("version", payload.version)
    put("senderName", payload.senderName)
    put("tracks", JSONArray().apply { payload.tracks.forEach { put(it.toJson()) } })
    payload.playlist?.let { playlist ->
        put("playlist", JSONObject().apply {
            put("name", playlist.name)
            put("description", playlist.description)
            put("tracks", JSONArray().apply { playlist.tracks.forEach { put(it.toJson()) } })
        })
    }
}.toString()

private fun LanPushTrack.toJson(): JSONObject = JSONObject().apply {
    put("title", title)
    put("artist", artist)
    put("album", album)
    put("pageUrl", pageUrl)
    bvid?.let { put("bvid", it) }
}

/** 解析并校验推送载荷；与手机端使用相同的版本、数量与字段长度限制。 */
fun decodeLanPushPayload(text: String): LanPushPayload? {
    val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
    // 手机/桌面端默认序列化会省略与默认值相同的字段，缺少 version 时按当前协议版本处理。
    val version = if (root.has("version")) root.optInt("version", -1) else LAN_PUSH_PROTOCOL_VERSION
    if (version <= 0 || version > LAN_PUSH_PROTOCOL_VERSION) return null
    val senderName = root.stringOrEmpty("senderName")
    val tracks = root.optJSONArray("tracks").trackList()
    val playlistJson = root.optJSONObject("playlist")
    val playlist = playlistJson?.let { obj ->
        LanPushPlaylist(
            name = obj.stringOrEmpty("name"),
            description = obj.stringOrEmpty("description"),
            tracks = obj.optJSONArray("tracks").trackList(),
        )
    }
    val payload = LanPushPayload(version = version, senderName = senderName, tracks = tracks, playlist = playlist)
    if (!payload.hasValidShape()) return null
    return payload
}

private fun JSONArray?.trackList(): List<LanPushTrack> {
    if (this == null) return emptyList()
    val result = mutableListOf<LanPushTrack>()
    for (index in 0 until length()) {
        val obj = optJSONObject(index) ?: continue
        val bvid = if (obj.has("bvid") && !obj.isNull("bvid")) obj.optString("bvid", "") else null
        result += LanPushTrack(
            title = obj.stringOrEmpty("title"),
            artist = obj.stringOrEmpty("artist"),
            album = obj.stringOrEmpty("album"),
            pageUrl = obj.stringOrEmpty("pageUrl"),
            bvid = bvid,
        )
    }
    return result
}

private fun JSONObject.stringOrEmpty(key: String): String =
    if (has(key) && !isNull(key)) optString(key, "") else ""

private fun LanPushPayload.hasValidShape(): Boolean {
    val list = items
    if (list.isEmpty() || list.size > LAN_PUSH_MAX_TRACKS) return false
    if (senderName.length > MAX_TEXT_CHARS) return false
    playlist?.let {
        if (it.name.length > MAX_PLAYLIST_NAME_CHARS) return false
        if (it.description.length > MAX_PLAYLIST_DESCRIPTION_CHARS) return false
    }
    return list.all { entry ->
        entry.title.length <= MAX_TEXT_CHARS &&
            entry.artist.length <= MAX_TEXT_CHARS &&
            entry.album.length <= MAX_TEXT_CHARS &&
            entry.pageUrl.length <= MAX_URL_CHARS &&
            (entry.bvid?.length ?: 0) <= MAX_TEXT_CHARS
    }
}

fun encodeFollowDeviceInfo(info: FollowDeviceInfo): String = JSONObject().apply {
    put("id", info.id)
    put("name", info.name)
    put("platform", info.platform)
    put("protocolVersion", info.protocolVersion)
}.toString()

/**
 * 合并收到的推送内容。
 *
 * 规则与手机端一致：优先按 bvid 或来源页匹配已有曲目，其次按归一化标题与艺人；
 * 歌单推送新建歌单并保留顺序，没有来源链接的条目保存为待补源占位。
 */
fun applyLanPushToLibrary(
    payload: LanPushPayload,
    existingTracks: List<TvTrack>,
    existingPlaylists: List<TvPlaylist>,
    nowMs: Long,
    idSeed: String,
): LanPushApplyResult {
    val working = existingTracks.toMutableList()
    val added = mutableListOf<TvTrack>()
    val usedIds = existingTracks.mapTo(mutableSetOf()) { it.id }
    val playlistItems = mutableListOf<String>()
    var reused = 0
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
        val match = findMatch(working, title, artist, pageUrl, bvid)
        if (match != null) {
            reused++
            playlistItems += match.id
            return@forEach
        }
        val resolvedUrl = pageUrl.ifBlank { bvid?.let { "https://www.bilibili.com/video/$it" }.orEmpty() }
        val pending = resolvedUrl.isBlank() && bvid == null
        if (pending) pendingCount++
        val track = TvTrack(
            id = uniqueId(bvid),
            bvid = bvid,
            pageUrl = resolvedUrl,
            title = title,
            artist = artist,
            album = album,
            addedAtMs = nowMs,
            pendingSource = pending,
        )
        working += track
        added += track
        playlistItems += track.id
    }

    val newPlaylists = if (payload.playlist != null && playlistItems.isNotEmpty()) {
        val usedPlaylistIds = existingPlaylists.mapTo(mutableSetOf()) { it.id }
        var playlistId = "lan-pl-$idSeed"
        var suffix = 1
        while (!usedPlaylistIds.add(playlistId)) {
            playlistId = "lan-pl-$idSeed-$suffix"
            suffix++
        }
        listOf(
            TvPlaylist(
                id = playlistId,
                name = payload.playlist.name.trim().ifEmpty { "推送的歌单" },
                description = payload.playlist.description.trim(),
                trackIds = playlistItems.distinct(),
                createdAtMs = nowMs,
            ),
        )
    } else {
        emptyList()
    }

    return LanPushApplyResult(
        newTracks = added,
        newPlaylists = newPlaylists,
        reusedExistingCount = reused,
        pendingTrackCount = pendingCount,
    )
}

private fun findMatch(
    tracks: List<TvTrack>,
    title: String,
    artist: String,
    pageUrl: String,
    bvid: String?,
): TvTrack? {
    if (bvid != null) tracks.firstOrNull { it.bvid == bvid }?.let { return it }
    if (pageUrl.isNotEmpty()) tracks.firstOrNull { it.pageUrl == pageUrl }?.let { return it }
    val normalizedTitle = normalizeMatchText(title)
    if (normalizedTitle.isEmpty()) return null
    val normalizedArtist = normalizeMatchText(artist)
    return tracks.filterNot { it.pendingSource }.firstOrNull { track ->
        normalizeMatchText(track.title) == normalizedTitle &&
            (normalizedArtist.isEmpty() || track.artists.any { nameMatches(it, normalizedArtist) })
    }
}
