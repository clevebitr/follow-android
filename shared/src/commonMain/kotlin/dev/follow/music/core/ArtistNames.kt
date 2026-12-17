package dev.follow.music.core

// 多作者按符号切开，纯 ASCII 的「X/Y」当乐队名保留
// agents see: .agents/memories/codes/core-ArtistNames.md#多作者识别的取舍
/**
 * 多作者名字的识别与展示。
 *
 * 各家接口给的艺人栏位不统一：网易云与 QQ 音乐把合作者用斜杠拼在一起，
 * 哔哩哔哩只有 UP 主名，用户手填时又常写「A、B」或「A feat. B」。
 * 这里把常见写法统一切成独立名字，展示、统计、资料查询都读同一份结果。
 */
object ArtistNames {

    /** 一位曲目最多保留几个名字，避免异常长的串使列表与统计项过多。 */
    private const val MaxNames = 8

    /** 出现即切的分隔符。 */
    private val HARD_SEPARATORS = Regex("""[/／、,，;；&＆×]""")

    /** 不含斜杠的同一组分隔符：纯 ASCII 的「X/Y」按乐队名整体保留时用它。 */
    private val HARD_SEPARATORS_WITHOUT_SLASH = Regex("""[、,，;；&＆×]""")

    /** feat. / ft. / featuring / vs. / with / x：两侧留空格才算分隔，避免切进单词内部。 */
    private val KEYWORD_SEPARATORS =
        Regex("""\s+(?:feat\.?|ft\.?|featuring|vs\.?|with|x)\s+""", RegexOption.IGNORE_CASE)

    /**
     * 把一段艺人文本切成名字列表。
     *
     * 「AC/DC」这类纯 ASCII 且不含空格的写法视作一个乐队名，不按斜杠拆；
     * 其它符号与关键词照常切分。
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

    /** 展示用的作者串：「A / B / C」；一个名字都拆不出时原样返回。 */
    fun display(raw: String): String {
        val names = parse(raw)
        return if (names.isEmpty()) raw.trim() else names.joinToString(" / ")
    }

    /** 首位作者，用于歌手资料与检索词；没有作者时返回空串。 */
    fun primary(raw: String): String = parse(raw).firstOrNull().orEmpty()

    /** 去掉两端空白与包裹的引号、括号，避免把一个名字的标点带进下一处匹配。 */
    private fun cleanName(name: String): String = name
        .trim()
        .trim(
            ' ', '"', '\'', '“', '”', '‘', '’',
            '「', '」', '『', '』', '(', ')', '（', '）',
        )
}

/** 把曲目上的原始艺人串解析后写回 [Track.artistNames]。 */
fun Track.withParsedArtists(): Track = copy(artistNames = ArtistNames.parse(artist))
