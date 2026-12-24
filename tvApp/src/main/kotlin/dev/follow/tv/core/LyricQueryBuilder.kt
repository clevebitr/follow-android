package dev.follow.tv.core

/**
 * 歌词查询词生成，规则移植自手机端 `LyricQueryBuilder`。
 *
 * 去掉标题里的宣传标签并优先使用首位艺人，减少搜索结果跑偏。
 */
object LyricQueryBuilder {

    private val TRAILING_BRACKET = Regex("""[（(【\[「][^）)】\]」]{0,48}[）)】\]」]\s*$""")
    private val LEADING_BRACKET = Regex("""^\s*[（(【\[「][^）)】\]」]{0,32}[）)】\]」]""")
    private val SQUARE_TAG = Regex("""【[^】]{0,40}】""")
    private val SEPARATORS = listOf(" / ", "／", " | ", "｜", " - ", "－", "–")

    fun terms(title: String, artist: String): List<String> {
        val artists = ArtistNames.parse(artist)
        val primary = artists.firstOrNull().orEmpty()
        val segments = splitSegments(title)
            .map(::stripTags)
            .map { it.trim().trim('「', '」', '『', '』', '"', '\'', ' ') }
            .filter { it.isNotBlank() }
        val candidates = mutableListOf<String>()
        for (segment in segments.take(3)) {
            if (primary.isNotBlank()) candidates += "$primary $segment"
            val fullArtist = artist.trim()
            if (fullArtist.isNotBlank() && fullArtist != primary) candidates += "$fullArtist $segment"
            candidates += segment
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

    private fun stripTags(text: String): String {
        var current = SQUARE_TAG.replace(text, " ").trim()
        repeat(3) {
            val match = TRAILING_BRACKET.find(current) ?: return@repeat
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
