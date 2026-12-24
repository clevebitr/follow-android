package dev.follow.music.net

import dev.follow.music.core.BilibiliLinks
import dev.follow.music.core.BilibiliSession
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.ArtistNames
import dev.follow.music.core.Track
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 解析失败时抛出，message 会直接展示给用户。 */
class ResolveException(message: String) : Exception(message)

/**
 * 哔哩哔哩页面与音轨解析。
 *
 * 只做在线播放所需的三步：取视频信息、取播放地址、取字幕列表。
 * 音频地址由接口临时签发并与 Referer 绑定，播放时必须在请求头中携带来源页。
 * 接口是网页端私有实现，可能随时变更，解析失败不应影响应用其他部分。
 */
// 短链需绕过 Ktor 自动跟随取得跳转地址
// agents see: .agents/memories/codes/net-BilibiliApi.md#短链跳转与错误提示
object BilibiliApi {

    private const val API = "https://api.bilibili.com"

    @Serializable
    private data class Envelope<T>(
        val code: Int = -1,
        val message: String = "",
        val data: T? = null,
    )

    @Serializable
    private data class VideoView(
        val bvid: String = "",
        val aid: Long = 0,
        val cid: Long = 0,
        val title: String = "",
        val pic: String = "",
        val duration: Long = 0,
        val desc: String = "",
        val owner: VideoOwner = VideoOwner(),
        val pages: List<VideoPage> = emptyList(),
    )

    @Serializable
    private data class VideoOwner(val name: String = "")

    @Serializable
    private data class VideoPage(
        val cid: Long = 0,
        val page: Int = 0,
        val part: String = "",
        val duration: Long = 0,
    )

    @Serializable
    private data class PlayUrl(
        val dash: Dash? = null,
        val durl: List<Durl> = emptyList(),
    )

    @Serializable
    private data class Dash(
        val duration: Long = 0,
        val audio: List<DashAudio> = emptyList(),
        /** Hi-Res 无损音轨；登录后且视频提供该档位时才返回。 */
        val flac: FlacAudio? = null,
    )

    @Serializable
    private data class FlacAudio(val audio: DashAudio? = null)

    @Serializable
    private data class DashAudio(
        @SerialName("baseUrl") val baseUrl: String = "",
        @SerialName("base_url") val baseUrlAlt: String = "",
        val bandwidth: Long = 0,
        val mimeType: String = "",
        val codecs: String = "",
    ) {
        val url: String get() = baseUrl.ifBlank { baseUrlAlt }
    }

    @Serializable
    private data class Durl(val url: String = "")

    @Serializable
    private data class PlayerV2(val subtitle: SubtitlePack? = null)

    @Serializable
    private data class SubtitlePack(val subtitles: List<SubtitleItem> = emptyList())

    @Serializable
    private data class SubtitleItem(
        @SerialName("lan") val language: String = "",
        @SerialName("lan_doc") val languageLabel: String = "",
        @SerialName("subtitle_url") val url: String = "",
    )

    /** 解析结果。[subtitleUrl] 是站内字幕（CC 字幕）地址，可作为歌词的备选来源。 */
    data class Resolved(
        val playable: PlayableTrack,
        val cid: Long,
        val subtitleUrl: String?,
    )

    suspend fun resolve(rawInput: String): Resolved = withContext(Dispatchers.Default) {
        val direct = BilibiliLinks.parseVideoId(rawInput)
        val videoId = direct
            ?: BilibiliLinks.parseVideoId(followShortLink(rawInput))
            ?: throw ResolveException(noVideoMessage(rawInput))

        val pageIndex = parsePageIndex(rawInput)

        val view = fetchView(videoId)
        val page = view.pages.getOrNull((pageIndex ?: 1) - 1)
        val cid = page?.cid?.takeIf { it > 0 } ?: view.cid
        if (cid <= 0L) throw ResolveException("接口没有返回 cid")

        val play = fetchPlayUrl(videoId, cid)
        val audioUrl = pickAudio(play)
            ?: throw ResolveException("接口没有给出可用音轨，可能是会员或地区限制")

        val durationMs = when {
            play.dash != null && play.dash.duration > 0 -> play.dash.duration * 1000
            page != null && page.duration > 0 -> page.duration * 1000
            view.duration > 0 -> view.duration * 1000
            else -> 0L
        }

        val title = page?.part?.takeIf { view.pages.size > 1 && it.isNotBlank() } ?: view.title

        val track = Track(
            id = view.bvid.ifBlank { videoId.asCacheKey() },
            bvid = view.bvid.ifBlank { videoId.asBvid() },
            pageUrl = view.bvid.asPageUrl(cid),
            title = title.ifBlank { "未命名曲目" },
            artist = view.owner.name,
            artistNames = ArtistNames.parse(view.owner.name),
            coverUrl = normalizeCover(view.pic),
            durationMs = durationMs,
            addedAtMs = 0L,
        )

        val subtitleUrl = fetchSubtitleUrl(videoId, cid)

        Resolved(
            playable = PlayableTrack(track = track, audioUrl = audioUrl),
            cid = cid,
            subtitleUrl = subtitleUrl,
        )
    }

    private suspend fun fetchView(videoId: BilibiliLinks.VideoId): VideoView {
        val query = when (videoId) {
            is BilibiliLinks.VideoId.ByBvid -> "bvid=${videoId.bvid}"
            is BilibiliLinks.VideoId.ByAid -> "aid=${videoId.aid}"
        }
        val envelope: Envelope<VideoView> = biliGet("$API/x/web-interface/view?$query")
        if (envelope.code != 0) {
            throw ResolveException(envelope.describe())
        }
        return envelope.data ?: throw ResolveException("返回里没有视频信息")
    }

    private suspend fun fetchPlayUrl(
        videoId: BilibiliLinks.VideoId,
        cid: Long,
    ): PlayUrl {
        val id = when (videoId) {
            is BilibiliLinks.VideoId.ByBvid -> "bvid=${videoId.bvid}"
            is BilibiliLinks.VideoId.ByAid -> "avid=${videoId.aid}"
        }
        val url = "$API/x/player/playurl?$id&cid=$cid&fnval=4048&fourk=1"
        val envelope: Envelope<PlayUrl> = biliGet(url)
        if (envelope.code != 0) {
            throw ResolveException(envelope.describe())
        }
        return envelope.data ?: throw ResolveException("返回里没有播放信息")
    }

    /**
     * 选择音轨：优先 AAC 与 FLAC，再取带宽最高的一条。
     *
     * 杜比（ec-3）在桌面端 JavaFX 无法解码，有其它编码可用时不选它；
     * 登录后接口会多出 192K 与 Hi-Res 档位，同样按此规则挑选。
     */
    private fun pickAudio(play: PlayUrl): String? {
        val dash = play.dash
        val candidates = (dash?.audio.orEmpty() + listOfNotNull(dash?.flac?.audio))
            .filter { it.url.isNotBlank() }
        if (candidates.isNotEmpty()) {
            val preferred = candidates.filter { audio ->
                val codec = audio.codecs.lowercase()
                codec.startsWith("mp4a") || codec.startsWith("flac") || audio.mimeType.contains("flac", true)
            }
            return (preferred.ifEmpty { candidates }).maxByOrNull { it.bandwidth }?.url
        }
        return play.durl.firstOrNull()?.url?.takeIf { it.isNotBlank() }
    }

    private suspend fun fetchSubtitleUrl(
        videoId: BilibiliLinks.VideoId,
        cid: Long,
    ): String? {
        val query = when (videoId) {
            is BilibiliLinks.VideoId.ByBvid -> "bvid=${videoId.bvid}"
            is BilibiliLinks.VideoId.ByAid -> "aid=${videoId.aid}"
        }
        val envelope: Envelope<PlayerV2> = runCatching {
            biliGet<PlayerV2>("$API/x/player/v2?$query&cid=$cid")
        }.getOrNull() ?: return null

        val items = envelope.data?.subtitle?.subtitles ?: return null
        val preferred = items.firstOrNull { it.language.startsWith("zh") } ?: items.firstOrNull()
        val raw = preferred?.url?.takeIf { it.isNotBlank() } ?: return null
        return if (raw.startsWith("//")) "https:$raw" else raw
    }

    private suspend inline fun <reified T> biliGet(url: String): Envelope<T> {
        val cookie = BilibiliSession.cookie
        val response: HttpResponse = FollowHttp.get(url) {
            header("Referer", BILIBILI_REFERER)
            if (cookie.isNotBlank()) header("Cookie", cookie)
        }
        if (response.status.value !in 200..299) {
            throw ResolveException("哔哩哔哩接口返回 HTTP ${response.status.value}")
        }
        return response.body()
    }

    private fun Envelope<*>.describe(): String {
        val detail = message.ifBlank { "无说明" }
        return "哔哩哔哩接口返回 $code：$detail"
    }

    private fun BilibiliLinks.VideoId.asCacheKey(): String = when (this) {
        is BilibiliLinks.VideoId.ByBvid -> bvid
        is BilibiliLinks.VideoId.ByAid -> "av$aid"
    }

    private fun BilibiliLinks.VideoId.asBvid(): String? = when (this) {
        is BilibiliLinks.VideoId.ByBvid -> bvid
        is BilibiliLinks.VideoId.ByAid -> null
    }

    /** 跟随短链跳转，把 b23.tv 短链还原为带 BV 号的页面链接。 */
    private suspend fun followShortLink(rawInput: String): String {
        val url = BilibiliLinks.findUrl(rawInput) ?: return rawInput
        if (!BilibiliLinks.isShortLink(url)) return rawInput

        val finalUrl = runCatching { resolveHttpRedirect(url) }.getOrDefault(url)
        return "$rawInput $finalUrl"
    }

    /**
     * 解析不到视频号时的说明。
     *
     * 分享文案里常见的是动态、专栏或已失效的短链，它们本身就取不到音轨；
     * 这里根据输入形态给出具体提示，而不是统一提示「找不到 BV 号」。
     */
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

    private fun String.asPageUrl(cid: Long): String = "https://www.bilibili.com/video/$this?cid=$cid"

    private fun parsePageIndex(text: String): Int? {
        val match = Regex("""[?&]p=(\d+)""").find(text) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    private fun normalizeCover(pic: String): String? {
        if (pic.isBlank()) return null
        val https = if (pic.startsWith("//")) "https:$pic" else pic.replaceFirst("http://", "https://")
        return https
    }
}
