package dev.follow.tv.core

/**
 * 艺人文本的拆分与展示。
 *
 * 规则移植自手机端 `ArtistNames`，仅保留 TV 端展示与匹配需要的部分。
 */
object ArtistNames {

    private const val MAX_NAMES = 8
    private val HARD_SEPARATORS = Regex("""[/／、,，;；&＆×]""")
    private val HARD_SEPARATORS_WITHOUT_SLASH = Regex("""[、,，;；&＆×]""")
    private val KEYWORD_SEPARATORS =
        Regex("""\s+(?:feat\.?|ft\.?|featuring|vs\.?|with|x)\s+""", RegexOption.IGNORE_CASE)

    fun parse(raw: String): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        val keepSlash = text.none { it.isWhitespace() } && text.all { it.code in 0x20..0x7E }
        val separators = if (keepSlash) HARD_SEPARATORS_WITHOUT_SLASH else HARD_SEPARATORS
        return text.split(KEYWORD_SEPARATORS)
            .flatMap { piece -> piece.split(separators) }
            .map(::clean)
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_NAMES)
    }

    fun display(raw: String): String {
        val names = parse(raw)
        return if (names.isEmpty()) raw.trim() else names.joinToString(" / ")
    }

    private fun clean(name: String): String = name.trim().trim(
        ' ', '"', '\'', '“', '”', '‘', '’', '「', '」', '『', '』', '(', ')', '（', '）',
    )
}
