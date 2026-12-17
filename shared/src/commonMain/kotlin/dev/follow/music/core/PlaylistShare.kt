package dev.follow.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 歌单分享文件。
 *
 * 只带歌单名、简介与每首曲目的标题、作者、专辑，刻意不写播放地址、曲目 id、
 * 收听统计与任何收听数据：对方拿到的只是一份歌单清单，音频源由对方自行准备，
 * 避免把带链接的内容分发出去。
 * 字段含义变化时递增 [SharedPlaylistFile.SHARE_VERSION]，旧客户端遇到更高版本会拒绝导入。
 */
@Serializable
data class SharedPlaylistTrack(
    val title: String,
    val artist: String = "",
    val album: String = "",
)

@Serializable
data class SharedPlaylist(
    val name: String,
    val description: String = "",
    val tracks: List<SharedPlaylistTrack> = emptyList(),
)

@Serializable
data class SharedPlaylistFile(
    val version: Int = SHARE_VERSION,
    val playlists: List<SharedPlaylist> = emptyList(),
) {
    companion object {
        const val SHARE_VERSION = 1
    }
}

/** 分享文件的编解码器：写得可读（缩进），读得宽松（忽略未知字段与非严格语法）。 */
// 分享格式单独一份 JSON 配置，不与网络层共用
// agents see: .agents/memories/codes/core-PlaylistShare.md#分享文件的编解码
private val ShareJson = Json {
    prettyPrint = true
    explicitNulls = false
    ignoreUnknownKeys = true
    isLenient = true
}

/** 把歌单转成分享文件；已不在曲库里的 id 直接跳过，不凭空造条目。 */
fun sharedPlaylistFileOf(
    playlists: List<Playlist>,
    tracksById: Map<String, Track>,
): SharedPlaylistFile = SharedPlaylistFile(
    playlists = playlists.map { playlist ->
        SharedPlaylist(
            name = playlist.name,
            description = playlist.description,
            tracks = playlist.trackIds.mapNotNull { id ->
                val track = tracksById[id] ?: return@mapNotNull null
                SharedPlaylistTrack(
                    title = track.title,
                    artist = track.displayArtist,
                    album = track.album,
                )
            },
        )
    },
)

fun encodeSharedPlaylistFile(file: SharedPlaylistFile): String =
    ShareJson.encodeToString(SharedPlaylistFile.serializer(), file)

/**
 * 解析分享文件。
 *
 * 不是本格式、版本高于当前支持或一张歌单都没有时返回 null，由界面提示导入失败；
 * 逐条内容的有效性留给 [importedSharedPlaylistOf] 过滤。
 */
fun decodeSharedPlaylistFile(text: String): SharedPlaylistFile? {
    val file = runCatching { ShareJson.decodeFromString(SharedPlaylistFile.serializer(), text) }
        .getOrNull() ?: return null
    if (file.version > SharedPlaylistFile.SHARE_VERSION) return null
    if (file.playlists.isEmpty()) return null
    return file
}

/** 一张分享歌单导入后的产物：新的预处理歌单，以及要写进曲库的占位曲目。 */
data class ImportedSharedPlaylist(
    val playlist: Playlist,
    val placeholders: List<Track>,
)

/**
 * 把分享来的一张歌单转成预处理歌单。
 *
 * 每个条目先建一条只有标题、作者、专辑的占位曲目，等「获取元数据」时再对上本机曲库或联网补全；
 * 标题为空的条目没有可展示的信息，直接丢弃。整张歌单没有有效条目时返回 null。
 */
fun importedSharedPlaylistOf(
    shared: SharedPlaylist,
    idPrefix: String,
    createdAtMs: Long,
): ImportedSharedPlaylist? {
    val placeholders = shared.tracks
        .filter { it.title.isNotBlank() }
        .mapIndexed { index, entry ->
            placeholderTrackOf(entry = entry, id = "$idPrefix-$index", addedAtMs = createdAtMs)
        }
    if (placeholders.isEmpty()) return null

    val playlist = Playlist(
        id = idPrefix,
        name = shared.name.trim().ifEmpty { "导入的歌单" },
        trackIds = placeholders.map { it.id },
        createdAtMs = createdAtMs,
        pendingMetadata = true,
        description = shared.description.trim(),
    )
    return ImportedSharedPlaylist(playlist, placeholders)
}

/**
 * 占位曲目：只有元数据，没有音频源。
 *
 * pageUrl 留空表示没有可解析的来源页；[Track.pendingSource] 为真让曲库、队列与统计跳过它。
 */
fun placeholderTrackOf(entry: SharedPlaylistTrack, id: String, addedAtMs: Long): Track = Track(
    id = id,
    bvid = null,
    pageUrl = "",
    title = entry.title.trim(),
    artist = entry.artist.trim(),
    album = entry.album.trim(),
    addedAtMs = addedAtMs,
    pendingSource = true,
).withParsedArtists()

/**
 * 预处理歌单获取元数据时，在曲库里找已有的正式曲目。
 *
 * 占位曲目不参与匹配，避免两条占位互相顶替；标题与作者都对得上才算命中，
 * 作者为空时只比标题，宁可不认领也不乱认。
 */
fun findLibraryMatchFor(shared: SharedPlaylistTrack, tracks: List<Track>): Track? {
    val title = normalizeShareText(shared.title)
    if (title.isEmpty()) return null
    val artist = normalizeShareText(shared.artist)
    val candidates = tracks.filterNot { it.pendingSource }

    val exact = candidates.firstOrNull { track ->
        normalizeShareText(track.title) == title &&
            (artist.isEmpty() || track.artists.any { nameMatchesShare(it, artist) })
    }
    if (exact != null) return exact

    return candidates.firstOrNull { track ->
        val localTitle = normalizeShareText(track.title)
        localTitle.isNotEmpty() &&
            (localTitle.contains(title) || title.contains(localTitle)) &&
            (artist.isEmpty() || track.artists.any { nameMatchesShare(it, artist) })
    }
}

/**
 * 导入链接解析成功后，在曲库里找可以被它认领的占位曲目。
 *
 * 完全同名且作者对得上优先；但哔哩哔哩返回的作者是 UP 主名，与歌曲作者常不一致，
 * 因此再退一步只比标题（与趋势页的本地匹配同一规则），宁可不认领也不乱认。
 */
fun findPlaceholderToClaim(tracks: List<Track>, title: String, artist: String): Track? {
    val targetTitle = normalizeShareText(title)
    if (targetTitle.isEmpty()) return null
    val targetArtist = normalizeShareText(artist)
    val pending = tracks.filter { it.pendingSource }

    val exact = pending.firstOrNull { track ->
        normalizeShareText(track.title) == targetTitle &&
            (targetArtist.isEmpty() || nameMatchesShare(track.artist, targetArtist))
    }
    if (exact != null) return exact

    return pending.firstOrNull { track ->
        val localTitle = normalizeShareText(track.title)
        localTitle.isNotEmpty() && (localTitle.contains(targetTitle) || targetTitle.contains(localTitle))
    }
}

/** 把歌单里的某个曲目 id 换成另一个，并去掉替换后重复的条目。 */
fun replacePlaylistTrackId(playlists: List<Playlist>, fromId: String, toId: String): List<Playlist> =
    playlists.map { playlist ->
        if (!playlist.contains(fromId)) {
            playlist
        } else {
            playlist.copy(
                trackIds = playlist.trackIds
                    .map { id -> if (id == fromId) toId else id }
                    .distinct(),
            )
        }
    }

/** 单个作者名对分享串里的作者做包含判断，合作者写法不同也能对上。 */
private fun nameMatchesShare(localName: String, remoteArtist: String): Boolean {
    val local = normalizeShareText(localName)
    if (local.isEmpty()) return false
    return local.contains(remoteArtist) || remoteArtist.contains(local)
}

// 正则用顶层常量，避免每次匹配都重新编译
// agents see: .agents/memories/codes/core-PlaylistShare.md#归一化正则
private val SHARE_BRACKET = Regex("""[（(【\[].*?[)）】\]]""")
private val SHARE_PUNCTUATION = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")

/** 去掉括号内容、空白与标点并统一小写，抵消分享双方写法差异。 */
private fun normalizeShareText(text: String): String = SHARE_PUNCTUATION.replace(
    SHARE_BRACKET.replace(text.lowercase(), ""),
    "",
)
