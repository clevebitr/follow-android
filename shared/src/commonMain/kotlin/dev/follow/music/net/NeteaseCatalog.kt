package dev.follow.music.net

import dev.follow.music.core.AlbumDetail
import dev.follow.music.core.ArtistAlbum
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.secureImageUrl
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable

// 解析歌手目录需同时识别新旧字段
// agents see: .agents/memories/codes/net-NeteaseCatalog.md#接口字段与专辑解析
/**
 * 网易云的艺人目录：专辑列表、歌曲列表与专辑详情。
 *
 * 与榜单、歌词同属网页端私有接口，只取展示用元数据，不涉及音频地址。
 * 接口会在旧字段（`artists` / `album` / `duration`）与新字段（`ar` / `al` / `dt`）
 * 之间切换，解析时同时识别两种字段，取实际存在的那个。
 */
object NeteaseCatalog {

    private const val REFERER = "https://music.163.com/"

    /** 一页专辑张数与一页歌曲条数，分别对应横向卡片与列表，避免一次请求过多条目。 */
    const val ALBUM_PAGE_SIZE = 30
    const val SONG_PAGE_SIZE = 50

    @Serializable
    private data class AlbumPageRoot(
        val hotAlbums: List<AlbumItem> = emptyList(),
        val more: Boolean? = null,
    )

    @Serializable
    private data class AlbumItem(
        val id: Long = 0,
        val name: String = "",
        val picUrl: String = "",
        val publishTime: Long = 0,
        val size: Int = 0,
        val artists: List<Artist> = emptyList(),
    )

    @Serializable
    private data class SongPageRoot(
        val songs: List<SongItem> = emptyList(),
        val more: Boolean? = null,
        val total: Int = 0,
    )

    @Serializable
    private data class SongItem(
        val id: Long = 0,
        val name: String = "",
        val duration: Long = 0,
        val dt: Long = 0,
        val no: Int = 0,
        val ar: List<Artist> = emptyList(),
        val artists: List<Artist> = emptyList(),
        val al: AlbumRef? = null,
        val album: AlbumRef? = null,
    )

    @Serializable
    private data class Artist(
        val id: Long = 0,
        val name: String = "",
    )

    @Serializable
    private data class AlbumRef(
        val id: Long = 0,
        val name: String = "",
        val picUrl: String = "",
    )

    @Serializable
    private data class AlbumDetailRoot(
        val album: AlbumMeta? = null,
        val songs: List<SongItem> = emptyList(),
    )

    @Serializable
    private data class AlbumMeta(
        val id: Long = 0,
        val name: String = "",
        val picUrl: String = "",
        val publishTime: Long = 0,
        val description: String = "",
        val company: String = "",
        val artists: List<Artist> = emptyList(),
    )

    @Serializable
    private data class AlbumSearchRoot(val result: AlbumSearchResult? = null)

    @Serializable
    private data class AlbumSearchResult(val albums: List<AlbumItem> = emptyList())

    /** 分页结果：当前页条目以及是否还有下一页。 */
    data class AlbumPage(val items: List<ArtistAlbum>, val hasMore: Boolean)

    data class SongPage(val items: List<RemoteSong>, val total: Int, val hasMore: Boolean)

    suspend fun albums(artistId: Long, offset: Int, limit: Int = ALBUM_PAGE_SIZE): AlbumPage {
        val body = FollowHttp.get("https://music.163.com/api/artist/albums/$artistId") {
            header("Referer", REFERER)
            parameter("limit", limit)
            parameter("offset", offset)
        }.bodyAsText()

        val root = FollowJson.decodeFromString<AlbumPageRoot>(body)
        val items = root.hotAlbums.map { album ->
            ArtistAlbum(
                id = album.id,
                name = album.name.trim(),
                coverUrl = secureImageUrl(album.picUrl),
                publishTimeMs = album.publishTime,
                songCount = album.size,
                artists = album.artists.map { ArtistRef(it.id.takeIf { id -> id > 0L }, it.name.trim()) },
            )
        }
        return AlbumPage(items = items, hasMore = root.more ?: (items.size >= limit))
    }

    suspend fun songs(
        artistId: Long,
        offset: Int,
        limit: Int = SONG_PAGE_SIZE,
        order: String = "hot",
    ): SongPage {
        val body = FollowHttp.get("https://music.163.com/api/v1/artist/songs") {
            header("Referer", REFERER)
            parameter("id", artistId)
            parameter("offset", offset)
            parameter("limit", limit)
            parameter("order", order)
        }.bodyAsText()

        val root = FollowJson.decodeFromString<SongPageRoot>(body)
        val items = root.songs.map(::toRemoteSong)
        val total = if (root.total > 0) root.total else items.size
        return SongPage(
            items = items,
            total = total,
            hasMore = root.more ?: (items.size >= limit),
        )
    }

    suspend fun album(albumId: Long): AlbumDetail {
        val body = FollowHttp.get("https://music.163.com/api/v1/album/$albumId") {
            header("Referer", REFERER)
        }.bodyAsText()

        val root = FollowJson.decodeFromString<AlbumDetailRoot>(body)
        val meta = root.album
        return AlbumDetail(
            id = meta?.id?.takeIf { it > 0L } ?: albumId,
            name = meta?.name.orEmpty().trim(),
            coverUrl = secureImageUrl(meta?.picUrl),
            publishTimeMs = meta?.publishTime ?: 0L,
            description = meta?.description.orEmpty().trim(),
            company = meta?.company.orEmpty().trim(),
            artists = meta?.artists.orEmpty().map { ArtistRef(it.id.takeIf { id -> id > 0L }, it.name.trim()) },
            songs = root.songs.map(::toRemoteSong),
        )
    }

    /**
     * 按艺人名与专辑名查找网易云的专辑 id。
     *
     * 本地曲目只保存了专辑名；优先选专辑名规范化后相等的候选，其次要求艺人名匹配。
     * 没有命中时返回 null，避免打开同名的翻唱专辑。
     */
    suspend fun resolveAlbumId(artistName: String, albumName: String): Long? {
        val query = "$artistName $albumName".trim()
        if (albumName.isBlank()) return null

        val body = FollowHttp.get("https://music.163.com/api/search/get/web") {
            header("Referer", REFERER)
            parameter("csrf_token", "")
            parameter("s", query)
            parameter("type", 10)
            parameter("limit", 6)
            parameter("offset", 0)
        }.bodyAsText()

        val albums = runCatching { FollowJson.decodeFromString<AlbumSearchRoot>(body) }
            .getOrNull()?.result?.albums.orEmpty()
        return pickAlbumId(albums.map { item ->
            Triple(item.id, item.name, item.artists.map { it.name })
        }, artistName, albumName)
    }

    /** 专辑搜索的选择规则，单独抽出便于单测。 */
    internal fun pickAlbumId(
        candidates: List<Triple<Long, String, List<String>>>,
        artistName: String,
        albumName: String,
    ): Long? {
        val targetAlbum = normalize(albumName)
        if (targetAlbum.isEmpty()) return null
        val targetArtist = normalize(artistName)

        val exactName = candidates.filter { normalize(it.second) == targetAlbum }
        val pool = exactName.ifEmpty {
            candidates.filter { candidate ->
                val name = normalize(candidate.second)
                name.isNotEmpty() && (name.contains(targetAlbum) || targetAlbum.contains(name))
            }
        }
        if (pool.isEmpty()) return null

        if (targetArtist.isNotEmpty()) {
            val artistMatch = pool.firstOrNull { candidate ->
                candidate.third.any { name ->
                    val normalized = normalize(name)
                    normalized.isNotEmpty() &&
                        (normalized.contains(targetArtist) || targetArtist.contains(normalized))
                }
            }
            if (artistMatch != null) return artistMatch.first
            // 名称只部分匹配时，要求艺人名也匹配，避免打开同名的翻唱专辑。
            if (exactName.isEmpty()) return null
        }
        return pool.first().first
    }

    private fun toRemoteSong(item: SongItem): RemoteSong {
        val artists = item.ar.ifEmpty { item.artists }
        val album = item.al ?: item.album
        return RemoteSong(
            id = item.id,
            title = item.name.trim(),
            artists = artists.map { ArtistRef(it.id.takeIf { id -> id > 0L }, it.name.trim()) },
            albumId = album?.id?.takeIf { it > 0L },
            albumName = album?.name.orEmpty().trim(),
            coverUrl = secureImageUrl(album?.picUrl),
            durationMs = if (item.dt > 0) item.dt else item.duration,
            trackNumber = item.no,
        )
    }

    private fun normalize(text: String): String = NORMALIZE_PATTERN.replace(text.lowercase(), "")

    private val NORMALIZE_PATTERN = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")
}
