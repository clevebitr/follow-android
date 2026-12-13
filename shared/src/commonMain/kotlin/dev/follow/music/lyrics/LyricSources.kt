package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.core.LyricLine
import dev.follow.music.lyrics.LrcParser
import dev.follow.music.net.FollowHttp
import dev.follow.music.net.FollowJson
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 一条候选歌词，用于自动匹配与手动换源。 */
@Serializable
data class LyricCandidate(
    val provider: String,
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val album: String = "",
    /** 部分源直接在搜索结果里给出封面，取不到的留空，选中时再补。 */
    val coverUrl: String = "",
) {
    val label: String
        get() = if (artist.isBlank()) title else "$artist · $title"
}

/**
 * 歌词源。
 *
 * 两家都是网页端私有接口，只用来读取用户本来就能看到的歌词文本，不涉及音频流。
 * 接口随时可能调整，因此每个源都独立失败、互不影响，取不到时由上层换源。
 */
// 两家的返回格式与参数要求截然不同，逐家独立失败
// agents see: .agents/memories/codes/lyrics-LyricSources.md#两家歌词源的实际差异
interface LyricProvider {
    val id: String
    val displayName: String

    suspend fun search(term: String, limit: Int = 8): List<LyricCandidate>

    suspend fun fetch(candidate: LyricCandidate): LyricDocument?
}

/** 网易云：优先取逐字歌词 yrc，退化为整行 LRC，并合并翻译。 */
object NeteaseProvider : LyricProvider {
    override val id: String = "netease"
    override val displayName: String = "网易云音乐"

    private const val REFERER = "https://music.163.com/"

    @Serializable
    private data class SearchRoot(val result: SearchResult? = null)

    @Serializable
    private data class SearchResult(val songs: List<Song> = emptyList())

    @Serializable
    private data class Song(
        val id: Long = 0,
        val name: String = "",
        val duration: Long = 0,
        val artists: List<Artist> = emptyList(),
        val album: Album? = null,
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
        val body = FollowHttp.get("https://music.163.com/api/search/get/web") {
            header("Referer", REFERER)
            parameter("csrf_token", "")
            parameter("s", term)
            parameter("type", 1)
            parameter("limit", limit)
            parameter("offset", 0)
        }.bodyAsText()

        val root = runCatching { FollowJson.decodeFromString<SearchRoot>(body) }.getOrNull()
        return root?.result?.songs.orEmpty().map { song ->
            LyricCandidate(
                provider = id,
                id = song.id.toString(),
                title = song.name,
                artist = song.artists.joinToString("/") { it.name },
                durationMs = song.duration,
                album = song.album?.name.orEmpty(),
            )
        }
    }

    @Serializable
    private data class DetailRoot(val songs: List<DetailSong> = emptyList())

    @Serializable
    private data class DetailSong(val album: Album? = null)

    /** 搜索接口只给 picId，封面要再查一次详情接口。 */
    suspend fun coverFor(songId: String): String? {
        if (songId.isBlank()) return null

        val body = runCatching {
            FollowHttp.get("https://music.163.com/api/song/detail/") {
                header("Referer", REFERER)
                parameter("ids", "[$songId]")
            }.bodyAsText()
        }.getOrNull() ?: return null

        val root = runCatching { FollowJson.decodeFromString<DetailRoot>(body) }.getOrNull() ?: return null
        val url = root.songs.firstOrNull()?.album?.picUrl.orEmpty()
        return url.takeIf { it.isNotBlank() }?.replaceFirst("http://", "https://")
    }

    override suspend fun fetch(candidate: LyricCandidate): LyricDocument? {
        val body = FollowHttp.get("https://music.163.com/api/song/lyric/v1") {
            header("Referer", REFERER)
            parameter("id", candidate.id)
            parameter("lv", -1)
            parameter("kv", -1)
            parameter("tv", -1)
            parameter("yv", -1)
            parameter("ytv", -1)
            parameter("yrv", -1)
            parameter("cp", false)
            parameter("csrf_token", "")
        }.bodyAsText()

        val root = runCatching { FollowJson.decodeFromString<LyricRoot>(body) }.getOrNull() ?: return null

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

/** QQ 音乐：只有整行 LRC，作为网易云缺词或时长不匹配时的备选。 */
object QqMusicProvider : LyricProvider {
    override val id: String = "qq"
    override val displayName: String = "QQ 音乐"

    private const val REFERER = "https://y.qq.com/"

    @Serializable
    private data class SearchRoot(val data: SearchData? = null)

    @Serializable
    private data class SearchData(val song: SongList? = null)

    @Serializable
    private data class SongList(val list: List<Song> = emptyList())

    @Serializable
    private data class Song(
        val songmid: String = "",
        val songname: String = "",
        val albumname: String = "",
        val albummid: String = "",
        val interval: Long = 0,
        val singer: List<Singer> = emptyList(),
    )

    @Serializable
    private data class Singer(val name: String = "")

    @Serializable
    private data class LyricRoot(
        val lyric: String = "",
        val trans: String = "",
    )

    override suspend fun search(term: String, limit: Int): List<LyricCandidate> {
        val body = FollowHttp.get("https://c.y.qq.com/soso/fcgi-bin/client_search_cp") {
            header("Referer", REFERER)
            parameter("w", term)
            parameter("format", "json")
            parameter("n", limit)
            parameter("p", 1)
            parameter("cr", 1)
            parameter("new_json", 1)
        }.bodyAsText()

        val root = runCatching { FollowJson.decodeFromString<SearchRoot>(body) }.getOrNull()
        return root?.data?.song?.list.orEmpty().map { song ->
            LyricCandidate(
                provider = id,
                id = song.songmid,
                title = song.songname,
                artist = song.singer.joinToString("/") { it.name },
                durationMs = song.interval * 1000,
                album = song.albumname,
                coverUrl = if (song.albummid.isBlank()) "" else
                    "https://y.gtimg.cn/music/photo_new/T002R300x300M000${song.albummid}.jpg",
            )
        }
    }

    override suspend fun fetch(candidate: LyricCandidate): LyricDocument? {
        val body = FollowHttp.get("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg") {
            header("Referer", REFERER)
            parameter("songmid", candidate.id)
            parameter("format", "json")
            parameter("nobase64", 1)
        }.bodyAsText()

        val root = runCatching { FollowJson.decodeFromString<LyricRoot>(body) }.getOrNull() ?: return null
        val lyric = unescapeHtml(root.lyric)
        if (lyric.isBlank()) return null

        val parsed = LrcParser.parse(lyric, "QQ 音乐")
        val translation = LrcParser.parseTranslation(unescapeHtml(root.trans))
        if (translation.isEmpty()) return parsed

        return parsed.copy(lines = LrcParser.attachTranslation(parsed.lines, translation))
    }

    private fun unescapeHtml(text: String): String {
        if (text.isBlank()) return ""

        val builder = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == '&') {
                val semi = text.indexOf(';', index)
                if (semi > index) {
                    val entity = text.substring(index, semi + 1)
                    builder.append(decodeEntity(entity))
                    index = semi + 1
                    continue
                }
            }
            builder.append(char)
            index++
        }
        return builder.toString()
    }

    private fun decodeEntity(entity: String): String = when {
        entity.startsWith("&#x") || entity.startsWith("&#X") ->
            entity.drop(3).dropLast(1).toIntOrNull(16)?.toChar()?.toString() ?: entity

        entity.startsWith("&#") ->
            entity.drop(2).dropLast(1).toIntOrNull()?.toChar()?.toString() ?: entity

        else -> when (entity) {
            "&amp;" -> "&"
            "&lt;" -> "<"
            "&gt;" -> ">"
            "&quot;" -> "\""
            "&apos;" -> "'"
            "&nbsp;" -> " "
            else -> entity
        }
    }
}

/** 哔哩哔哩站内字幕：形如 `{"body":[{"from":0.5,"to":2.1,"content":"…"}]}`。 */
object BilibiliSubtitleParser {
    @Serializable
    private data class Root(val body: List<Item> = emptyList())

    @Serializable
    private data class Item(
        @SerialName("from") val fromSeconds: Double = 0.0,
        @SerialName("to") val toSeconds: Double = 0.0,
        val content: String = "",
    )

    suspend fun fetch(url: String): LyricDocument? {
        if (url.isBlank()) return null

        val absolute = if (url.startsWith("//")) "https:$url" else url
        val body = runCatching {
            FollowHttp.get(absolute) { header("Referer", "https://www.bilibili.com/") }.bodyAsText()
        }.getOrNull() ?: return null

        val root = runCatching { FollowJson.decodeFromString<Root>(body) }.getOrNull() ?: return null
        val lines = root.body
            .filter { it.content.isNotBlank() }
            .map { item ->
                LyricLine(
                    startMs = (item.fromSeconds * 1000).toLong(),
                    endMs = (item.toSeconds * 1000).toLong(),
                    text = item.content.trim(),
                )
            }

        if (lines.isEmpty()) return null
        return LyricDocument(lines = lines, sourceLabel = "哔哩哔哩字幕")
    }
}

/** 按 id 取回歌词源实例。 */
fun lyricProvider(id: String): LyricProvider? = when (id.lowercase()) {
    NeteaseProvider.id, "neteasecloudmusic" -> NeteaseProvider
    QqMusicProvider.id, "qqmusic" -> QqMusicProvider
    else -> null
}

val AllLyricProviders: List<LyricProvider> = listOf(NeteaseProvider, QqMusicProvider)
