package dev.follow.music.lyrics

import dev.follow.music.core.Track

/**
 * 由曲目元数据推导歌词检索词。
 *
 * 哔哩哔哩标题常混有番剧名、集数与宣传语，直接搜索容易得到无关结果。
 * 先按分隔符切段并去掉方括号标签，再为每段生成带艺人名与不带艺人名的检索词。
 */
object LyricQueryBuilder {

    private val TRAILING_BRACKET = Regex("""[（(【\[「][^）)】\]」]{0,48}[）)】\]」]\s*$""")
    private val LEADING_BRACKET = Regex("""^\s*[（(【\[「][^）)】\]」]{0,32}[）)】\]」]""")
    private val SQUARE_TAG = Regex("""【[^】]{0,40}】""")
    private val SEPARATORS = listOf(" / ", "／", " | ", "｜", " - ", "－", "–")

    fun terms(track: Track): List<String> {
        // 优先使用首位作者名，完整作者串在接口中基本无法命中。
        val artists = track.artists
        val primary = artists.firstOrNull().orEmpty()
        val artist = track.artist.trim()
        val segments = splitSegments(track.title)
            .map(::stripTags)
            .map { it.trim().trim('「', '」', '『', '』', '"', '\'', ' ') }
            .filter { it.isNotBlank() }

        val candidates = buildList {
            for (segment in segments.take(3)) {
                if (primary.isNotBlank()) add("$primary $segment")
                if (artist.isNotBlank() && artist != primary) add("$artist $segment")
                add(segment)
            }
        }

        return candidates
            .map { it.replace(Regex("""\s+"""), " ").trim() }
            .filter { it.length in 1..80 }
            .distinct()
    }

    private fun splitSegments(title: String): List<String> {
        var parts = listOf(title.trim())
        for (separator in SEPARATORS) {
            parts = parts.flatMap { part -> part.split(separator) }
        }
        return parts.map { it.trim() }.filter { it.isNotBlank() }
    }

    /** 去掉宣传标签；独占整段的括号内容与长度不超过 8 的括号前缀保留。 */
    private fun stripTags(text: String): String {
        var current = SQUARE_TAG.replace(text, " ").trim()

        repeat(3) {
            val match = TRAILING_BRACKET.find(current) ?: return@repeat
            // 括号内容独占整段时视为曲名正文，避免整段文本被清空。
            if (match.range.first == 0) return@repeat
            current = current.substring(0, match.range.first).trim()
        }

        val leading = LEADING_BRACKET.find(current)
        if (leading != null && leading.value.length > 8) {
            current = current.removeRange(leading.range).trim()
        }

        return current
    }
}
