package dev.follow.music.core

/**
 * 返回当前应显示的歌词行下标：二分查找起点不晚于 [positionMs] 的最后一行。
 *
 * 相邻两行之间的空隙归到上一行，避免浮层在空隙中提前切换或闪动。
 * 浮层只绘制当前一行，因此除空歌词外，选行只需要这一个下标。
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
