package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.lyrics.LrcParser
import dev.follow.music.net.FollowHttp
import dev.follow.music.net.FollowJson
import dev.follow.music.net.stripJsonpWrapper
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
import kotlinx.serialization.Serializable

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
        val root = runCatching { FollowJson.decodeFromString<SearchRoot>(stripJsonpWrapper(body)) }.getOrNull()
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

        val root = runCatching { FollowJson.decodeFromString<MusicuRoot>(stripJsonpWrapper(body)) }.getOrNull()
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

        val root = runCatching { FollowJson.decodeFromString<LyricRoot>(stripJsonpWrapper(body)) }.getOrNull()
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

        val root = runCatching { FollowJson.decodeFromString<MusicuRoot>(stripJsonpWrapper(body)) }.getOrNull()
            ?: return null
        val data = root.req?.data ?: return null

        val lyric = decodeIfBase64(data.lyric)
        if (lyric.isBlank()) return null

        return lyric to decodeIfBase64(data.trans)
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
