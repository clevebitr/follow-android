package dev.follow.music.ui.lyrics

import dev.follow.music.core.LyricLine

/**
 * 逐字擦色的几何计算。
 *
 * 字符时间表、当前字符与视觉行裁剪带都由纯函数计算，与绘制分离。
 * 折行歌词的分带逻辑因此可在 JVM 侧单测，绘制层只按结果裁剪与填色。
 */

/** 擦色当前到达的字符，以及该字符已播放的比例。 */
internal class CharSweep(val charIndex: Int, val fraction: Float)

/** 一个视觉行的裁剪范围。[fullRow] 为真表示该行已唱完，可整行点亮。 */
internal data class SweepBand(val topPx: Float, val bottomPx: Float, val fullRow: Boolean)

/**
 * 行内播放进度，0 为行首，1 为行尾。
 *
 * 行时长无效时返回 null，此时无法判断播放位置，调用方应整行点亮。
 */
internal fun lineProgress(timeMs: Long, lineStartMs: Long, lineEndMs: Long): Float? {
    val span = (lineEndMs - lineStartMs).toFloat()
    if (span <= 0f) return null
    return ((timeMs - lineStartMs) / span).coerceIn(0f, 1f)
}

/**
 * 每个字符的演唱起点，映射到行内 0..1 范围。
 *
 * 词文本拼接后必须与整行文本一致；不一致或词数不足两段时返回 null，
 * 调用方应改为整行点亮，避免按错误的分词推算字符位置。
 */
internal fun charProgressTimes(line: LyricLine): FloatArray? {
    val text = line.text
    if (text.isEmpty()) return null

    val words = line.words
    if (words.size < 2) return null

    val span = (line.endMs - line.startMs).toFloat()
    if (span <= 0f) return null

    if (words.joinToString(separator = "") { it.text } != text) return null

    val times = FloatArray(text.length) { 1f }
    var cursor = 0

    for (word in words) {
        val length = word.text.length
        if (length == 0) continue

        for (offset in 0 until length) {
            if (cursor >= times.size) break
            // 词内没有逐字时间，按字数均分该词的演唱区间。
            val charMs = word.startMs + (word.endMs - word.startMs) * offset / length
            times[cursor] = ((charMs - line.startMs) / span).coerceIn(0f, 1f)
            cursor++
        }
    }

    for (index in cursor until times.size) {
        times[index] = 1f
    }

    // 源数据中个别词的顺序可能颠倒，转换后时间会回退，这里强制保持单调不减。
    for (index in 1 until times.size) {
        if (times[index] < times[index - 1]) times[index] = times[index - 1]
    }

    return times
}

/** 行内进度对应的字符与该字符内部的推进比例；进度未到行首时返回 null。 */
internal fun charSweep(times: FloatArray, progress: Float): CharSweep? {
    if (times.isEmpty()) return null

    var index = times.lastIndex
    while (index >= 0 && times[index] > progress) index--
    if (index < 0) return null

    val start = times[index]
    val end = times.getOrElse(index + 1) { 1f }
    val fraction = if (end > start) {
        ((progress - start) / (end - start)).coerceIn(0f, 1f)
    } else {
        1f
    }

    return CharSweep(charIndex = index, fraction = fraction)
}

/**
 * 从首行到 [rowIndex] 的裁剪带。
 *
 * 折行歌词需按视觉行分段：擦色位置只作用于所在的视觉行，
 * 之前的视觉行整行点亮，否则上一行尾部会因横坐标越界而不显示。
 */
internal fun sweepBands(
    rowTops: List<Float>,
    rowBottoms: List<Float>,
    rowIndex: Int,
): List<SweepBand> {
    if (rowTops.isEmpty() || rowTops.size != rowBottoms.size) return emptyList()

    val last = rowIndex.coerceIn(0, rowTops.lastIndex)
    return (0..last).map { row ->
        SweepBand(
            topPx = rowTops[row],
            bottomPx = rowBottoms[row],
            fullRow = row < last,
        )
    }
}
