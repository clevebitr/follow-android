package dev.follow.music.core

/**
 * 浮层要画的那几行。
 *
 * [from]..[to] 是上下文窗口，[current] 是正在唱的那一行；
 * 没有歌词时返回 null，由调用方显示占位文案。
 */
data class FloatingLyricsWindow(
    val from: Int,
    val current: Int,
    val to: Int,
) {
    val indices: IntRange
        get() = from..to
}

/**
 * 按播放位置选出当前行与上下文行。
 *
 * 时间轴边界处的行为固定：还没唱到第一行时当前行是第一行，
 * 唱过最后一行时停在最后一行，避免浮层在片头片尾反复跳动。
 */
fun floatingLyricsWindow(
    lines: List<LyricLine>,
    positionMs: Long,
    contextLines: Int,
): FloatingLyricsWindow? =
    floatingLyricsWindowAt(lines, currentLineIndex(lines, positionMs), contextLines)

/**
 * 已经知道当前行下标时用这个，省掉一次二分。
 *
 * 刻意不写成 `floatingLyricsWindow` 的重载：`Int` 实参会优先绑到 `Int` 参数上，
 * 位置写成字面量（`1500`）时会被误当成行下标，而且不会报错。
 */
fun floatingLyricsWindowAt(
    lines: List<LyricLine>,
    current: Int,
    contextLines: Int,
): FloatingLyricsWindow? {
    if (lines.isEmpty() || current !in lines.indices) return null

    val context = contextLines.coerceIn(0, FloatingLyricsLimits.ContextLinesMax)
    return FloatingLyricsWindow(
        from = (current - context).coerceAtLeast(0),
        current = current,
        to = (current + context).coerceAtMost(lines.lastIndex),
    )
}

/**
 * 当前行的下标：二分找到起点不晚于 [positionMs] 的最后一行。
 *
 * 行与行之间的空隙算作上一行还在唱，这样浮层不会在间隙里闪回上一行结尾。
 */
fun currentLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1

    var low = 0
    var high = lines.lastIndex
    var found = 0
    while (low <= high) {
        val middle = (low + high) / 2
        if (lines[middle].startMs <= positionMs) {
            found = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return found
}
