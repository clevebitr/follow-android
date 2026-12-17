package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.core.LyricLine
import dev.follow.music.core.secureImageUrl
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    /** 是否含逐字时间轴（yrc）；手动筛选歌词时用于特别标记。 */
    val wordSync: Boolean = false,
) {
    val label: String
        get() = if (artist.isBlank()) title else "$artist · $title"
}

/**
 * 歌词源。
 *
 * 网易云与 QQ 音乐都只提供网页端私有接口，这里仅读取用户本来就能看到的歌词文本，
 * 不涉及音频流。接口随时可能调整，因此各源独立失败、互不影响，取不到时由上层换源。
 */
// QQ 搜索需兼容两套字段名
// agents see: .agents/memories/codes/lyrics-LyricSources.md#QQ 搜索的两套字段名
// 各歌词源须独立失败
// agents see: .agents/memories/codes/lyrics-LyricSources.md#两家歌词源的实际差异
interface LyricProvider {
    val id: String
    val displayName: String

    suspend fun search(term: String, limit: Int = 8): List<LyricCandidate>

    suspend fun fetch(candidate: LyricCandidate): LyricDocument?

    /** 判断候选是否含逐字歌词；默认返回 false，只有支持逐字的源会覆盖。 */
    suspend fun hasWordSync(candidate: LyricCandidate): Boolean = false
}

/** 网易云：优先使用逐字歌词 yrc，没有时退回整行 LRC，并合并翻译。 */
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
        val songs = root?.result?.songs.orEmpty()
        if (songs.isEmpty()) return emptyList()

        val covers = fetchCovers(songs.map { it.id })
        return songs.map { song ->
            LyricCandidate(
                provider = id,
                id = song.id.toString(),
                title = song.name,
                artist = song.artists.joinToString("/") { it.name },
                durationMs = song.duration,
                album = song.album?.name.orEmpty(),
                coverUrl = covers[song.id.toString()].orEmpty(),
            )
        }
    }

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
     * 搜索接口只返回 picId，封面需要再查一次详情接口；批量查询可避免每条候选各发一次请求。
     */
    private suspend fun fetchCovers(songIds: List<Long>): Map<String, String> {
        val valid = songIds.filter { it > 0L }
        if (valid.isEmpty()) return emptyMap()

        val body = runCatching {
            FollowHttp.get("https://music.163.com/api/song/detail/") {
                header("Referer", REFERER)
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
            header("Referer", REFERER)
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

/**
 * QQ 音乐：优先取 QRC 逐字歌词，没有时退回整行 LRC，作为网易云缺少歌词或时长不匹配时的备选。
 *
 * 搜索接口带 `new_json=1` 时字段名与旧接口不同（`mid` / `name` / `album.*`），
 * 两种字段都要读取，否则候选条目会带空 id 与空标题进入列表，获取歌词时一律返回没有歌词。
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

    /** 解析搜索响应：兼容两种字段名，并丢弃缺 id 或缺标题的条目。独立出来便于离线测试。 */
    internal fun parseSearch(body: String): List<LyricCandidate> {
        val root = runCatching { FollowJson.decodeFromString<SearchRoot>(stripWrapper(body)) }.getOrNull()
            ?: return emptyList()

        return root.data?.song?.list.orEmpty().mapNotNull { song ->
            val songMid = song.mid.ifBlank { song.songmid }
            val title = song.name.ifBlank { song.songname }
            // 缺少 mid 无法获取歌词，缺少歌名无法参与匹配，因此丢弃该条目。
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

    /** QRC 解密后的结果缓存：逐字探测与手动选词共用一份，避免重复请求与解密。 */
    private val qrcCache = mutableMapOf<String, QrcPayload?>()

    /** 筛选歌词时会并发探测多条候选，缓存访问要互斥。 */
    private val qrcCacheLock = Mutex()

    private data class QrcPayload(val content: String, val wordSync: Boolean)

    override suspend fun hasWordSync(candidate: LyricCandidate): Boolean {
        if (candidate.id.isBlank()) return false
        return loadQrcPayload(candidate.id)?.wordSync == true
    }

    private suspend fun loadQrcPayload(songMid: String): QrcPayload? {
        qrcCacheLock.withLock {
            if (qrcCache.containsKey(songMid)) return qrcCache[songMid]
        }
        val payload = runCatching { requestQrcPayload(songMid) }.getOrNull()
        qrcCacheLock.withLock {
            if (qrcCache.size >= 48) qrcCache.clear()
            qrcCache[songMid] = payload
        }
        return payload
    }

    // QQ 逐字歌词以 QRC 密文返回
    // agents see: .agents/memories/codes/lyrics-LyricSources.md#QQ 逐字与 QRC 解密
    /**
     * 获取 QRC 逐字歌词。
     *
     * 接口返回十六进制密文，解密解压后从 XML 属性中取出 LyricContent。
     * 没有逐字歌词的歌曲会返回占位密文或空内容，解密失败时返回 null，由调用方退回整行 LRC。
     */
    private suspend fun requestQrcPayload(songMid: String): QrcPayload? {
        val payload = """
            {"comm":{"ct":24,"cv":0},"req":{"module":"music.musichallSong.PlayLyricInfo","method":"GetPlayLyricInfo","param":{"songMID":"$songMid","songID":0,"crypt":1,"lrc_t":0,"qrc":1,"qrc_t":0,"trans":1,"roma":0}}}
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
        val encrypted = root.req?.data?.lyric?.trim().orEmpty()
        if (encrypted.length < 128) return null

        val decrypted = withContext(Dispatchers.Default) { QrcDecryptor.decrypt(encrypted) } ?: return null
        val content = extractQrcContent(decrypted) ?: return null
        val wordSync = withContext(Dispatchers.Default) {
            LrcParser.parse(content, "QQ 音乐").lines.any { it.hasWordTiming }
        }
        return if (wordSync) QrcPayload(content = content, wordSync = true) else null
    }

    /** QRC 的 XML 把歌词放在 LyricContent 属性里，换行与引号等实体要先还原。 */
    private fun extractQrcContent(xml: String): String? {
        val marker = "LyricContent=\""
        val start = xml.indexOf(marker)
        if (start < 0) return null
        val from = start + marker.length
        val end = xml.indexOf('"', from)
        if (end <= from) return null
        return unescapeHtml(xml.substring(from, end))
    }

    override suspend fun fetch(candidate: LyricCandidate): LyricDocument? {
        if (candidate.id.isBlank()) return null

        // 优先取逐字 QRC，取不到时再退回整行 LRC；整行接口同时返回翻译，QRC 可用时也用它补充译文。
        val qrc = loadQrcPayload(candidate.id)
        if (qrc != null) {
            val parsed = LrcParser.parse(qrc.content, "QQ 音乐 · 逐字")
            if (parsed.lines.isNotEmpty()) {
                val translationText = runCatching { fetchPlainLyric(candidate.id)?.second }
                    .getOrNull()
                    .orEmpty()
                val translation = LrcParser.parseTranslation(unescapeHtml(translationText))
                return if (translation.isEmpty()) {
                    parsed
                } else {
                    parsed.copy(lines = LrcParser.attachTranslation(parsed.lines, translation))
                }
            }
        }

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
        // u.y.qq.com 只接受 POST + JSON 体，参数名是 songMID 而不是 songmid。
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

    /** 接口偶尔会包一层 JSONP 回调，先截取首尾大括号之间的内容再交给序列化。 */
    private fun stripWrapper(body: String): String {
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        return if (start >= 0 && end > start) body.substring(start, end + 1) else body
    }

    /** 明文 LRC 以 `[` 开头；否则按 base64 解码一次，解码失败时原样返回。 */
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
