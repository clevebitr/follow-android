package dev.follow.music.core

/**
 * 当前行的下标：二分找到起点不晚于 [positionMs] 的最后一行。
 *
 * 行与行之间的空隙算作上一行还在唱，这样浮层不会在间隙里闪回上一行结尾。
 * 浮层只画当前行，因此除了「有没有歌词」之外，选行只需要这一个下标。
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
