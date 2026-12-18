package dev.follow.music.core

/**
 * 哔哩哔哩链接的识别与提取。
 *
 * 输入可能是分享文案（标题与短链）、完整页面链接，或用户直接输入的 BV 号。
 * 短链需要联网跟随跳转才能得到真实地址，这里只负责从文本中找出第一个候选链接。
 */
object BilibiliLinks {

    private val URL_PATTERN = Regex(
        """(?i)\bhttps?://[^\s"'<>【】]+""",
    )

    private val VIDEO_PATTERN = Regex(
        """(?i)(?:bilibili\.com/video/|b23\.tv/|bili2233\.cn/)(BV[0-9A-Za-z]{10}|av\d+)""",
    )

    private val BVID_PATTERN = Regex("""(?i)bv[0-9A-Za-z]{10}""")

    private val AID_PATTERN = Regex("""(?i)\bav(\d{1,12})\b""")

    /** 从任意文本中提取第一个链接，找不到时返回 null。 */
    fun findUrl(text: String): String? = URL_PATTERN.find(text)?.value

    /** 判断文本中是否存在链接、BV 号或 av 号。 */
    fun looksPlayable(text: String): Boolean =
        findUrl(text) != null ||
            BVID_PATTERN.containsMatchIn(text) ||
            AID_PATTERN.containsMatchIn(text)

    /**
     * 从文本中解析视频标识。
     *
     * 识别顺序固定：先匹配链接中的视频标识，其次匹配不带链接的 BV 号，最后匹配 av 号，
     * 避免分享文案中的标题文字先被当作标识。
     */
    fun parseVideoId(text: String): VideoId? {
        VIDEO_PATTERN.find(text)?.let { match ->
            val raw = match.groupValues[1]
            return if (raw.startsWith("BV", ignoreCase = true)) {
                VideoId.ByBvid(normalizeBvid(raw))
            } else {
                VideoId.ByAid(raw.drop(2).toLongOrNull() ?: return null)
            }
        }

        BVID_PATTERN.find(text)?.let { return VideoId.ByBvid(normalizeBvid(it.value)) }

        AID_PATTERN.find(text)?.let { match ->
            val aid = match.groupValues[1].toLongOrNull() ?: return null
            return VideoId.ByAid(aid)
        }

        return null
    }

    /** BV 号前缀固定大写，后十位大小写敏感，只规范化前缀。 */
    private fun normalizeBvid(raw: String): String = "BV" + raw.substring(2)

    /** 是否为需要先跟随跳转的短链。 */
    fun isShortLink(url: String): Boolean =
        url.contains("b23.tv", ignoreCase = true) || url.contains("bili2233.cn", ignoreCase = true)

    sealed interface VideoId {
        data class ByBvid(val bvid: String) : VideoId
        data class ByAid(val aid: Long) : VideoId
    }
}
