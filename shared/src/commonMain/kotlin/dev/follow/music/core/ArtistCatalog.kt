package dev.follow.music.core

import kotlinx.serialization.Serializable

/**
 * 远程目录中的艺人引用。
 *
 * 网易云数据自带 id，可直接用于跳转；本地曲目只有名字，[id] 为 null，跳转前需按名字解析。
 */
@Serializable
data class ArtistRef(
    val id: Long? = null,
    val name: String,
)

/** 艺人名下的一张专辑，只包含列表展示所需的字段。 */
@Serializable
data class ArtistAlbum(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val publishTimeMs: Long = 0L,
    val songCount: Int = 0,
    val artists: List<ArtistRef> = emptyList(),
)

/** 网易云目录中的一首歌，只用于展示与本地匹配，不包含音频地址。 */
@Serializable
data class RemoteSong(
    val id: Long,
    val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val albumId: Long? = null,
    val albumName: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    /** 专辑内曲序；艺人歌曲列表可能不提供该值，缺失时为 0。 */
    val trackNumber: Int = 0,
) {
    /** 用于展示的艺人名，多位艺人以「 / 」连接。 */
    val displayArtist: String
        get() = artists.joinToString(" / ") { it.name }
}

/** 专辑详情，包含元数据与曲目列表。 */
@Serializable
data class AlbumDetail(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val publishTimeMs: Long = 0L,
    val description: String = "",
    val company: String = "",
    val artists: List<ArtistRef> = emptyList(),
    val songs: List<RemoteSong> = emptyList(),
)

/** 在本地曲库中按标题与艺人匹配远程歌曲，匹配规则与榜单条目一致。 */
fun matchLocalTrack(tracks: List<Track>, song: RemoteSong): Track? =
    matchLocalTrack(tracks, song.title, song.displayArtist)

private val ARTIST_KEY_SPACES = Regex("""[\s\u3000]+""")

/** 艺人统计的匹配键：转小写并将连续空白合并为单个空格，避免同一艺人因大小写或空格差异被分开统计。 */
fun artistKey(name: String): String = ARTIST_KEY_SPACES.replace(name.trim().lowercase(), " ")

/** 按艺人名查找收听统计，找不到时返回 null。 */
fun List<ArtistStat>.statFor(artistName: String): ArtistStat? {
    val key = artistKey(artistName)
    if (key.isEmpty()) return null
    return firstOrNull { artistKey(it.name) == key }
}

/**
 * 本地曲库中某位艺人累计收听时长最长的一首歌曲。
 *
 * 先比较累计收听时长，相同时比较播放次数；两项都为 0 的曲目不参与。
 */
fun topListenTrackForArtist(tracks: List<Track>, artistName: String): Track? {
    val key = artistKey(artistName)
    if (key.isEmpty()) return null
    return tracks
        .filter { track -> track.artists.any { artistKey(it) == key } }
        .filter { it.listenedMs > 0L || it.playCount > 0 }
        .maxWithOrNull(compareBy<Track>({ it.listenedMs }, { it.playCount }))
}
