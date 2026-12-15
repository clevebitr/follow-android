package dev.follow.music.core

import kotlinx.serialization.Serializable

/**
 * 远程目录里的艺人引用。
 *
 * 网易云数据自带 id，可直接用于跳转；本地曲目只有名字，此时 [id] 为空，
 * 跳转前再按名字解析。
 */
@Serializable
data class ArtistRef(
    val id: Long? = null,
    val name: String,
)

/** 艺人名下的一张专辑，只含列表展示需要的字段。 */
@Serializable
data class ArtistAlbum(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val publishTimeMs: Long = 0L,
    val songCount: Int = 0,
    val artists: List<ArtistRef> = emptyList(),
)

/** 网易云目录里的一首歌，只作展示与本地匹配，不含音频地址。 */
@Serializable
data class RemoteSong(
    val id: Long,
    val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val albumId: Long? = null,
    val albumName: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    /** 专辑内曲序；艺人歌曲列表不保证有值，按 0 处理。 */
    val trackNumber: Int = 0,
) {
    /** 展示用的艺人串：「A / B」。 */
    val displayArtist: String
        get() = artists.joinToString(" / ") { it.name }
}

/** 专辑详情：元数据加曲目列表。 */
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

/** 把远程歌曲按「标题 + 艺人」的规则落到本地曲库；匹配规则与榜单条目一致。 */
fun matchLocalTrack(tracks: List<Track>, song: RemoteSong): Track? =
    matchLocalTrack(tracks, song.title, song.displayArtist)

private val ARTIST_KEY_SPACES = Regex("""[\s\u3000]+""")

/** 艺人统计的匹配键：忽略大小写与空白差异，避免「A B」与「a b」算成两位艺人。 */
fun artistKey(name: String): String = ARTIST_KEY_SPACES.replace(name.trim().lowercase(), " ")

/** 按名字取某位艺人的收听统计；不在库里时返回 null。 */
fun List<ArtistStat>.statFor(artistName: String): ArtistStat? {
    val key = artistKey(artistName)
    if (key.isEmpty()) return null
    return firstOrNull { artistKey(it.name) == key }
}

/**
 * 本地曲库里某位艺人听得最多的一首。
 *
 * 优先比累计收听时长，时长打平再比播放次数；两者皆为零的曲目不参与。
 */
fun topListenTrackForArtist(tracks: List<Track>, artistName: String): Track? {
    val key = artistKey(artistName)
    if (key.isEmpty()) return null
    return tracks
        .filter { track -> track.artists.any { artistKey(it) == key } }
        .filter { it.listenedMs > 0L || it.playCount > 0 }
        .maxWithOrNull(compareBy<Track>({ it.listenedMs }, { it.playCount }))
}
