package dev.follow.music.lyrics

import dev.follow.music.core.Track

/**
 * 由曲目元数据推导检索词。
 *
 * 哔哩哔哩标题普遍混着番剧名、集数与宣传语，直接拿去搜会命中奇怪的结果，
 * 因此先按分隔符切段，再逐段去掉方括号标签，最后按「先精后宽」的顺序给出检索词。
 */
object LyricQueryBuilder {

    private val TRAILING_BRACKET = Regex("""[（(【\[「][^）)】\]」]{0,48}[）)】\]」]\s*$""")
    private val LEADING_BRACKET = Regex("""^\s*[（(【\[「][^）)】\]」]{0,32}[）)】\]」]""")
    private val SQUARE_TAG = Regex("""【[^】]{0,40}】""")
    private val SEPARATORS = listOf(" / ", "／", " | ", "｜", " - ", "－", "–")

    fun terms(track: Track): List<String> {
        // 先按首位作者拼，再退到整串：接口对「A/B/C 歌名」几乎不命中。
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

    /** 去掉宣传标签；独占整段的括号内容与较短的引号曲名保留。 */
    private fun stripTags(text: String): String {
        var current = SQUARE_TAG.replace(text, " ").trim()

        repeat(3) {
            val match = TRAILING_BRACKET.find(current) ?: return@repeat
            // 括号组独占整段时视为正文，否则引号包住的短曲名会被整段删掉。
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
