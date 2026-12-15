package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.core.LyricLine
import dev.follow.music.core.LyricWord

/**
 * 歌词解析。
 *
 * 需要同时吃下四种格式：
 *  - 标准 LRC：`[mm:ss.xx]`，可一行多时间戳，可带 `[offset:]`；
 *  - 增强 LRC：行内 `<mm:ss.xx>` 词级时间戳；
 *  - 网易云 yrc：`[行起始,行时长](词起始,词时长,0)文字…`，个别行是 JSON 格式的版权信息；
 *  - QQ 音乐 QRC：`[行起始,行时长]文字(词起始,词时长)…`。
 *
 * 统一输出行级时间轴与可选的词级时间轴，供渲染层按演唱进度做逐字点亮。
 */
// yrc 词时间是绝对毫秒，不可当偏移
// agents see: .agents/memories/codes/lyrics-LrcParser.md#LRC 与 yrc 的格式差异
object LrcParser {

    private val TIMESTAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET_TAG = Regex("""(?i)\[offset:\s*([+-]?\d+)\s*]""")
    private val INLINE_WORD = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val YRC_HEADER = Regex("""^\[(\d+),(\d+)]""")
    private val YRC_WORD = Regex("""\((\d+),(\d+),\d+\)([^(*]*)""")
    private val QRC_LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val QRC_WORD = Regex("""\((\d+),(\d+)\)""")

    private const val TAIL_DURATION_MS = 4_000L

    fun parse(raw: String, sourceLabel: String): LyricDocument {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val offset = OFFSET_TAG.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

        val lines = when {
            looksLikeQrc(text) -> parseQrc(text)
            looksLikeYrc(text) -> parseYrc(text)
            else -> parseLrc(text)
        }.map { it.shift(offset) }
            .filter { it.text.isNotBlank() || it.words.isNotEmpty() }
            .sortedBy { it.startMs }
            .withTailDuration()

        return LyricDocument(lines = lines, sourceLabel = sourceLabel)
    }

    /** 解析翻译歌词：返回「起始时间 → 译文」的映射。 */
    fun parseTranslation(raw: String): Map<Long, String> {
        val result = LinkedHashMap<Long, String>()
        for (line in raw.replace("\r\n", "\n").lines()) {
            val stamps = TIMESTAMP.findAll(line).map { it.toMillis() }.toList()
            if (stamps.isEmpty()) continue

            val body = line.substring(TIMESTAMP.findAll(line).last().range.last + 1).trim()
            if (body.isBlank()) continue

            for (stamp in stamps) {
                result[stamp] = body
            }
        }
        return result
    }

    /** 把译文并入主歌词：起始时间相差不超过 800ms 视为同一行。 */
    fun attachTranslation(lines: List<LyricLine>, translation: Map<Long, String>): List<LyricLine> {
        if (translation.isEmpty()) return lines

        val sortedStarts = translation.keys.sorted()
        return lines.map { line ->
            val nearest = nearestStart(sortedStarts, line.startMs)
            val text = translation[nearest]
            if (nearest != null && text != null && kotlin.math.abs(nearest - line.startMs) <= 800) {
                line.copy(translation = text)
            } else {
                line
            }
        }
    }

    private fun nearestStart(sorted: List<Long>, target: Long): Long? {
        if (sorted.isEmpty()) return null

        var low = 0
        var high = sorted.lastIndex
        while (low <= high) {
            val mid = (low + high) / 2
            when {
                sorted[mid] == target -> return sorted[mid]
                sorted[mid] < target -> low = mid + 1
                else -> high = mid - 1
            }
        }
        val candidate = sorted.getOrNull(low) ?: return sorted.lastOrNull()
        val previous = sorted.getOrNull(low - 1) ?: return candidate
        return if (target - previous < candidate - target) previous else candidate
    }

    /**
     * QRC 与 yrc 的区分：QRC 的每个词是「文字(起始,时长)」，
     * yrc 则是「(起始,时长,0)文字」，时间戳里多一个固定的 0。
     */
    private fun looksLikeQrc(text: String): Boolean = text.lineSequence().any { raw ->
        val matched = QRC_LINE.find(raw.trim()) ?: return@any false
        QRC_WORD.containsMatchIn(matched.groupValues[3])
    }

    private fun parseQrc(text: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()

        for (raw in text.lines()) {
            val matched = QRC_LINE.find(raw.trim()) ?: continue
            val start = matched.groupValues[1].toLongOrNull() ?: continue
            val duration = matched.groupValues[2].toLongOrNull() ?: 0L
            val body = matched.groupValues[3]

            val words = mutableListOf<LyricWord>()
            var cursor = 0
            for (word in QRC_WORD.findAll(body)) {
                val wordText = body.substring(cursor, word.range.first)
                cursor = word.range.last + 1
                if (wordText.isEmpty()) continue
                val wordStart = word.groupValues[1].toLongOrNull() ?: continue
                val wordDuration = word.groupValues[2].toLongOrNull() ?: 0L
                words += LyricWord(text = wordText, startMs = wordStart, endMs = wordStart + wordDuration)
            }
            if (words.isEmpty()) continue

            val content = words.joinToString(separator = "") { it.text }
            if (content.isBlank()) continue

            lines += LyricLine(
                startMs = start,
                endMs = if (duration > 0L) start + duration else (words.lastOrNull()?.endMs ?: start),
                text = content,
                words = words,
            )
        }

        return lines
    }

    /**
     * yrc 与普通 LRC 的区分依据：出现带词级时间戳的行，且整份文本没有标准 `[mm:ss]` 时间轴。
     * 网易云的 yrc 里夹着 JSON 格式的版权行，这些行不含时间轴，不参与判定。
     */
    private fun looksLikeYrc(text: String): Boolean {
        var yrcLines = 0
        var lrcLines = 0

        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            when {
                YRC_HEADER.containsMatchIn(trimmed) && YRC_WORD.containsMatchIn(trimmed) -> yrcLines++
                TIMESTAMP.containsMatchIn(trimmed) -> lrcLines++
            }
        }

        return yrcLines > 0 && lrcLines == 0
    }

    private fun parseYrc(text: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()

        for (raw in text.lines()) {
            val header = YRC_HEADER.find(raw.trim()) ?: continue

            val start = header.groupValues[1].toLong()
            val duration = header.groupValues[2].toLong()
            val body = raw.substring(header.range.last + 1)

            val words = YRC_WORD.findAll(body)
                .map { match ->
                    LyricWord(
                        text = match.groupValues[3],
                        startMs = match.groupValues[1].toLong(),
                        endMs = match.groupValues[1].toLong() + match.groupValues[2].toLong(),
                    )
                }
                .filter { it.text.isNotBlank() }
                .toList()

            val joined = words.joinToString(separator = "") { it.text }
            if (joined.isBlank()) continue

            lines += LyricLine(
                startMs = start,
                endMs = start + duration,
                text = joined,
                words = words,
            )
        }

        return lines
    }

    private fun parseLrc(text: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()

        for (raw in text.lines()) {
            val matches = TIMESTAMP.findAll(raw).toList()
            if (matches.isEmpty()) continue

            val body = raw.substring(matches.last().range.last + 1)
            val wordStamps = INLINE_WORD.findAll(body).map { it.toMillis() }.toList()
            val content = if (wordStamps.isEmpty()) body.trim() else INLINE_WORD.replace(body, "").trim()
            if (content.isBlank()) continue

            val words = splitWords(content, wordStamps)

            for (match in matches) {
                val start = match.toMillis()
                lines += LyricLine(
                    startMs = start,
                    endMs = start,
                    text = content,
                    words = words,
                )
            }
        }

        return lines
    }

    /**
     * 增强 LRC 的行内时间戳只标出切分点，正文需要按时间戳数量重新切段。
     */
    private fun splitWords(content: String, stamps: List<Long>): List<LyricWord> {
        val cuts = stamps.distinct().sorted()
        if (cuts.size < 2) return emptyList()

        val words = mutableListOf<LyricWord>()
        var cursor = 0
        for (index in cuts.indices) {
            val end = if (index + 1 < cuts.size) {
                ((content.length.toLong() * (index + 1)) / cuts.size).toInt()
            } else {
                content.length
            }
            if (end > cursor) {
                words += LyricWord(
                    text = content.substring(cursor, end),
                    startMs = cuts[index],
                    endMs = cuts.getOrElse(index + 1) { cuts[index] + 400 },
                )
                cursor = end
            }
        }
        return words
    }

    private fun MatchResult.toMillis(): Long {
        val minutes = groupValues[1].toLongOrNull() ?: 0
        val seconds = groupValues[2].toLongOrNull() ?: 0
        val fraction = groupValues[3]
        val millis = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            else -> fraction.take(3).toLong()
        }
        return minutes * 60_000 + seconds * 1_000 + millis
    }

    private fun LyricLine.shift(offsetMs: Long): LyricLine = copy(
        startMs = (startMs + offsetMs).coerceAtLeast(0),
        endMs = (endMs + offsetMs).coerceAtLeast(0),
        words = words.map { it.copy(startMs = it.startMs + offsetMs, endMs = it.endMs + offsetMs) },
    )

    /** 行结束时间取下一行起点；末行与零长度行补一个可读的驻留时长。 */
    private fun List<LyricLine>.withTailDuration(): List<LyricLine> = mapIndexed { index, line ->
        val nextStart = getOrNull(index + 1)?.startMs ?: (line.startMs + TAIL_DURATION_MS)
        val end = when {
            line.endMs > line.startMs -> line.endMs
            nextStart > line.startMs -> nextStart
            else -> line.startMs + TAIL_DURATION_MS
        }
        line.copy(endMs = end)
    }
}
