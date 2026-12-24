package dev.follow.tv.core

/**
 * 行级 LRC 解析器。
 *
 * TV 端只展示整行歌词与翻译，因此只实现标准 LRC 时间轴、offset 标记与译文合并；
 * 复杂逐字格式由手机端处理，不在此重复实现。
 */
object LrcParser {

    private val TIMESTAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET_TAG = Regex("""(?i)\[offset:\s*([+-]?\d+)\s*]""")
    private const val TAIL_DURATION_MS = 4_000L

    fun parse(raw: String, sourceLabel: String): TvLyricDocument {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val offset = OFFSET_TAG.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = mutableListOf<TvLyricLine>()
        for (rawLine in text.lines()) {
            val matches = TIMESTAMP.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val body = rawLine.substring(matches.last().range.last + 1).trim()
            if (body.isEmpty()) continue
            for (match in matches) {
                val start = match.toMillis() + offset
                lines += TvLyricLine(startMs = start.coerceAtLeast(0L), endMs = 0L, text = body)
            }
        }
        val sorted = lines.sortedBy { it.startMs }
        val withEnds = sorted.mapIndexed { index, line ->
            val next = sorted.getOrNull(index + 1)?.startMs
            line.copy(endMs = next ?: (line.startMs + TAIL_DURATION_MS))
        }
        return TvLyricDocument(lines = withEnds, sourceLabel = sourceLabel)
    }

    fun parseTranslation(raw: String): Map<Long, String> {
        val result = LinkedHashMap<Long, String>()
        for (line in raw.replace("\r\n", "\n").lines()) {
            val matches = TIMESTAMP.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.substring(matches.last().range.last + 1).trim()
            if (text.isEmpty()) continue
            for (match in matches) result[match.toMillis()] = text
        }
        return result
    }

    fun attachTranslation(lines: List<TvLyricLine>, translation: Map<Long, String>): List<TvLyricLine> {
        if (translation.isEmpty()) return lines
        return lines.map { line ->
            val closest = translation.keys.minByOrNull { kotlin.math.abs(it - line.startMs) }
            if (closest != null && kotlin.math.abs(closest - line.startMs) <= 800L) {
                line.copy(translation = translation[closest])
            } else {
                line
            }
        }
    }

    private fun MatchResult.toMillis(): Long {
        val minutes = groupValues[1].toLongOrNull() ?: 0L
        val seconds = groupValues[2].toLongOrNull() ?: 0L
        val fractionRaw = groupValues.getOrNull(3).orEmpty()
        val fraction = when (fractionRaw.length) {
            0 -> 0L
            1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
            else -> (fractionRaw.take(3).toLongOrNull() ?: 0L)
        }
        return (minutes * 60L + seconds) * 1000L + fraction
    }
}
