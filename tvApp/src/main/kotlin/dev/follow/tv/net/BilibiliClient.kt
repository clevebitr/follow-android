package dev.follow.tv.net

import dev.follow.tv.core.BilibiliLinks
import dev.follow.tv.core.TvTrack
import org.json.JSONArray
import org.json.JSONObject

/** 哔哩哔哩解析失败时抛出，`message` 直接用于界面提示。 */
class ResolveException(message: String) : Exception(message)

/**
 * 哔哩哔哩视频解析。
 *
 * 依次请求视频信息、播放地址与字幕列表，选出一条可直接播放的音频地址。
 * 音轨地址由接口临时签发并与来源页绑定，播放或缓存下载时必须携带 Referer。
 */
object BilibiliClient {

    private const val API = "https://api.bilibili.com"
    private const val REFERER = "https://www.bilibili.com/"

    private val PAGE_INDEX_PATTERN = Regex("""[?&]p=(\d+)""")

    /** 可选登录 Cookie，默认空；注入后接口会返回更高音质档位。 */
    @Volatile
    var cookie: String = ""

    /** 解析结果；[subtitleUrl] 为站内字幕地址，取不到时为 null。 */
    data class Resolved(
        val track: TvTrack,
        val audioUrl: String,
        val subtitleUrl: String? = null,
    )

    private data class AudioTrack(
        val url: String,
        val bandwidth: Long,
        val codecs: String,
        val mimeType: String,
    )

    /** 解析分享文案、视频链接或 BV/av 号；失败时抛出 [ResolveException]。 */
    fun resolve(rawInput: String): Resolved {
        val direct = BilibiliLinks.parseVideoId(rawInput)
        val videoId = direct
            ?: BilibiliLinks.parseVideoId(followShortLink(rawInput))
            ?: throw ResolveException(noVideoMessage(rawInput))

        val view = fetchView(videoId)
        val page = selectPage(view, parsePageIndex(rawInput) ?: 1)
        val cid = page?.optLong("cid", 0L)?.takeIf { it > 0L } ?: view.optLong("cid", 0L)
        if (cid <= 0L) throw ResolveException("接口没有返回 cid")

        val playData = fetchPlayUrl(videoId, cid)
        val audioUrl = pickAudio(playData)
            ?: throw ResolveException("接口没有给出可用音轨，可能是会员或地区限制")

        val pageDuration = page?.optLong("duration", 0L) ?: 0L
        val viewDuration = view.optLong("duration", 0L)
        val dashDuration = playData.optJSONObject("dash")?.optLong("duration", 0L) ?: 0L
        val durationMs = when {
            dashDuration > 0L -> dashDuration * 1000L
            pageDuration > 0L -> pageDuration * 1000L
            viewDuration > 0L -> viewDuration * 1000L
            else -> 0L
        }

        val pageCount = view.optJSONArray("pages")?.length() ?: 0
        val pagePart = page?.text("part").orEmpty()
        val title = if (pageCount > 1 && pagePart.isNotBlank()) pagePart else view.text("title")
        val owner = view.optJSONObject("owner")?.text("name").orEmpty()

        val viewBvid = view.text("bvid").trim()
        val effectiveBvid = viewBvid.ifBlank { videoId.asBvid().orEmpty() }
        val pageKey = effectiveBvid.ifBlank { videoId.asCacheKey() }
        val pageUrl = "https://www.bilibili.com/video/$pageKey?cid=$cid"
        val trackId = effectiveBvid.ifBlank { videoId.asCacheKey() }

        val track = TvTrack(
            id = trackId,
            bvid = effectiveBvid.ifBlank { null },
            pageUrl = pageUrl,
            title = title.ifBlank { "未命名曲目" },
            artist = owner,
            coverUrl = normalizeCover(view.text("pic")),
            durationMs = durationMs,
            addedAtMs = 0L,
        )

        return Resolved(
            track = track,
            audioUrl = audioUrl,
            subtitleUrl = fetchSubtitleUrl(videoId, cid),
        )
    }

    private fun fetchView(videoId: BilibiliLinks.VideoId): JSONObject {
        val query = when (videoId) {
            is BilibiliLinks.VideoId.ByBvid -> "bvid=${videoId.bvid}"
            is BilibiliLinks.VideoId.ByAid -> "aid=${videoId.aid}"
        }
        return fetchData("$API/x/web-interface/view?$query", "返回里没有视频信息")
    }

    private fun fetchPlayUrl(videoId: BilibiliLinks.VideoId, cid: Long): JSONObject {
        val query = when (videoId) {
            is BilibiliLinks.VideoId.ByBvid -> "bvid=${videoId.bvid}"
            is BilibiliLinks.VideoId.ByAid -> "avid=${videoId.aid}"
        }
        return fetchData(
            "$API/x/player/playurl?$query&cid=$cid&fnval=4048&fourk=1",
            "返回里没有播放信息",
        )
    }

    private fun fetchSubtitleUrl(videoId: BilibiliLinks.VideoId, cid: Long): String? {
        val query = when (videoId) {
            is BilibiliLinks.VideoId.ByBvid -> "bvid=${videoId.bvid}"
            is BilibiliLinks.VideoId.ByAid -> "aid=${videoId.aid}"
        }
        val body = try {
            biliGet("$API/x/player/v2?$query&cid=$cid")
        } catch (error: Exception) {
            return null
        }
        return try {
            val root = JSONObject(body)
            if (root.optInt("code", -1) != 0) return null
            val subtitles = root.optJSONObject("data")
                ?.optJSONObject("subtitle")
                ?.optJSONArray("subtitles")
                ?: return null
            var fallback: String? = null
            for (index in 0 until subtitles.length()) {
                val item = subtitles.optJSONObject(index) ?: continue
                val raw = item.text("subtitle_url").trim()
                if (raw.isEmpty()) continue
                val url = if (raw.startsWith("//")) "https:$raw" else raw
                if (item.text("lan").startsWith("zh")) return url
                if (fallback == null) fallback = url
            }
            fallback
        } catch (error: Exception) {
            null
        }
    }

    private fun fetchData(url: String, missingMessage: String): JSONObject {
        val body = biliGet(url)
        val root = try {
            JSONObject(body)
        } catch (error: Exception) {
            throw ResolveException("哔哩哔哩返回内容无法解析")
        }
        val code = root.optInt("code", -1)
        if (code != 0) {
            val detail = root.text("message").ifBlank { "无说明" }
            throw ResolveException("哔哩哔哩接口返回 $code：$detail")
        }
        return root.optJSONObject("data") ?: throw ResolveException(missingMessage)
    }

    private fun biliGet(url: String): String {
        val response = try {
            HttpLite.get(url, bilibiliHeaders())
        } catch (error: HttpLiteException) {
            throw ResolveException(error.message ?: "请求哔哩哔哩失败")
        }
        if (response.code !in 200..299) {
            throw ResolveException("哔哩哔哩接口返回 HTTP ${response.code}")
        }
        return response.body
    }

    private fun bilibiliHeaders(): Map<String, String> {
        val current = cookie
        return if (current.isBlank()) {
            mapOf("Referer" to REFERER)
        } else {
            mapOf("Referer" to REFERER, "Cookie" to current)
        }
    }

    /**
     * 选择音轨：优先 AAC 与 FLAC，再取带宽最高的一条。
     *
     * 杜比（ec-3）在 TV 端解码器上兼容性差，存在其它编码时不选它；没有 dash 时退回 durl。
     */
    private fun pickAudio(playData: JSONObject): String? {
        val dash = playData.optJSONObject("dash")
        if (dash != null) {
            val candidates = ArrayList<AudioTrack>()
            collectAudio(dash.optJSONArray("audio"), candidates)
            val flac = dash.optJSONObject("flac")
            if (flac != null) {
                collectAudio(flac.optJSONObject("audio"), candidates)
                collectAudio(flac.optJSONArray("audio"), candidates)
            }
            if (candidates.isNotEmpty()) {
                val preferred = candidates.filter { isPreferredAudio(it.codecs, it.mimeType) }
                val pool = if (preferred.isNotEmpty()) preferred else candidates
                return pool.maxByOrNull { it.bandwidth }?.url
            }
        }
        return playData.optJSONArray("durl")?.optJSONObject(0)?.text("url")?.takeIf { it.isNotBlank() }
    }

    private fun collectAudio(array: JSONArray?, target: MutableList<AudioTrack>) {
        if (array == null) return
        for (index in 0 until array.length()) {
            collectAudio(array.optJSONObject(index), target)
        }
    }

    private fun collectAudio(obj: JSONObject?, target: MutableList<AudioTrack>) {
        if (obj == null) return
        val url = obj.text("baseUrl").ifBlank { obj.text("base_url") }.ifBlank { obj.text("url") }
        if (url.isBlank()) return
        target += AudioTrack(
            url = url,
            bandwidth = obj.optLong("bandwidth", 0L),
            codecs = obj.text("codecs"),
            mimeType = obj.text("mimeType").ifBlank { obj.text("mime_type") },
        )
    }

    private fun isPreferredAudio(codecs: String, mimeType: String): Boolean =
        codecs.startsWith("mp4a", ignoreCase = true) ||
            codecs.startsWith("flac", ignoreCase = true) ||
            mimeType.contains("flac", ignoreCase = true)

    private fun selectPage(view: JSONObject, pageIndex: Int): JSONObject? {
        val pages = view.optJSONArray("pages") ?: return null
        val index = pageIndex.coerceAtLeast(1) - 1
        if (index >= pages.length()) return null
        return pages.optJSONObject(index)
    }

    /** 跟随短链跳转，把 b23.tv 短链还原为带 BV 号的页面链接。 */
    private fun followShortLink(rawInput: String): String {
        val url = BilibiliLinks.findUrl(rawInput) ?: return rawInput
        if (!BilibiliLinks.isShortLink(url)) return rawInput
        val finalUrl = try {
            HttpLite.resolveRedirect(url)
        } catch (error: Exception) {
            url
        }
        return "$rawInput $finalUrl"
    }

    /** 解析不到视频号时的说明，按输入形态区分失效短链、番剧与动态等不支持的类型。 */
    private fun noVideoMessage(rawInput: String): String {
        val url = BilibiliLinks.findUrl(rawInput)
            ?: return "没有识别到链接，请粘贴完整的分享内容或 BV 号"

        return when {
            BilibiliLinks.isShortLink(url) ->
                "短链没有跳到视频页，可能已失效或分享的是动态、专栏"
            url.contains("/bangumi/") || url.contains("/cheese/") ->
                "番剧与课堂视频暂不支持，请分享普通投稿视频"
            url.contains("/live/") ->
                "直播链接暂不支持，请分享投稿视频"
            url.contains("bilibili.com") ->
                "链接里没有 BV 号，请打开视频页后复制链接"
            else ->
                "暂不支持该链接，请粘贴哔哩哔哩视频页链接"
        }
    }

    private fun parsePageIndex(text: String): Int? =
        PAGE_INDEX_PATTERN.find(text)?.groupValues?.get(1)?.toIntOrNull()

    private fun normalizeCover(pic: String): String? {
        val value = pic.trim()
        if (value.isEmpty()) return null
        return when {
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://") -> "https://" + value.substring(7)
            else -> value
        }
    }

    private fun BilibiliLinks.VideoId.asBvid(): String? = when (this) {
        is BilibiliLinks.VideoId.ByBvid -> bvid
        is BilibiliLinks.VideoId.ByAid -> null
    }

    private fun BilibiliLinks.VideoId.asCacheKey(): String = when (this) {
        is BilibiliLinks.VideoId.ByBvid -> bvid
        is BilibiliLinks.VideoId.ByAid -> "av$aid"
    }

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key, "")
}
