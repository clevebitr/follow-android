package dev.follow.music.core

/**
 * 哔哩哔哩链接的识别与清洗。
 *
 * 需要处理的输入有三种：分享文案（标题 + 短链）、粘贴的完整页面链接、用户直接敲的 BV 号。
 * 短链必须联网跟随跳转才能拿到真身，这里只负责从文本里找出第一个候选链接。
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

    /** 从任意文本里取出第一个链接；没有则返回 null。 */
    fun findUrl(text: String): String? = URL_PATTERN.find(text)?.value

    /** 判断一段文本是否可能包含可解析的视频标识。 */
    fun looksPlayable(text: String): Boolean =
        findUrl(text) != null ||
            BVID_PATTERN.containsMatchIn(text) ||
            AID_PATTERN.containsMatchIn(text)

    /**
     * 解析视频标识。
     *
     * 成绩顺序固定：先看链接里的 video 路径，再看裸 BV 号，最后看 av 号，
     * 这样分享文案里的标题文字不会抢先命中。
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
