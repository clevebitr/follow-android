package dev.follow.music.metadata

import dev.follow.music.core.ArtistNames
import dev.follow.music.core.Track
import dev.follow.music.core.artistKey
import dev.follow.music.core.normalizeMatchText
import dev.follow.music.lyrics.LyricCandidate
import dev.follow.music.lyrics.LyricQueryBuilder
import dev.follow.music.lyrics.NeteaseProvider
import dev.follow.music.lyrics.QqMusicProvider
import dev.follow.music.net.FollowHttp
import dev.follow.music.net.FollowJson
import dev.follow.music.net.NETEASE_REFERER
import dev.follow.music.net.stripJsonpWrapper
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.math.abs

/** 曲目的音乐标签：曲风、推荐标签、BPM 与语种；缺失项用空值表示。 */
data class TrackMetadata(
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val bpm: Int = 0,
    val language: String = "",
) {
    /** 是否至少取得一项有效数据。 */
    val hasAny: Boolean
        get() = genres.isNotEmpty() || tags.isNotEmpty() || bpm > 0 || language.isNotBlank()

    /** 核心字段是否齐全：齐全时不再请求备用数据源。 */
    val isComplete: Boolean
        get() = genres.isNotEmpty() && bpm > 0 && language.isNotBlank()
}

/** 腾讯音乐歌曲详情中的背景资料：简介、唱片公司、发行时间与专辑名。 */
data class TrackBackgroundMetadata(
    val intro: String = "",
    val company: String = "",
    val publishedAtMs: Long = 0L,
    val albumName: String = "",
) {
    val hasAny: Boolean
        get() = intro.isNotBlank() || company.isNotBlank() || publishedAtMs > 0L || albumName.isNotBlank()
}

// 网易云百科优先，QQ 兑底
// agents see: .agents/memories/codes/metadata-TrackMetadata.md#接口与字段提取
/**
 * 曲目音乐标签的获取。
 *
 * 先按标题与作者在网易云匹配歌曲 id，取音乐百科块里的曲风、标签、语种与 BPM；
 * 网易云缺少整项或没有 BPM 时，再用 QQ 音乐的详情接口补齐缺失字段。
 */
object TrackMetadataLoader {

    private const val QQ_REFERER = "https://y.qq.com/"

    /** 网易云匹配后仍缺少核心字段时，用 QQ 补齐；取不到任何数据时返回 null。 */
    suspend fun fetch(track: Track): TrackMetadata? {
        val netease = runCatching { fetchFromNetease(track) }.getOrNull()
        if (netease?.isComplete == true) return netease
        val qq = runCatching { fetchFromQq(track) }.getOrNull()
        if (netease == null && qq == null) return null
        return TrackMetadata(
            genres = netease?.genres?.takeIf { it.isNotEmpty() } ?: qq?.genres.orEmpty(),
            tags = netease?.tags?.takeIf { it.isNotEmpty() } ?: qq?.tags.orEmpty(),
            bpm = netease?.bpm?.takeIf { it > 0 } ?: qq?.bpm ?: 0,
            language = netease?.language?.takeIf { it.isNotBlank() } ?: qq?.language.orEmpty(),
        ).takeIf { it.hasAny }
    }

    private suspend fun fetchFromNetease(track: Track): TrackMetadata? {
        for (term in searchTerms(track)) {
            val candidates = NeteaseProvider.search(term, limit = 6)
            val match = pickBestCandidate(candidates, track) ?: continue
            val metadata = fetchNeteaseWiki(match.id) ?: continue
            if (metadata.hasAny) return metadata
        }
        return null
    }

    private suspend fun fetchFromQq(track: Track): TrackMetadata? {
        for (term in searchTerms(track)) {
            val candidates = QqMusicProvider.search(term, limit = 6)
            val match = pickBestCandidate(candidates, track) ?: continue
            val metadata = fetchQqDetail(match.id) ?: continue
            if (metadata.hasAny) return metadata
        }
        return null
    }

    /**
     * 获取歌曲背景：腾讯音乐歌曲详情中的简介、唱片公司、发行时间与专辑名。
     *
     * 复用与音乐标签相同的搜索与候选匹配规则，按候选歌曲 mid 查询详情；
     * 全部候选都没有有效背景时返回 null。
     */
    suspend fun fetchBackground(track: Track): TrackBackgroundMetadata? {
        for (term in searchTerms(track)) {
            val candidates = runCatching { QqMusicProvider.search(term, limit = 6) }.getOrNull().orEmpty()
            val match = pickBestCandidate(candidates, track) ?: continue
            val background = fetchQqBackground(match.id) ?: continue
            if (background.hasAny) return background
        }
        return null
    }

    private fun searchTerms(track: Track): List<String> = LyricQueryBuilder.terms(track).take(3)

    @Serializable
    private data class WikiRoot(val data: WikiData? = null)

    @Serializable
    private data class WikiData(val blocks: List<WikiBlock>? = null)

    @Serializable
    private data class WikiBlock(
        val code: String? = null,
        val creatives: List<WikiCreative>? = null,
    )

    @Serializable
    private data class WikiCreative(
        val creativeType: String? = null,
        val uiElement: WikiUiElement? = null,
        val resources: List<WikiResource>? = null,
    )

    @Serializable
    private data class WikiUiElement(
        val mainTitle: WikiTitle? = null,
        val textLinks: List<WikiTextLink>? = null,
    )

    @Serializable
    private data class WikiTitle(val title: String? = null)

    @Serializable
    private data class WikiTextLink(val text: String? = null)

    @Serializable
    private data class WikiResource(val uiElement: WikiUiElement? = null)

    /**
     * 读取网易云音乐百科块。
     *
     * 曲风与标签在 resources 的 mainTitle 里，语种与 BPM 在 textLinks 里；
     * 字段缺失时按未知处理，不影响其他项。
     */
    private suspend fun fetchNeteaseWiki(songId: String): TrackMetadata? {
        val body = runCatching {
            FollowHttp.get("https://music.163.com/api/song/play/about/block/page") {
                header("Referer", NETEASE_REFERER)
                parameter("songId", songId)
            }.bodyAsText()
        }.getOrNull() ?: return null
        return parseNeteaseWiki(body)
    }

    /** 解析网易云音乐百科块；独立出来便于离线测试。 */
    internal fun parseNeteaseWiki(body: String): TrackMetadata? {
        val blocks = runCatching { FollowJson.decodeFromString<WikiRoot>(body) }
            .getOrNull()?.data?.blocks.orEmpty()
        val basic = blocks.firstOrNull { it.code == "SONG_PLAY_ABOUT_SONG_BASIC" }
            ?: blocks.firstOrNull { block -> block.creatives.orEmpty().any { it.creativeType == "songTag" } }
            ?: return null

        val genres = mutableListOf<String>()
        val tags = mutableListOf<String>()
        var bpm = 0
        var language = ""
        for (creative in basic.creatives.orEmpty()) {
            when (creative.creativeType) {
                "songTag" -> genres += creative.resourceTitles()
                "songBizTag" -> tags += creative.resourceTitles()
                "language" -> if (language.isBlank()) {
                    language = creative.uiElement?.textLinks?.firstOrNull()?.text.orEmpty().trim()
                }
                "bpm" -> if (bpm <= 0) {
                    bpm = creative.uiElement?.textLinks?.firstOrNull()?.text
                        ?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 0
                }
            }
        }
        return TrackMetadata(
            genres = genres.distinct(),
            tags = tags.distinct(),
            bpm = bpm,
            language = language,
        )
    }

    private fun WikiCreative.resourceTitles(): List<String> =
        resources.orEmpty()
            .mapNotNull { it.uiElement?.mainTitle?.title?.trim() }
            .filter { it.isNotEmpty() }

    @Serializable
    private data class QqDetailRoot(val req: QqDetailReq? = null)

    @Serializable
    private data class QqDetailReq(val data: QqDetailData? = null)

    @Serializable
    private data class QqDetailData(
        val info: QqDetailInfo? = null,
        val track_info: QqTrackInfo? = null,
    )

    @Serializable
    private data class QqDetailInfo(
        val genre: QqInfoBlock? = null,
        val lan: QqInfoBlock? = null,
        val intro: QqInfoBlock? = null,
        val company: QqInfoBlock? = null,
        val pub_time: QqInfoBlock? = null,
    )

    @Serializable
    private data class QqInfoBlock(val content: List<QqInfoItem>? = null)

    @Serializable
    private data class QqInfoItem(val value: String? = null)

    @Serializable
    private data class QqTrackInfo(
        val bpm: Int? = null,
        val time_public: String = "",
        val album: QqAlbumRef? = null,
    )

    @Serializable
    private data class QqAlbumRef(val name: String = "")

    /** QQ 详情接口一次返回曲风名称、语种名称与 BPM。 */
    private suspend fun fetchQqDetail(songMid: String): TrackMetadata? {
        val body = fetchQqDetailBody(songMid) ?: return null
        return parseQqDetail(body)
    }

    private suspend fun fetchQqBackground(songMid: String): TrackBackgroundMetadata? {
        val body = fetchQqDetailBody(songMid) ?: return null
        return parseQqBackground(body)
    }

    private suspend fun fetchQqDetailBody(songMid: String): String? {
        val payload = """{"comm":{"ct":24,"cv":0},"req":{"module":"music.pf_song_detail_svr",""" +
            """"method":"get_song_detail_yqq","param":{"song_mid":"$songMid"}}}"""
        return runCatching {
            FollowHttp.post("https://u.y.qq.com/cgi-bin/musicu.fcg") {
                header("Referer", QQ_REFERER)
                contentType(ContentType.Application.Json)
                setBody(payload)
            }.bodyAsText()
        }.getOrNull()
    }

    /** 解析 QQ 歌曲详情；独立出来便于离线测试。 */
    internal fun parseQqDetail(body: String): TrackMetadata? {
        val data = runCatching { FollowJson.decodeFromString<QqDetailRoot>(stripJsonpWrapper(body)) }
            .getOrNull()?.req?.data ?: return null
        val genres = data.info?.genre?.content.orEmpty()
            .mapNotNull { it.value?.trim() }
            .filter { it.isNotEmpty() }
        val language = data.info?.lan?.content.orEmpty()
            .firstNotNullOfOrNull { item -> item.value?.trim()?.takeIf { it.isNotEmpty() } }
            .orEmpty()
        val bpm = data.track_info?.bpm?.takeIf { it > 0 } ?: 0
        return TrackMetadata(genres = genres.distinct(), bpm = bpm, language = language)
    }

    /** 解析 QQ 歌曲详情里的简介、唱片公司、发行时间与专辑名；独立出来便于离线测试。 */
    internal fun parseQqBackground(body: String): TrackBackgroundMetadata? {
        val data = runCatching { FollowJson.decodeFromString<QqDetailRoot>(stripJsonpWrapper(body)) }
            .getOrNull()?.req?.data ?: return null
        val intro = data.info?.intro?.content.orEmpty()
            .firstNotNullOfOrNull { item -> item.value?.trim()?.takeIf { it.isNotEmpty() } }
            .orEmpty()
        val company = data.info?.company?.content.orEmpty()
            .firstNotNullOfOrNull { item -> item.value?.trim()?.takeIf { it.isNotEmpty() } }
            .orEmpty()
        val publishedText = data.info?.pub_time?.content.orEmpty()
            .firstNotNullOfOrNull { item -> item.value?.trim()?.takeIf { it.isNotEmpty() } }
            ?: data.track_info?.time_public?.trim().orEmpty()
        val albumName = data.track_info?.album?.name?.trim().orEmpty()
        return TrackBackgroundMetadata(
            intro = intro,
            company = company,
            publishedAtMs = parseDateStartMs(publishedText),
            albumName = albumName,
        ).takeIf { it.hasAny }
    }

    /** 把 `yyyy-MM-dd` 形式的发行日期转为当天零点的时间戳，格式不符时返回 0。 */
    private fun parseDateStartMs(text: String): Long {
        val dateText = text.trim().take(10)
        if (dateText.length != 10) return 0L
        val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return 0L
        return date.atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
    }

    /**
     * 从候选里挑出与原曲最接近的一条。
     *
     * 标题必须相同或存在包含关系；时长相差超过 12 秒的直接丢弃，
     * 作者命中只作为加分项，避免因作者写法差异错过正确条目。
     */
    private fun pickBestCandidate(candidates: List<LyricCandidate>, track: Track): LyricCandidate? {
        val targetTitle = normalizeMatchText(track.title)
        if (targetTitle.isEmpty()) return null
        val trackArtists = track.artists.map { artistKey(it) }.filter { it.isNotEmpty() }.toSet()

        return candidates.mapNotNull { candidate ->
            val candidateTitle = normalizeMatchText(candidate.title)
            if (candidateTitle.isEmpty()) return@mapNotNull null
            val titleScore = when {
                candidateTitle == targetTitle -> 1.0
                candidateTitle.contains(targetTitle) || targetTitle.contains(candidateTitle) -> 0.7
                else -> return@mapNotNull null
            }
            val durationScore = when {
                candidate.durationMs > 0L && track.durationMs > 0L -> {
                    val diff = abs(candidate.durationMs - track.durationMs)
                    if (diff > 12_000L) return@mapNotNull null
                    1.0 - diff / 12_000.0
                }
                else -> 0.5
            }
            val candidateArtists = ArtistNames.parse(candidate.artist)
                .map { artistKey(it) }
                .filter { it.isNotEmpty() }
                .toSet()
            val artistBonus = if (candidateArtists.any { it in trackArtists }) 0.4 else 0.0
            candidate to (titleScore * 2.0 + durationScore + artistBonus)
        }.maxByOrNull { it.second }?.first
    }
}
