package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.core.LyricLine
import dev.follow.music.lyrics.LrcParser
import dev.follow.music.net.FollowHttp
import dev.follow.music.net.FollowJson
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.io.encoding.Base64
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
// QQ 搜索带 new_json 时字段名与老接口不同，两套都要认
// agents see: .agents/memories/codes/lyrics-LyricSources.md#qq-搜索的两套字段名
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

/**
 * QQ 音乐：只有整行 LRC，作为网易云缺词或时长不匹配时的备选。
 *
 * 搜索接口带 `new_json=1` 时字段名与老接口不同（`mid` / `name` / `album.*`），
 * 两种都要认，否则候选条目会带着空 id 与空标题进列表，取词时一律变成「没有歌词」。
 */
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
        val mid: String = "",
        val songmid: String = "",
        val name: String = "",
        val songname: String = "",
        val interval: Long = 0,
        val singer: List<Singer> = emptyList(),
        val album: Album? = null,
        val albumname: String = "",
        val albummid: String = "",
    )

    @Serializable
    private data class Singer(val name: String = "")

    @Serializable
    private data class Album(val mid: String = "", val name: String = "")

    @Serializable
    private data class LyricRoot(
        val lyric: String = "",
        val trans: String = "",
    )

    @Serializable
    private data class MusicuRoot(val req: MusicuReq? = null)

    @Serializable
    private data class MusicuReq(val data: MusicuLyric? = null)

    @Serializable
    private data class MusicuLyric(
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

        return parseSearch(body)
    }

    /** 拆出来便于离线测试：两种字段名、缺 id 或缺标题的条目都在这里处理掉。 */
    internal fun parseSearch(body: String): List<LyricCandidate> {
        val root = runCatching { FollowJson.decodeFromString<SearchRoot>(stripWrapper(body)) }.getOrNull()
            ?: return emptyList()

        return root.data?.song?.list.orEmpty().mapNotNull { song ->
            val songMid = song.mid.ifBlank { song.songmid }
            val title = song.name.ifBlank { song.songname }
            // 没有 mid 就没法取词，没有歌名就没法参与匹配，直接丢弃。
            if (songMid.isBlank() || title.isBlank()) return@mapNotNull null

            val albumMid = song.album?.mid?.takeIf { it.isNotBlank() } ?: song.albummid
            LyricCandidate(
                provider = id,
                id = songMid,
                title = title,
                artist = song.singer.mapNotNull { it.name.takeIf { name -> name.isNotBlank() } }
                    .joinToString("/"),
                durationMs = (song.interval * 1000L).coerceAtLeast(0L),
                album = song.album?.name ?: song.albumname,
                coverUrl = if (albumMid.isBlank()) {
                    ""
                } else {
                    "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"
                },
            )
        }
    }

    override suspend fun fetch(candidate: LyricCandidate): LyricDocument? {
        if (candidate.id.isBlank()) return null

        // 老接口给明文 LRC，新接口给 base64；老接口失效时还有一条退路。
        val source = fetchPlainLyric(candidate.id) ?: fetchMusicuLyric(candidate.id) ?: return null
        val (lyricText, translationText) = source

        val parsed = LrcParser.parse(unescapeHtml(lyricText), "QQ 音乐")
        if (parsed.lines.isEmpty()) return null

        val translation = LrcParser.parseTranslation(unescapeHtml(translationText))
        if (translation.isEmpty()) return parsed

        return parsed.copy(lines = LrcParser.attachTranslation(parsed.lines, translation))
    }

    private suspend fun fetchPlainLyric(songMid: String): Pair<String, String>? {
        val body = runCatching {
            FollowHttp.get("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg") {
                header("Referer", REFERER)
                parameter("songmid", songMid)
                parameter("format", "json")
                parameter("nobase64", 1)
                parameter("g_tk", 5381)
            }.bodyAsText()
        }.getOrNull() ?: return null

        val root = runCatching { FollowJson.decodeFromString<LyricRoot>(stripWrapper(body)) }.getOrNull()
            ?: return null
        val lyric = decodeIfBase64(root.lyric)
        if (lyric.isBlank()) return null

        return lyric to decodeIfBase64(root.trans)
    }

    private suspend fun fetchMusicuLyric(songMid: String): Pair<String, String>? {
        // u.y.qq.com 只吃 POST + JSON 体，参数名是 songMID 而不是 songmid。
        val payload = """
            {"comm":{"ct":24,"cv":0},"req":{"module":"music.musichallSong.PlayLyricInfo","method":"GetPlayLyricInfo","param":{"songMID":"$songMid","songID":0}}}
        """.trimIndent()

        val body = runCatching {
            FollowHttp.post("https://u.y.qq.com/cgi-bin/musicu.fcg") {
                header("Referer", REFERER)
                header("Origin", "https://y.qq.com")
                contentType(ContentType.Application.Json)
                setBody(payload)
            }.bodyAsText()
        }.getOrNull() ?: return null

        val root = runCatching { FollowJson.decodeFromString<MusicuRoot>(stripWrapper(body)) }.getOrNull()
            ?: return null
        val data = root.req?.data ?: return null

        val lyric = decodeIfBase64(data.lyric)
        if (lyric.isBlank()) return null

        return lyric to decodeIfBase64(data.trans)
    }

    /** 接口偶尔会套一层 JSONP 回调，把首尾的包裹剥掉再交给序列化。 */
    private fun stripWrapper(body: String): String {
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        return if (start >= 0 && end > start) body.substring(start, end + 1) else body
    }

    /** 明文 LRC 以 `[` 开头；不是的话按 base64 再解一次，解不出来就原样返回。 */
    private fun decodeIfBase64(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("[")) return trimmed

        val compact = trimmed.filterNot { it.isWhitespace() }
        val decoded = runCatching { Base64.decode(compact).decodeToString() }.getOrNull() ?: return trimmed
        return if (decoded.contains('[')) decoded else trimmed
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
