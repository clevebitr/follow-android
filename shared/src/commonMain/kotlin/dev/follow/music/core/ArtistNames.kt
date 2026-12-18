package dev.follow.music.core

// 多作者按符号拆分，纯 ASCII 的「X/Y」视为乐队名
// agents see: .agents/memories/codes/core-ArtistNames.md#多作者识别的取舍
/**
 * 多作者名字的识别与展示。
 *
 * 各接口的艺人字段格式不统一：网易云与 QQ 音乐用斜杠连接合作者，
 * 哔哩哔哩只有 UP 主名，用户手动填写时常用「A、B」或「A feat. B」。
 * 这里将常见写法统一拆分为独立名字，展示、统计与资料查询均使用同一结果。
 */
object ArtistNames {

    /** 单个曲目最多保留的名字数量，避免异常长的字符串使列表与统计项过多。 */
    private const val MaxNames = 8

    /** 出现即拆分时使用的分隔符。 */
    private val HARD_SEPARATORS = Regex("""[/／、,，;；&＆×]""")

    /** 不含斜杠的分隔符集合，用于保留纯 ASCII 的「X/Y」乐队名。 */
    private val HARD_SEPARATORS_WITHOUT_SLASH = Regex("""[、,，;；&＆×]""")

    /** 关键词分隔符 feat. / ft. / featuring / vs. / with / x，两侧需有空白，避免匹配到单词内部。 */
    private val KEYWORD_SEPARATORS =
        Regex("""\s+(?:feat\.?|ft\.?|featuring|vs\.?|with|x)\s+""", RegexOption.IGNORE_CASE)

    /**
     * 将一段艺人文本拆分为名字列表。
     *
     * 纯 ASCII 且不含空白的写法（如「AC/DC」）视为一个乐队名，不按斜杠拆分；
     * 其他符号与关键词按正常规则拆分。
     */
    fun parse(raw: String): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()

        val keepSlash = text.none { it.isWhitespace() } && text.all { it.code in 0x20..0x7E }
        val separators = if (keepSlash) HARD_SEPARATORS_WITHOUT_SLASH else HARD_SEPARATORS

        return text.split(KEYWORD_SEPARATORS)
            .flatMap { piece -> piece.split(separators) }
            .map(::cleanName)
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MaxNames)
    }

    /** 展示用的作者串，多个名字以「 / 」连接；未解析出名字时返回去除首尾空白后的原始文本。 */
    fun display(raw: String): String {
        val names = parse(raw)
        return if (names.isEmpty()) raw.trim() else names.joinToString(" / ")
    }

    /** 首位作者，用于歌手资料与检索词；没有作者时返回空字符串。 */
    fun primary(raw: String): String = parse(raw).firstOrNull().orEmpty()

    /** 去除首尾空白与包裹的引号、括号，避免标点影响后续匹配。 */
    private fun cleanName(name: String): String = name
        .trim()
        .trim(
            ' ', '"', '\'', '“', '”', '‘', '’',
            '「', '」', '『', '』', '(', ')', '（', '）',
        )
}

/** 解析曲目的原始艺人文本，并写入 [Track.artistNames]。 */
fun Track.withParsedArtists(): Track = copy(artistNames = ArtistNames.parse(artist))
