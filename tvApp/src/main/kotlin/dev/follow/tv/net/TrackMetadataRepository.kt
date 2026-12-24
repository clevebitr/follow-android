package dev.follow.tv.net

import dev.follow.tv.core.ArtistNames
import dev.follow.tv.core.LyricCandidate
import dev.follow.tv.core.LyricQueryBuilder
import dev.follow.tv.core.TvMusicMetadata
import dev.follow.tv.core.TvTrack
import dev.follow.tv.core.nameMatches
import dev.follow.tv.core.normalizeMatchText
import org.json.JSONArray
import org.json.JSONObject
import java.io.UnsupportedEncodingException
import java.net.URLEncoder
import kotlin.math.abs

/**
 * TV 端音乐标签获取。
 *
 * 先按标题与作者搜索网易云和 QQ 音乐候选，选中匹配条目后读取网易云音乐百科与 QQ 详情，
 * 合并曲风、标签、BPM 与语种；所有请求同步阻塞，由调用方在后台线程执行。
 */
class TrackMetadataRepository(private val lyricsRepository: LyricsRepository) {

    fun fetch(track: TvTrack): TvMusicMetadata? {
        var netease: TvMusicMetadata? = null
        var qq: TvMusicMetadata? = null
        for (term in LyricQueryBuilder.terms(track.title, track.artist).take(3)) {
            val candidates = runCatching { lyricsRepository.searchCandidates(term, 8) }
                .getOrDefault(emptyList())
            val neteaseCandidate = pickBest(candidates.filter { it.provider == PROVIDER_NETEASE }, track)
            if (neteaseCandidate != null && netease?.isComplete != true) {
                netease = runCatching { fetchNeteaseWiki(neteaseCandidate.id) }.getOrNull() ?: netease
            }
            if (netease?.isComplete == true) return netease
            val qqCandidate = pickBest(candidates.filter { it.provider == PROVIDER_QQ }, track)
            if (qqCandidate != null && qq?.isComplete != true) {
                qq = runCatching { fetchQqDetail(qqCandidate.id) }.getOrNull() ?: qq
            }
            val merged = merge(netease, qq)
            if (merged != null) return merged
        }
        return merge(netease, qq)
    }

    private fun fetchNeteaseWiki(songId: String): TvMusicMetadata? {
        val url = "$NETEASE_WIKI?songId=${encodeQuery(songId)}"
        val response = HttpLite.get(url, mapOf("Referer" to NETEASE_REFERER))
        if (response.code !in 200..299) return null
        return TrackMetadataParser.parseNeteaseWiki(response.body)
    }

    private fun fetchQqDetail(songMid: String): TvMusicMetadata? {
        val payload = buildString {
            append("{\"comm\":{\"ct\":24,\"cv\":0},\"req\":{")
            append("\"module\":\"music.pf_song_detail_svr\",")
            append("\"method\":\"get_song_detail_yqq\",")
            append("\"param\":{\"song_mid\":\"")
            append(escapeJson(songMid))
            append("\"}}}")
        }
        val response = HttpLite.postJson(
            QQ_DETAIL,
            payload,
            mapOf("Referer" to QQ_REFERER, "Origin" to QQ_ORIGIN),
        )
        if (response.code !in 200..299) return null
        return TrackMetadataParser.parseQqDetail(response.body)
    }

    private fun pickBest(candidates: List<LyricCandidate>, track: TvTrack): LyricCandidate? {
        if (candidates.isEmpty()) return null
        val targetTitle = normalizeMatchText(track.title)
        if (targetTitle.isEmpty()) return null
        val trackArtists = track.artists.filter { it.isNotBlank() }
        return candidates.mapNotNull { candidate ->
            val candidateTitle = normalizeMatchText(candidate.title)
            if (candidateTitle.isEmpty()) return@mapNotNull null
            val titleScore = when {
                candidateTitle == targetTitle -> 1.0
                candidateTitle.contains(targetTitle) || targetTitle.contains(candidateTitle) -> 0.7
                else -> return@mapNotNull null
            }
            val durationScore = if (candidate.durationMs > 0L && track.durationMs > 0L) {
                val diff = abs(candidate.durationMs - track.durationMs)
                if (diff > 12_000L) return@mapNotNull null
                1.0 - diff / 12_000.0
            } else {
                0.5
            }
            val candidateArtists = ArtistNames.parse(candidate.artist)
            val artistBonus = if (trackArtists.any { local ->
                    candidateArtists.any { remote -> nameMatches(local, remote) }
                }
            ) 0.4 else 0.0
            candidate to (titleScore * 2.0 + durationScore + artistBonus)
        }.maxByOrNull { it.second }?.first
    }

    private fun merge(netease: TvMusicMetadata?, qq: TvMusicMetadata?): TvMusicMetadata? {
        if (netease == null && qq == null) return null
        return TvMusicMetadata(
            genres = netease?.genres?.takeIf { it.isNotEmpty() } ?: qq?.genres.orEmpty(),
            tags = netease?.tags?.takeIf { it.isNotEmpty() } ?: qq?.tags.orEmpty(),
            bpm = netease?.bpm?.takeIf { it > 0 } ?: qq?.bpm ?: 0,
            language = netease?.language?.takeIf { it.isNotBlank() } ?: qq?.language.orEmpty(),
        ).takeIf { it.hasAny }
    }

    private fun encodeQuery(value: String): String = try {
        URLEncoder.encode(value, "UTF-8")
    } catch (error: UnsupportedEncodingException) {
        value
    }

    private fun escapeJson(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")

    private companion object {
        const val PROVIDER_NETEASE = "netease"
        const val PROVIDER_QQ = "qq"
        const val NETEASE_REFERER = "https://music.163.com/"
        const val QQ_REFERER = "https://y.qq.com/"
        const val QQ_ORIGIN = "https://y.qq.com"
        const val NETEASE_WIKI = "https://music.163.com/api/song/play/about/block/page"
        const val QQ_DETAIL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
    }
}

/** 音乐标签接口的离线解析逻辑，单独拆出便于单元测试。 */
internal object TrackMetadataParser {

    fun parseNeteaseWiki(body: String): TvMusicMetadata? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val blocks = root.optJSONObject("data")?.optJSONArray("blocks") ?: return null
        var basic: JSONObject? = null
        for (index in 0 until blocks.length()) {
            val block = blocks.optJSONObject(index) ?: continue
            if (block.text("code") == "SONG_PLAY_ABOUT_SONG_BASIC") {
                basic = block
                break
            }
            if (basic == null && hasCreative(block.optJSONArray("creatives"), "songTag")) {
                basic = block
            }
        }
        val creatives = basic?.optJSONArray("creatives") ?: return null
        val genres = mutableListOf<String>()
        val tags = mutableListOf<String>()
        var bpm = 0
        var language = ""
        for (index in 0 until creatives.length()) {
            val creative = creatives.optJSONObject(index) ?: continue
            when (creative.text("creativeType")) {
                "songTag" -> genres += resourceTitles(creative)
                "songBizTag" -> tags += resourceTitles(creative)
                "language" -> if (language.isBlank()) language = firstTextLink(creative)
                "bpm" -> if (bpm <= 0) bpm = firstTextLink(creative).trim().toIntOrNull()?.takeIf { it > 0 } ?: 0
            }
        }
        return TvMusicMetadata(
            genres = genres.distinct(),
            tags = tags.distinct(),
            bpm = bpm,
            language = language,
        ).takeIf { it.hasAny }
    }

    fun parseQqDetail(body: String): TvMusicMetadata? {
        val root = runCatching { JSONObject(stripJsonp(body)) }.getOrNull() ?: return null
        val data = root.optJSONObject("req")?.optJSONObject("data") ?: return null
        val info = data.optJSONObject("info")
        val genres = contentValues(info?.optJSONObject("genre")?.optJSONArray("content")).distinct()
        val language = contentValues(info?.optJSONObject("lan")?.optJSONArray("content"))
            .firstOrNull { it.isNotBlank() }.orEmpty()
        val bpm = data.optJSONObject("track_info")?.optInt("bpm", 0)?.takeIf { it > 0 } ?: 0
        return TvMusicMetadata(
            genres = genres,
            bpm = bpm,
            language = language,
        ).takeIf { it.hasAny }
    }

    private fun hasCreative(creatives: JSONArray?, type: String): Boolean {
        if (creatives == null) return false
        for (index in 0 until creatives.length()) {
            if (creatives.optJSONObject(index)?.text("creativeType") == type) return true
        }
        return false
    }

    private fun resourceTitles(creative: JSONObject): List<String> {
        val resources = creative.optJSONArray("resources") ?: return emptyList()
        val result = mutableListOf<String>()
        for (index in 0 until resources.length()) {
            val title = resources.optJSONObject(index)
                ?.optJSONObject("uiElement")
                ?.optJSONObject("mainTitle")
                ?.text("title")
                .orEmpty()
                .trim()
            if (title.isNotEmpty()) result += title
        }
        return result
    }

    private fun firstTextLink(creative: JSONObject): String {
        val links = creative.optJSONObject("uiElement")?.optJSONArray("textLinks") ?: return ""
        for (index in 0 until links.length()) {
            val text = links.optJSONObject(index)?.text("text").orEmpty().trim()
            if (text.isNotEmpty()) return text
        }
        return ""
    }

    private fun contentValues(content: JSONArray?): List<String> {
        if (content == null) return emptyList()
        val result = mutableListOf<String>()
        for (index in 0 until content.length()) {
            val value = content.optJSONObject(index)?.text("value").orEmpty().trim()
            if (value.isNotEmpty()) result += value
        }
        return result
    }

    private fun stripJsonp(body: String): String {
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        return if (start >= 0 && end > start) body.substring(start, end + 1) else body
    }

    private fun JSONObject.text(key: String): String =
        if (isNull(key)) "" else optString(key, "")
}
