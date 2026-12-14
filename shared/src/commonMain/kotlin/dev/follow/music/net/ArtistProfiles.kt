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
 * 两步：先按名字搜索拿到歌手 id，再取详情补头像与简介。
 * 搜索接口顺带给了头像与作品数，详情接口挂了也能退回去用搜索结果，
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
        val best = pickBest(matches, name) ?: return null

        val detail = runCatching { detail(best.id) }.getOrNull()

        return ArtistProfile(
            name = detail?.name?.takeIf { it.isNotBlank() } ?: best.name,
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

    /** 名字归一后相等优先，其次取第一条：搜索结果是按相关度排的。 */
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
