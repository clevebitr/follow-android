package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.core.LyricLine
import dev.follow.music.core.LyricWord

/**
 * 歌词解析。
 *
 * 需要同时支持四种格式：
 *  - 标准 LRC：`[mm:ss.xx]`，可一行多时间戳，可带 `[offset:]`；
 *  - 增强 LRC：行内 `<mm:ss.xx>` 词级时间戳；
 *  - 网易云 yrc：`[行起始,行时长](词起始,词时长,0)文字…`，个别行是 JSON 格式的版权信息；
 *  - QQ 音乐 QRC：`[行起始,行时长]文字(词起始,词时长)…`。
 *
 * 统一输出行级时间轴与可选的词级时间轴，供渲染层按演唱进度做逐字点亮。
 */
// yrc 词时间是绝对毫秒，不可当偏移
// agents see: .agents/memories/codes/lyrics-LrcParser.md#LRC 与 yrc 的格式差异
// 整行圆括号按和声副行解析
// agents see: .agents/memories/codes/lyrics-LrcParser.md#和声副行的括号判定
// 行首「名字：」按对唱歌手前缀解析
// agents see: .agents/memories/codes/lyrics-LrcParser.md#对唱歌手前缀解析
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

        val parsed = when {
            looksLikeQrc(text) -> parseQrc(text)
            looksLikeYrc(text) -> parseYrc(text)
            else -> parseLrc(text)
        }.map { it.shift(offset) }
            .filter { it.text.isNotBlank() || it.words.isNotEmpty() }
            .sortedBy { it.startMs }
        val lines = applyDuetSpeakers(parsed).withTailDuration()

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
            if (words.isEmpty()) {
                // QRC 行没有词级时间戳时（如单独的「艺术家：」标记行）仍保留行文本。
                val plain = body.trim()
                if (plain.isNotBlank()) {
                    lines += LyricLine(
                        startMs = start,
                        endMs = if (duration > 0L) start + duration else start,
                        text = plain,
                    )
                }
                continue
            }

            val content = words.joinToString(separator = "") { it.text }
            if (content.isBlank()) continue

            val backing = isWrappedByParens(content)
            val finalWords = if (backing) stripOuterParensFromWords(words) else words
            val finalContent = finalWords.joinToString(separator = "") { it.text }
            if (finalContent.isBlank()) continue

            lines += LyricLine(
                startMs = start,
                endMs = if (duration > 0L) start + duration else (finalWords.lastOrNull()?.endMs ?: start),
                text = finalContent,
                words = finalWords,
                isBacking = backing,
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
            if (joined.isBlank()) {
                // yrc 行没有词级时间戳时（如单独的「艺术家：」标记行）仍保留行文本。
                val plain = body.trim()
                if (plain.isNotBlank() && !plain.startsWith("{")) {
                    lines += LyricLine(
                        startMs = start,
                        endMs = start + duration,
                        text = plain,
                    )
                }
                continue
            }

            val backing = isWrappedByParens(joined)
            val finalWords = if (backing) stripOuterParensFromWords(words) else words
            val finalContent = finalWords.joinToString(separator = "") { it.text }
            if (finalContent.isBlank()) continue

            lines += LyricLine(
                startMs = start,
                endMs = start + duration,
                text = finalContent,
                words = finalWords,
                isBacking = backing,
            )
        }

        return lines
    }

    private fun parseLrc(text: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        var pendingUntimedSpeaker: String? = null

        for (raw in text.lines()) {
            val matches = TIMESTAMP.findAll(raw).toList()
            if (matches.isEmpty()) {
                // 没有时间轴的「艺术家：」标签行作用到下一句带时间轴的歌词。
                val marker = splitDuetPrefix(raw.trim())
                if (marker != null && marker.content.isBlank()) {
                    pendingUntimedSpeaker = marker.name
                }
                continue
            }

            val body = raw.substring(matches.last().range.last + 1)
            val wordStamps = INLINE_WORD.findAll(body).map { it.toMillis() }.toList()
            var content = if (wordStamps.isEmpty()) body.trim() else INLINE_WORD.replace(body, "").trim()
            if (content.isBlank()) continue

            val backing = isWrappedByParens(content)
            if (backing) content = stripOuterParens(content)
            val words = splitWords(content, wordStamps)

            var pending = pendingUntimedSpeaker
            for (match in matches) {
                val start = match.toMillis()
                if (pending != null) {
                    // 先插一行同时间戳的标记，交给 applyDuetSpeakers 删行并把标签落到下句。
                    lines += LyricLine(startMs = start, endMs = start, text = "$pending：")
                    pending = null
                    pendingUntimedSpeaker = null
                }
                lines += LyricLine(
                    startMs = start,
                    endMs = start,
                    text = content,
                    words = words,
                    isBacking = backing,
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

    /**
     * 整行被圆括号包裹时按和声/对唱副行处理。
     *
     * 网易云 yrc 与 QQ QRC 都用这种写法标记背景人声；括号内为空时不当作副行，
     * 避免把纯符号行误判。
     */
    private fun isWrappedByParens(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 3) return false
        val first = trimmed.first()
        val last = trimmed.last()
        val matchingClose = when (first) {
            '(' -> ')'
            '（' -> '）'
            else -> return false
        }
        if (last != matchingClose) return false

        // 首字符必须一直配到末字符：像「(A) 间奏 (B)」这种首尾刚好是括号的行不能当成副行。
        var depth = 0
        for ((index, char) in trimmed.withIndex()) {
            if (char == '(' || char == '（') {
                depth++
            } else if (char == ')' || char == '）') {
                depth--
                if (depth < 0 || (depth == 0 && index != trimmed.lastIndex)) return false
            }
        }
        return depth == 0 && trimmed.substring(1, trimmed.length - 1).isNotBlank()
    }

    private fun stripOuterParens(text: String): String {
        val trimmed = text.trim()
        return trimmed.substring(1, trimmed.length - 1).trim()
    }

    /**
     * 去掉词级词表首尾的两个括号字符，其余词与空白原样保留。
     *
     * 与整行同时去括号：行文本由词表重新拼接，保证词文本与整行文本仍然一致，
     * 逐字擦色的字符时间表才不会因为文本对不上而失效。
     */
    private fun stripOuterParensFromWords(words: List<LyricWord>): List<LyricWord> {
        val result = mutableListOf<LyricWord>()

        var skipLeading = true
        for (word in words) {
            var text = word.text
            if (skipLeading) {
                val index = text.indexOfFirst { !it.isWhitespace() }
                if (index >= 0) {
                    text = text.removeRange(index, index + 1)
                    skipLeading = false
                }
            }
            if (text.isNotEmpty()) result += word.copy(text = text)
        }

        for (index in result.lastIndex downTo 0) {
            val word = result[index]
            val lastIndex = word.text.indexOfLast { !it.isWhitespace() }
            if (lastIndex >= 0) {
                val text = word.text.removeRange(lastIndex, lastIndex + 1)
                if (text.isEmpty()) result.removeAt(index) else result[index] = word.copy(text = text)
                break
            }
        }

        return result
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

    /**
     * 解析行首「名字：」对唱歌手前缀，并从正文与词表中同步去掉。
     *
     * 只认 1~12 字的短名字/角色（中英文、数字、空格、斜杠与常见人名符号），
     * 排除作词/作曲/编曲等制作信息；斜杠可写双人名如「A/B：」。
     * 冒号后没有正文的单独标签行（如「艺术家：」换行后再写歌词）只更新当前歌手，
     * 该行本身丢弃，小标签落到下一句主行上。
     */
    private fun applyDuetSpeakers(lines: List<LyricLine>): List<LyricLine> {
        var currentSpeaker: String? = null
        var pendingLabel = false
        val result = mutableListOf<LyricLine>()
        for (line in lines) {
            val prefix = splitDuetPrefix(line.text)
            if (prefix != null) {
                currentSpeaker = prefix.name
                if (prefix.content.isBlank()) {
                    pendingLabel = true
                    continue
                }
                pendingLabel = false
                val droppedWords = line.words.takeIf { words ->
                    words.isNotEmpty() && words.joinToString(separator = "") { it.text } == line.text
                }?.let { words ->
                    dropLeadingChars(words, prefix.dropChars)
                        .takeIf { it.joinToString(separator = "") { word -> word.text } == prefix.content }
                        ?: emptyList()
                } ?: line.words
                result += line.copy(
                    text = prefix.content,
                    words = droppedWords,
                    speaker = prefix.name,
                    speakerMarked = true,
                )
            } else if (currentSpeaker != null) {
                val mark = pendingLabel && !line.isBacking
                if (mark) pendingLabel = false
                result += line.copy(speaker = line.speaker ?: currentSpeaker, speakerMarked = mark)
            } else {
                result += line
            }
        }
        return result
    }

    private class DuetPrefix(val name: String, val content: String, val dropChars: Int)

    private val DUET_NAME_CHARS = Regex("""^[\p{L}\p{N}\p{M}·•・.\-_/／&＆\s]+$""")

    /** 单字与短缩写要整词排除，避免误伤名字里带「曲」「词」的歌手。 */
    private val CREDIT_EXACT = setOf(
        "词", "曲", "词曲", "词作者", "曲作者", "op", "sp", "p", "a&r", "http", "https",
    )

    private val CREDIT_KEYWORDS = listOf(
        "作词", "作曲", "编曲", "制作", "监制", "出品", "发行", "混音", "母带", "录音", "配唱",
        "和声", "吉他", "贝斯", "键盘", "弦乐", "管乐", "统筹", "企划", "策划", "版权", "翻唱",
        "原唱", "演唱", "人声", "编辑", "lyric", "composer", "arranger", "producer", "mix",
        "master", "vocal", "music", "words", "written",
    )

    private fun splitDuetPrefix(text: String): DuetPrefix? {
        val colon = text.indexOfFirst { it == '：' || it == ':' }
        if (colon <= 0) return null
        val rawName = text.substring(0, colon).trim()
        if (rawName.isEmpty() || rawName.length > 12) return null
        if (!rawName.any { it.isLetter() } || !DUET_NAME_CHARS.matches(rawName)) return null
        if (isCreditName(rawName)) return null
        val rest = text.substring(colon + 1).trimStart()
        if (rest.startsWith("//")) return null
        // 只有查找冒号与剩余文本：rest 为空时是单独标签行，dropChars 取整行长度。
        return DuetPrefix(name = rawName, content = rest, dropChars = text.length - rest.length)
    }

    private fun isCreditName(rawName: String): Boolean {
        val normalized = rawName.filterNot { it.isWhitespace() }.lowercase()
        if (normalized in CREDIT_EXACT) return true
        return CREDIT_KEYWORDS.any { keyword -> normalized.contains(keyword) }
    }

    /** 从词表头部删掉指定字符数，余下词保留各自时间。 */
    private fun dropLeadingChars(words: List<LyricWord>, count: Int): List<LyricWord> {
        if (count <= 0) return words
        var remaining = count
        val result = mutableListOf<LyricWord>()
        for (word in words) {
            if (remaining <= 0) {
                result += word
                continue
            }
            val text = word.text
            if (text.length <= remaining) {
                remaining -= text.length
                continue
            }
            val trimmed = text.substring(remaining)
            remaining = 0
            if (trimmed.isNotEmpty()) result += word.copy(text = trimmed)
        }
        return result
    }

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
