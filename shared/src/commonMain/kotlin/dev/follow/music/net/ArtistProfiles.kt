package dev.follow.music.net

import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.secureImageUrl
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable

/**
 * 网易云的歌手资料。
 *
 * 分两步：先按名字搜索得到歌手 id，再取详情补全头像与简介。
 * 搜索结果已包含头像与作品数，详情接口失败时可以回退到搜索结果，
 * 因此详情失败不算整体失败。
 */
object ArtistProfiles {

    private const val REFERER = "https://music.163.com/"

    @Serializable
    private data class SearchRoot(val result: SearchResult? = null)

    @Serializable
    private data class SearchResult(val artists: List<SearchArtist> = emptyList())

    @Serializable
    private data class SearchArtist(
        val id: Long = 0,
        val name: String = "",
        val picUrl: String = "",
        val alias: List<String> = emptyList(),
        val albumSize: Int = 0,
        val musicSize: Int = 0,
    )

    @Serializable
    private data class QqRoot(val data: QqData? = null)

    @Serializable
    private data class QqData(val song: QqSongList? = null)

    @Serializable
    private data class QqSongList(val list: List<QqSong> = emptyList())

    @Serializable
    private data class QqSong(val singer: List<QqSinger> = emptyList())

    @Serializable
    private data class QqSinger(val mid: String = "", val name: String = "")

    @Serializable
    private data class InfoRoot(val data: InfoData? = null)

    @Serializable
    private data class InfoData(val artist: InfoArtist? = null)

    @Serializable
    private data class InfoArtist(
        val name: String = "",
        val avatar: String = "",
        val cover: String = "",
        val briefDesc: String = "",
        val alias: List<String> = emptyList(),
        val albumSize: Int = 0,
        val musicSize: Int = 0,
    )

    /** 按歌手名取资料；搜不到返回 null，网络错误抛出。 */
    suspend fun fetch(artistName: String): ArtistProfile? {
        val name = artistName.trim()
        if (name.isEmpty()) return null

        val matches = search(name)
        val best = pickBest(matches, name)
        val netease = if (best == null) null else buildFromNetease(best)

        // 网易云没有头像时改用 QQ 音乐的头像；QQ 音乐只提供头像，没有简介接口。
        if (netease?.avatarUrl != null) return netease
        return qqArtist(name, netease) ?: netease
    }

    /** 已有歌手 id 时直接取详情，跳过按名字搜索；详情失败时改为按名字搜索。 */
    suspend fun fetchById(artistId: Long, nameHint: String = ""): ArtistProfile? {
        val detail = runCatching { detail(artistId) }.getOrNull()
        if (detail != null) {
            return ArtistProfile(
                name = detail.name.takeIf { it.isNotBlank() } ?: nameHint,
                artistId = artistId,
                avatarUrl = secureImageUrl(
                    detail.avatar.takeIf { it.isNotBlank() }
                        ?: detail.cover.takeIf { it.isNotBlank() },
                ),
                brief = detail.briefDesc.trim(),
                alias = detail.alias.joinToString(" / "),
                albumCount = detail.albumSize,
                musicCount = detail.musicSize,
            )
        }

        if (nameHint.isBlank()) return null
        return fetch(nameHint)?.copy(artistId = artistId)
    }

    /** 网易云搜索结果与详情合并为一份资料。 */
    private suspend fun buildFromNetease(best: SearchArtist): ArtistProfile {
        val detail = runCatching { detail(best.id) }.getOrNull()

        return ArtistProfile(
            name = detail?.name?.takeIf { it.isNotBlank() } ?: best.name,
            artistId = best.id,
            avatarUrl = secureImageUrl(
                detail?.avatar?.takeIf { it.isNotBlank() }
                    ?: detail?.cover?.takeIf { it.isNotBlank() }
                    ?: best.picUrl,
            ),
            brief = detail?.briefDesc.orEmpty().trim(),
            alias = (detail?.alias?.takeIf { it.isNotEmpty() } ?: best.alias).joinToString(" / "),
            albumCount = detail?.albumSize ?: best.albumSize,
            musicCount = detail?.musicSize ?: best.musicSize,
        )
    }

    /**
     * QQ 音乐的歌手头像。
     *
     * 歌手搜索接口已不返回结果，改为从歌曲搜索结果的歌手字段中提取 mid，
     * 再拼接固定的头像地址；简介接口已停止提供，因此只补头像。
     */
    private suspend fun qqArtist(artistName: String, fallback: ArtistProfile?): ArtistProfile? {
        val body = runCatching {
            FollowHttp.get("https://c.y.qq.com/soso/fcgi-bin/client_search_cp") {
                header("Referer", "https://y.qq.com/")
                parameter("w", artistName)
                parameter("format", "json")
                parameter("n", 5)
                parameter("p", 1)
                parameter("cr", 1)
                parameter("new_json", 1)
            }.bodyAsText()
        }.getOrNull() ?: return fallback

        val root = runCatching { FollowJson.decodeFromString<QqRoot>(stripWrapper(body)) }.getOrNull()
        val target = normalize(artistName)
        val singer = root?.data?.song?.list.orEmpty()
            .flatMap { it.singer }
            .firstOrNull { it.mid.isNotBlank() && normalize(it.name) == target }
            ?: return fallback

        val avatar = "https://y.gtimg.cn/music/photo_new/T001R500x500M000${singer.mid}.jpg"
        return (fallback ?: ArtistProfile(name = singer.name.ifBlank { artistName })).copy(
            avatarUrl = secureImageUrl(avatar),
        )
    }

    /** 接口偶尔会在响应外包裹一层 JSONP 回调，需要先去掉再解析。 */
    private fun stripWrapper(body: String): String {
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        return if (start >= 0 && end > start) body.substring(start, end + 1) else body
    }

    private suspend fun search(artistName: String): List<SearchArtist> {
        val body = FollowHttp.get("https://music.163.com/api/search/get/web") {
            header("Referer", REFERER)
            parameter("csrf_token", "")
            parameter("s", artistName)
            parameter("type", 100)
            parameter("limit", 5)
            parameter("offset", 0)
        }.bodyAsText()

        return runCatching { FollowJson.decodeFromString<SearchRoot>(body) }
            .getOrNull()?.result?.artists.orEmpty()
    }

    private suspend fun detail(artistId: Long): InfoArtist? {
        val body = FollowHttp.get("https://music.163.com/api/artist/head/info/get") {
            header("Referer", REFERER)
            parameter("id", artistId)
        }.bodyAsText()

        return runCatching { FollowJson.decodeFromString<InfoRoot>(body) }
            .getOrNull()?.data?.artist
    }

    /** 优先返回规范化后名字相等的候选，否则取第一条；搜索结果按相关度排序。 */
    private fun pickBest(candidates: List<SearchArtist>, artistName: String): SearchArtist? {
        if (candidates.isEmpty()) return null

        val target = normalize(artistName)
        return candidates.firstOrNull { normalize(it.name) == target }
            ?: candidates.firstOrNull { candidate ->
                candidate.alias.any { normalize(it) == target }
            }
            ?: candidates.first()
    }

    private fun normalize(text: String): String =
        text.lowercase().replace(Regex("""[\s\-_/·:：,，.。'"“”‘’]"""), "")
}
