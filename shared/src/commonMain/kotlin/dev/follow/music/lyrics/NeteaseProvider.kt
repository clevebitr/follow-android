package dev.follow.music.lyrics

import dev.follow.music.core.AppLog
import dev.follow.music.core.LyricDocument
import dev.follow.music.core.secureImageUrl
import dev.follow.music.lyrics.LrcParser
import dev.follow.music.net.FollowHttp
import dev.follow.music.net.FollowJson
import dev.follow.music.net.NETEASE_REFERER
import dev.follow.music.net.NeteaseSearch
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement

/** 网易云：优先使用逐字歌词 yrc，没有时退回整行 LRC，并合并翻译。 */
object NeteaseProvider : LyricProvider {
    override val id: String = "netease"
    override val displayName: String = "网易云音乐"

    @Serializable
    private data class SearchResult(val songs: List<Song> = emptyList())

    // 搜索结果的新旧字段名不统一，两种都认
    // agents see: .agents/memories/codes/net-NeteaseSearch.md#限流与接口选择
    @Serializable
    private data class Song(
        val id: Long = 0,
        val name: String = "",
        val duration: Long = 0,
        val dt: Long = 0,
        val artists: List<Artist> = emptyList(),
        val ar: List<Artist> = emptyList(),
        val album: Album? = null,
        val al: Album? = null,
    )

    @Serializable
    private data class Artist(val name: String = "")

    @Serializable
    private data class Album(
        val name: String = "",
        val picUrl: String = "",
    )

    @Serializable
    private data class LyricRoot(
        val lrc: LyricBody? = null,
        val yrc: LyricBody? = null,
        val tlyric: LyricBody? = null,
    )

    @Serializable
    private data class LyricBody(val lyric: String = "")

    override suspend fun search(term: String, limit: Int): List<LyricCandidate> {
        val result = NeteaseSearch.search(term, NeteaseSearch.TYPE_SONG, limit = limit)
        val parsed = runCatching { FollowJson.decodeFromJsonElement<SearchResult>(result) }
            .getOrElse { error ->
                AppLog.warn("lyrics", "歌词搜索结果解析失败：$term / ${error.message}")
                null
            }
        val songs = parsed?.songs.orEmpty()
        if (songs.isEmpty()) return emptyList()

        // 曲库搜索接口直接给出封面，旧接口只给 picId，缺少封面的才批量查详情
        val missingCovers = songs.filter { secureImageUrl(albumOf(it)?.picUrl) == null }.map { it.id }
        val covers = fetchCovers(missingCovers)
        return songs.map { song ->
            val album = albumOf(song)
            LyricCandidate(
                provider = id,
                id = song.id.toString(),
                title = song.name,
                artist = artistsOf(song).joinToString("/") { it.name },
                durationMs = if (song.dt > 0) song.dt else song.duration,
                album = album?.name.orEmpty(),
                coverUrl = secureImageUrl(album?.picUrl) ?: covers[song.id.toString()].orEmpty(),
            )
        }
    }

    private fun albumOf(song: Song): Album? = song.al ?: song.album

    private fun artistsOf(song: Song): List<Artist> = song.ar.ifEmpty { song.artists }

    @Serializable
    private data class DetailRoot(val songs: List<DetailSong> = emptyList())

    @Serializable
    private data class DetailSong(
        val id: Long = 0,
        val album: Album? = null,
    )

    // 网易云封面由详情接口批量补齐
    // agents see: .agents/memories/codes/lyrics-LyricSources.md#搜索封面与逐字探测
    /**
     * 按歌曲 id 批量查询封面地址。
     *
     * 旧搜索接口只返回 picId，封面需要再查一次详情接口；批量查询可避免每条候选各发一次请求。
     */
    private suspend fun fetchCovers(songIds: List<Long>): Map<String, String> {
        val valid = songIds.filter { it > 0L }
        if (valid.isEmpty()) return emptyMap()

        val body = runCatching {
            FollowHttp.get("https://music.163.com/api/song/detail/") {
                header("Referer", NETEASE_REFERER)
                parameter("ids", valid.joinToString(prefix = "[", postfix = "]", separator = ","))
            }.bodyAsText()
        }.getOrNull() ?: return emptyMap()

        val root = runCatching { FollowJson.decodeFromString<DetailRoot>(body) }.getOrNull()
            ?: return emptyMap()
        return root.songs.mapNotNull { song ->
            val url = secureImageUrl(song.album?.picUrl) ?: return@mapNotNull null
            song.id.toString() to url
        }.toMap()
    }

    suspend fun coverFor(songId: String): String? {
        val id = songId.toLongOrNull() ?: return null
        return fetchCovers(listOf(id))[songId]
    }

    private suspend fun fetchLyricRoot(songId: String): LyricRoot? {
        val body = FollowHttp.get("https://music.163.com/api/song/lyric/v1") {
            header("Referer", NETEASE_REFERER)
            parameter("id", songId)
            parameter("lv", -1)
            parameter("kv", -1)
            parameter("tv", -1)
            parameter("yv", -1)
            parameter("ytv", -1)
            parameter("yrv", -1)
            parameter("cp", false)
            parameter("csrf_token", "")
        }.bodyAsText()

        return runCatching { FollowJson.decodeFromString<LyricRoot>(body) }.getOrNull()
    }

    override suspend fun hasWordSync(candidate: LyricCandidate): Boolean {
        if (candidate.id.isBlank()) return false
        val root = runCatching { fetchLyricRoot(candidate.id) }.getOrNull() ?: return false
        val yrc = root.yrc?.lyric.orEmpty()
        return yrc.isNotBlank() && yrc.contains('(')
    }

    override suspend fun fetch(candidate: LyricCandidate): LyricDocument? {
        val root = fetchLyricRoot(candidate.id) ?: return null

        val yrc = root.yrc?.lyric.orEmpty()
        val lrc = root.lrc?.lyric.orEmpty()
        val useWordSync = yrc.isNotBlank() && yrc.contains('(')
        val source = if (useWordSync) yrc else lrc
        if (source.isBlank()) return null

        val label = if (useWordSync) "网易云 · 逐字" else "网易云"
        val parsed = LrcParser.parse(source, label)

        val translation = LrcParser.parseTranslation(root.tlyric?.lyric.orEmpty())
        if (translation.isEmpty()) return parsed

        return parsed.copy(lines = LrcParser.attachTranslation(parsed.lines, translation))
    }
}
