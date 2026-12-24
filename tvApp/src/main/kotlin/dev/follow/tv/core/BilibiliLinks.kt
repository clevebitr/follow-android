package dev.follow.tv.core

/**
 * 哔哩哔哩链接识别与视频号提取。
 *
 * 与手机端规则一致：可识别分享文案里的链接、短链、纯 BV 号与 av 号。
 */
object BilibiliLinks {

    private val URL_PATTERN = Regex("""(?i)\bhttps?://[^\s"'<>【】]+""")
    private val VIDEO_PATTERN = Regex(
        """(?i)(?:bilibili\.com/video/|b23\.tv/|bili2233\.cn/)(BV[0-9A-Za-z]{10}|av\d+)""",
    )
    private val BVID_PATTERN = Regex("""(?i)bv[0-9A-Za-z]{10}""")
    private val AID_PATTERN = Regex("""(?i)\bav(\d{1,12})\b""")

    fun findUrl(text: String): String? = URL_PATTERN.find(text)?.value

    fun looksPlayable(text: String): Boolean =
        findUrl(text) != null || BVID_PATTERN.containsMatchIn(text) || AID_PATTERN.containsMatchIn(text)

    fun parseVideoId(text: String): VideoId? {
        VIDEO_PATTERN.find(text)?.let { match ->
            val raw = match.groupValues[1]
            return if (raw.startsWith("BV", ignoreCase = true)) {
                VideoId.ByBvid(normalizeBvid(raw))
            } else {
                raw.drop(2).toLongOrNull()?.let(VideoId::ByAid)
            }
        }
        BVID_PATTERN.find(text)?.let { return VideoId.ByBvid(normalizeBvid(it.value)) }
        AID_PATTERN.find(text)?.let { match ->
            return match.groupValues[1].toLongOrNull()?.let(VideoId::ByAid)
        }
        return null
    }

    fun isShortLink(url: String): Boolean =
        url.contains("b23.tv", ignoreCase = true) || url.contains("bili2233.cn", ignoreCase = true)

    private fun normalizeBvid(raw: String): String = "BV" + raw.substring(2)

    sealed interface VideoId {
        data class ByBvid(val bvid: String) : VideoId
        data class ByAid(val aid: Long) : VideoId
    }
}
