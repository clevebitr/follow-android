package dev.follow.tv.net

import dev.follow.tv.core.LrcParser
import dev.follow.tv.core.LyricCandidate
import dev.follow.tv.core.LyricQueryBuilder
import dev.follow.tv.core.TvLyricDocument
import dev.follow.tv.core.TvTrack
import dev.follow.tv.storage.TvStorage
import org.json.JSONArray
import org.json.JSONObject
import java.io.UnsupportedEncodingException
import java.net.URLEncoder

/**
 * TV 端歌词仓库。
 *
 * 只处理整行 LRC 与翻译，不实现逐字歌词解析：自动匹配按“本地缓存 → 查询词 →
 * 网易云 → QQ 音乐”的顺序尝试，单个来源失败不影响其它来源。
 * 所有方法同步阻塞，由调用方在后台线程执行。
 */
class LyricsRepository(private val storage: TvStorage) {

    private val neteaseSearchLock = Any()
    private var lastNeteaseSearchAtMs = 0L

    /**
     * 自动匹配歌词：已有本地缓存直接返回，否则按曲目信息检索并校验时长。
     * [writeCache] 为真时把新匹配结果写入缓存；由调用方统一写入时传假。匹配失败返回 null。
     */
    fun autoMatch(track: TvTrack, writeCache: Boolean = true): TvLyricDocument? = try {
        storage.readLyrics(track.id) ?: matchFromProviders(track, writeCache)
    } catch (error: Exception) {
        null
    }

    /** 同时搜索网易云与 QQ 音乐并合并候选；单个来源失败不影响另一个来源，全部失败返回空列表。 */
    fun searchCandidates(term: String, limit: Int = 8): List<LyricCandidate> {
        if (term.isBlank()) return emptyList()
        val safeLimit = limit.coerceAtLeast(1)
        val result = ArrayList<LyricCandidate>()
        val netease = try {
            searchNetease(term, safeLimit)
        } catch (error: Exception) {
            emptyList()
        }
        result.addAll(netease)
        val qq = try {
            searchQq(term, safeLimit)
        } catch (error: Exception) {
            emptyList()
        }
        result.addAll(qq)
        return result
    }

    /** 按候选来源拉取整行歌词并合并翻译；失败返回 null。 */
    fun load(candidate: LyricCandidate): TvLyricDocument? {
        if (candidate.id.isBlank()) return null
        return try {
            when (normalizeProvider(candidate.provider)) {
                PROVIDER_NETEASE -> fetchNeteaseLyrics(candidate.id)
                PROVIDER_QQ -> fetchQqLyrics(candidate.id)
                else -> null
            }
        } catch (error: Exception) {
            null
        }
    }

    /** 补全候选封面；网易云缺封面时按歌曲 id 查询详情，返回升级为 https 的地址。 */
    fun coverFor(candidate: LyricCandidate): String? {
        val existing = secureImageUrl(candidate.coverUrl)
        if (existing != null) return existing
        if (normalizeProvider(candidate.provider) != PROVIDER_NETEASE) return null
        val fetched = try {
            fetchNeteaseCover(candidate.id)
        } catch (error: Exception) {
            null
        }
        return secureImageUrl(fetched)
    }

    private fun matchFromProviders(track: TvTrack, writeCache: Boolean): TvLyricDocument? {
        for (term in LyricQueryBuilder.terms(track.title, track.artist)) {
            val matched = matchWithProvider(searchNetease(term, MATCH_SEARCH_LIMIT), track)
                ?: matchWithProvider(searchQq(term, MATCH_SEARCH_LIMIT), track)
            if (matched != null) {
                if (writeCache) storage.writeLyrics(track.id, matched)
                return matched
            }
        }
        return null
    }

    private fun matchWithProvider(candidates: List<LyricCandidate>, track: TvTrack): TvLyricDocument? {
        val best = pickBest(candidates, track) ?: return null
        val document = load(best) ?: return null
        return document.takeIf { isUsable(it, track) }
    }

    private fun searchNetease(term: String, limit: Int): List<LyricCandidate> {
        val primary = try {
            fetchNeteaseSearch(NETEASE_SEARCH_PRIMARY, term, limit)
        } catch (error: Exception) {
            null
        }
        if (primary != null) return primary
        return try {
            fetchNeteaseSearch(NETEASE_SEARCH_FALLBACK, term, limit)
        } catch (error: Exception) {
            emptyList()
        }
    }

    private fun fetchNeteaseSearch(path: String, term: String, limit: Int): List<LyricCandidate> {
        val url = "$path?csrf_token=&s=${encodeQuery(term)}&type=1&limit=$limit&offset=0"
        val response = throttleNeteaseSearch {
            HttpLite.get(url, mapOf("Referer" to NETEASE_REFERER))
        }
        if (response.code !in 200..299) {
            throw IllegalStateException("网易云搜索返回 HTTP ${response.code}")
        }
        val root = JSONObject(response.body)
        val code = root.optInt("code", 200)
        if (code != 200) {
            val message = root.text("message").ifBlank { root.text("msg") }
                .ifBlank { "网易云搜索失败（code=$code）" }
            throw IllegalStateException(message)
        }
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        return parseNeteaseSongs(songs)
    }

    /** 网易云搜索按固定间隔串行发送，避免连续搜索集中触发限流。 */
    private fun <T> throttleNeteaseSearch(block: () -> T): T = synchronized(neteaseSearchLock) {
        val elapsed = System.currentTimeMillis() - lastNeteaseSearchAtMs
        if (elapsed in 0L until NETEASE_SEARCH_INTERVAL_MS) {
            try {
                Thread.sleep(NETEASE_SEARCH_INTERVAL_MS - elapsed)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        lastNeteaseSearchAtMs = System.currentTimeMillis()
        block()
    }

    private fun parseNeteaseSongs(songs: JSONArray): List<LyricCandidate> {
        val result = ArrayList<LyricCandidate>(songs.length())
        for (index in 0 until songs.length()) {
            val song = songs.optJSONObject(index) ?: continue
            val id = song.optLong("id", 0L)
            val title = song.text("name")
            if (id <= 0L || title.isBlank()) continue

            // 曲库搜索使用新字段名 dt / ar / al，旧搜索接口使用 duration / artists / album。
            val newDuration = song.optLong("dt", 0L)
            val oldDuration = song.optLong("duration", 0L)
            val durationMs = (if (newDuration > 0L) newDuration else oldDuration).coerceAtLeast(0L)
            val album = song.optJSONObject("al") ?: song.optJSONObject("album")
            val artists = song.optJSONArray("ar") ?: song.optJSONArray("artists")
            result += LyricCandidate(
                provider = PROVIDER_NETEASE,
                id = id.toString(),
                title = title,
                artist = joinNames(artists),
                durationMs = durationMs,
                album = album?.text("name").orEmpty(),
                coverUrl = secureImageUrl(album?.text("picUrl")).orEmpty(),
            )
        }
        return result
    }

    private fun searchQq(term: String, limit: Int): List<LyricCandidate> {
        return try {
            val url = "$QQ_SEARCH?w=${encodeQuery(term)}&format=json&n=$limit&p=1&cr=1&new_json=1"
            val response = HttpLite.get(url, mapOf("Referer" to QQ_REFERER))
            if (response.code !in 200..299) return emptyList()
            val root = JSONObject(stripJsonp(response.body))
            val list = root.optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("list")
                ?: return emptyList()
            parseQqSongs(list)
        } catch (error: Exception) {
            emptyList()
        }
    }

    private fun parseQqSongs(list: JSONArray): List<LyricCandidate> {
        val result = ArrayList<LyricCandidate>(list.length())
        for (index in 0 until list.length()) {
            val song = list.optJSONObject(index) ?: continue
            // 带 new_json=1 时字段是 mid / name / album.*，旧接口字段是 songmid / songname / albummid。
            val mid = song.text("mid").ifBlank { song.text("songmid") }
            val title = song.text("name").ifBlank { song.text("songname") }
            if (mid.isBlank() || title.isBlank()) continue

            val interval = song.optLong("interval", 0L).coerceAtLeast(0L)
            val album = song.optJSONObject("album")
            val albumMid = album?.text("mid").orEmpty().ifBlank { song.text("albummid") }
            val albumName = album?.text("name").orEmpty().ifBlank { song.text("albumname") }
            val coverUrl = if (albumMid.isBlank()) "" else "$QQ_COVER_PREFIX$albumMid.jpg"
            result += LyricCandidate(
                provider = PROVIDER_QQ,
                id = mid,
                title = title,
                artist = joinNames(song.optJSONArray("singer")),
                durationMs = interval * 1000L,
                album = albumName,
                coverUrl = coverUrl,
            )
        }
        return result
    }

    private fun fetchNeteaseLyrics(songId: String): TvLyricDocument? {
        val url = "$NETEASE_API/song/lyric/v1?id=${encodeQuery(songId)}&lv=-1&kv=-1&tv=-1"
        val response = HttpLite.get(url, mapOf("Referer" to NETEASE_REFERER))
        if (response.code !in 200..299) return null
        val root = JSONObject(response.body)
        val raw = root.optJSONObject("lrc")?.text("lyric").orEmpty()
        if (raw.isBlank()) return null
        val document = LrcParser.parse(raw, LABEL_NETEASE)
        if (document.lines.isEmpty()) return null
        val translation = root.optJSONObject("tlyric")?.text("lyric").orEmpty()
        return attachTranslation(document, translation)
    }

    private fun fetchQqLyrics(songMid: String): TvLyricDocument? {
        parseQqLyrics(fetchQqPlainLyric(songMid))?.let { return it }
        return parseQqLyrics(fetchQqMusicuLyric(songMid))
    }

    private fun parseQqLyrics(source: Pair<String, String>?): TvLyricDocument? {
        if (source == null) return null
        // QQ 返回的歌词与翻译可能带 HTML 实体，先还原再交给解析器。
        val raw = unescapeHtml(source.first)
        if (raw.isBlank()) return null
        val document = LrcParser.parse(raw, LABEL_QQ)
        if (document.lines.isEmpty()) return null
        return attachTranslation(document, unescapeHtml(source.second))
    }

    private fun fetchQqPlainLyric(songMid: String): Pair<String, String>? {
        val url = "$QQ_LYRIC?songmid=${encodeQuery(songMid)}&format=json&nobase64=1"
        val response = try {
            HttpLite.get(url, mapOf("Referer" to QQ_REFERER))
        } catch (error: Exception) {
            return null
        }
        if (response.code !in 200..299) return null
        val root = try {
            JSONObject(stripJsonp(response.body))
        } catch (error: Exception) {
            return null
        }
        if (root.optInt("code", 0) != 0) return null
        val lyric = root.text("lyric")
        if (lyric.isBlank()) return null
        return lyric to root.text("trans")
    }

    private fun fetchQqMusicuLyric(songMid: String): Pair<String, String>? {
        val payload = JSONObject().apply {
            put("comm", JSONObject().apply {
                put("ct", 24)
                put("cv", 0)
            })
            put("req", JSONObject().apply {
                put("module", "music.musichallSong.PlayLyricInfo")
                put("method", "GetPlayLyricInfo")
                put("param", JSONObject().apply {
                    put("songMID", songMid)
                    put("songID", 0)
                    put("crypt", 0)
                    put("lrc_t", 0)
                    put("qrc", 0)
                    put("trans", 1)
                })
            })
        }.toString()
        val headers = mapOf("Referer" to QQ_REFERER, "Origin" to QQ_ORIGIN)
        val response = try {
            HttpLite.postJson(QQ_MUSICU, payload, headers)
        } catch (error: Exception) {
            return null
        }
        if (response.code !in 200..299) return null
        val root = try {
            JSONObject(stripJsonp(response.body))
        } catch (error: Exception) {
            return null
        }
        val data = root.optJSONObject("req")?.optJSONObject("data") ?: return null
        val lyric = data.text("lyric")
        if (lyric.isBlank()) return null
        return lyric to data.text("trans")
    }

    private fun fetchNeteaseCover(songId: String): String? {
        val id = songId.trim()
        if (id.isEmpty()) return null
        val url = "$NETEASE_API/song/detail/?ids=%5B${encodeQuery(id)}%5D"
        val response = HttpLite.get(url, mapOf("Referer" to NETEASE_REFERER))
        if (response.code !in 200..299) return null
        val root = JSONObject(response.body)
        val songs = root.optJSONArray("songs")
            ?: root.optJSONObject("result")?.optJSONArray("songs")
            ?: return null
        for (index in 0 until songs.length()) {
            val album = songs.optJSONObject(index)?.optJSONObject("album") ?: continue
            val picUrl = album.text("picUrl")
            if (picUrl.isNotBlank()) return secureImageUrl(picUrl)
        }
        return null
    }

    private fun attachTranslation(document: TvLyricDocument, rawTranslation: String): TvLyricDocument {
        if (rawTranslation.isBlank()) return document
        val translation = LrcParser.parseTranslation(rawTranslation)
        if (translation.isEmpty()) return document
        return document.copy(lines = LrcParser.attachTranslation(document.lines, translation))
    }

    private fun pickBest(candidates: List<LyricCandidate>, track: TvTrack): LyricCandidate? {
        if (candidates.isEmpty()) return null
        return candidates.maxByOrNull { score(it, track) }
    }

    private fun score(candidate: LyricCandidate, track: TvTrack): Double {
        val titleScore = titleSimilarity(candidate.title, track.title)
        val durationScore = when {
            candidate.durationMs <= 0L || track.durationMs <= 0L -> 0.0
            else -> {
                val diff = kotlin.math.abs(candidate.durationMs - track.durationMs)
                (1.0 - diff / 30_000.0).coerceIn(-1.0, 1.0)
            }
        }
        return titleScore * 2.0 + durationScore
    }

    private fun titleSimilarity(left: String, right: String): Double {
        val a = normalizeTitle(left)
        val b = normalizeTitle(right)
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        if (a.contains(b) || b.contains(a)) return 0.75
        return 0.0
    }

    private fun normalizeTitle(text: String): String =
        text.lowercase().replace(NORMALIZE_PUNCTUATION, "")

    /** 歌词行数少于 4，或末行结束时间与曲目时长相差超过 20 秒与时长的两成中的较大值时，视为不匹配。 */
    private fun isUsable(document: TvLyricDocument, track: TvTrack): Boolean {
        if (document.lines.size < 4) return false
        if (track.durationMs <= 0L) return true
        val endMs = document.lines.lastOrNull()?.endMs ?: 0L
        val diff = kotlin.math.abs(endMs - track.durationMs)
        return diff <= maxOf(20_000L, (track.durationMs * 0.2).toLong())
    }

    private fun joinNames(array: JSONArray?): String {
        if (array == null) return ""
        val names = ArrayList<String>()
        for (index in 0 until array.length()) {
            val name = array.optJSONObject(index)?.text("name").orEmpty()
            if (name.isNotBlank()) names += name
        }
        return names.joinToString("/")
    }

    private fun normalizeProvider(provider: String): String = when (provider.trim().lowercase()) {
        PROVIDER_NETEASE, "neteasecloudmusic" -> PROVIDER_NETEASE
        PROVIDER_QQ, "qqmusic" -> PROVIDER_QQ
        else -> provider.trim().lowercase()
    }

    private fun secureImageUrl(url: String?): String? {
        val value = url?.trim().orEmpty()
        if (value.isEmpty() || value == "null") return null
        return when {
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://", ignoreCase = true) -> "https://" + value.substring(7)
            else -> value
        }
    }

    private fun encodeQuery(value: String): String = try {
        URLEncoder.encode(value, "UTF-8")
    } catch (error: UnsupportedEncodingException) {
        value
    }

    private fun stripJsonp(body: String): String {
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        return if (start >= 0 && end > start) body.substring(start, end + 1) else body
    }

    private fun unescapeHtml(text: String): String {
        if (text.isEmpty() || text.indexOf('&') < 0) return text
        val builder = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (ch == '&') {
                val semi = text.indexOf(';', index + 1)
                if (semi > index && semi - index <= 10) {
                    val entity = text.substring(index, semi + 1)
                    val decoded = decodeEntity(entity)
                    if (decoded != null) {
                        builder.append(decoded)
                        index = semi + 1
                        continue
                    }
                }
            }
            builder.append(ch)
            index++
        }
        return builder.toString()
    }

    private fun decodeEntity(entity: String): String? {
        if (entity.startsWith("&#x", ignoreCase = true)) {
            val code = entity.substring(3, entity.length - 1).toIntOrNull(16) ?: return null
            return if (code in 0..0xFFFF) code.toChar().toString() else null
        }
        if (entity.startsWith("&#")) {
            val code = entity.substring(2, entity.length - 1).toIntOrNull() ?: return null
            return if (code in 0..0xFFFF) code.toChar().toString() else null
        }
        return when (entity) {
            "&amp;" -> "&"
            "&lt;" -> "<"
            "&gt;" -> ">"
            "&quot;" -> "\""
            "&apos;" -> "'"
            "&nbsp;" -> " "
            else -> null
        }
    }

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key, "")

    private companion object {
        const val PROVIDER_NETEASE = "netease"
        const val PROVIDER_QQ = "qq"
        const val LABEL_NETEASE = "网易云"
        const val LABEL_QQ = "QQ 音乐"
        const val NETEASE_REFERER = "https://music.163.com/"
        const val QQ_REFERER = "https://y.qq.com/"
        const val QQ_ORIGIN = "https://y.qq.com"
        const val NETEASE_API = "https://music.163.com/api"
        const val NETEASE_SEARCH_PRIMARY = "https://music.163.com/api/cloudsearch/pc"
        const val NETEASE_SEARCH_FALLBACK = "https://music.163.com/api/search/get"
        const val QQ_SEARCH = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp"
        const val QQ_LYRIC = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg"
        const val QQ_MUSICU = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        const val QQ_COVER_PREFIX = "https://y.gtimg.cn/music/photo_new/T002R300x300M000"
        const val NETEASE_SEARCH_INTERVAL_MS = 400L
        const val MATCH_SEARCH_LIMIT = 6
        val NORMALIZE_PUNCTUATION = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’()（）\[\]【】]""")
    }
}
