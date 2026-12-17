package dev.follow.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 歌单分享文件。
 *
 * 只包含歌单名、简介与每首曲目的标题、作者、专辑，不写入播放地址、曲目 id、
 * 收听统计与其他收听数据：接收方得到的只是一份歌单清单，音频源由接收方自行准备，
 * 避免分发带链接的内容。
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

/** 分享文件的编解码配置：输出带缩进便于阅读，解析时忽略未知字段并接受非严格语法。 */
// 分享格式使用独立 JSON 配置，不与网络层共用
// agents see: .agents/memories/codes/core-PlaylistShare.md#分享文件的编解码
private val ShareJson = Json {
    prettyPrint = true
    explicitNulls = false
    ignoreUnknownKeys = true
    isLenient = true
}

/** 把歌单转为分享文件；曲库中不存在的曲目 id 直接跳过，不生成无效条目。 */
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
 * 格式不匹配、版本高于当前支持或歌单列表为空时返回 null，由界面提示导入失败；
 * 各条目的有效性由 [importedSharedPlaylistOf] 过滤。
 */
fun decodeSharedPlaylistFile(text: String): SharedPlaylistFile? {
    val file = runCatching { ShareJson.decodeFromString(SharedPlaylistFile.serializer(), text) }
        .getOrNull() ?: return null
    if (file.version > SharedPlaylistFile.SHARE_VERSION) return null
    if (file.playlists.isEmpty()) return null
    return file
}

/** 单张分享歌单的导入结果：新建的预处理歌单，以及要写入曲库的占位曲目。 */
data class ImportedSharedPlaylist(
    val playlist: Playlist,
    val placeholders: List<Track>,
)

/**
 * 将分享的一张歌单转换为预处理歌单。
 *
 * 每个条目先创建只包含标题、作者、专辑的占位曲目，待获取元数据时再匹配本机曲库或联网补全；
 * 标题为空的条目没有可展示信息，直接丢弃。歌单没有有效条目时返回 null。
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
 * pageUrl 为空表示没有可解析的来源页；[Track.pendingSource] 为 true 时曲库、队列与统计会跳过该曲目。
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
 * 预处理歌单获取元数据时，在曲库中查找已有的正式曲目。
 *
 * 占位曲目不参与匹配，避免占位曲目之间互相匹配；标题与作者都匹配才算命中，
 * 作者为空时只比较标题，匹配不确定时不返回结果。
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
 * 导入链接解析成功后，在曲库中查找可由它替换的占位曲目。
 *
 * 优先匹配标题完全相同且作者一致的曲目；但哔哩哔哩返回的作者是 UP 主名，常与歌曲作者不一致，
 * 因此再按仅标题匹配（与趋势页的本地匹配规则相同），匹配不确定时不返回结果。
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

/** 将歌单中的某个曲目 id 替换为另一个，并去除替换后重复的条目。 */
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

/** 判断本机作者名与分享文件中的作者名是否存在包含关系，兼容合作者写法差异。 */
private fun nameMatchesShare(localName: String, remoteArtist: String): Boolean {
    val local = normalizeShareText(localName)
    if (local.isEmpty()) return false
    return local.contains(remoteArtist) || remoteArtist.contains(local)
}

// 正则使用顶层常量，避免重复编译
// agents see: .agents/memories/codes/core-PlaylistShare.md#归一化正则
private val SHARE_BRACKET = Regex("""[（(【\[].*?[)）】\]]""")
private val SHARE_PUNCTUATION = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")

/** 去除括号内容、空白与标点并转为小写，减少双方分享内容的写法差异。 */
private fun normalizeShareText(text: String): String = SHARE_PUNCTUATION.replace(
    SHARE_BRACKET.replace(text.lowercase(), ""),
    "",
)
