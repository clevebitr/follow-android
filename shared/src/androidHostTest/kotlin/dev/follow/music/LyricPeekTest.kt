package dev.follow.music

import dev.follow.music.core.LyricLine
import dev.follow.music.ui.lyrics.currentLyricMainLineIndex
import kotlin.test.Test
import kotlin.test.assertEquals

/** 胶囊歌词预览的选行：与歌词页主行口径一致。 */
class LyricPeekTest {

    private fun line(
        startMs: Long,
        endMs: Long,
        text: String = "第 ${startMs}ms 行",
        isBacking: Boolean = false,
    ) = LyricLine(startMs = startMs, endMs = endMs, text = text, isBacking = isBacking)

    @Test
    fun 空歌词没有可显示的行() {
        assertEquals(-1, currentLyricMainLineIndex(emptyList(), 0))
    }

    @Test
    fun 按主行起点定位并保留句间空隙的上一句() {
        val lines = listOf(
            line(1_000, 2_000),
            line(3_000, 4_500),
            line(6_000, 7_000),
        )
        assertEquals(0, currentLyricMainLineIndex(lines, 0))
        assertEquals(0, currentLyricMainLineIndex(lines, 1_000))
        assertEquals(0, currentLyricMainLineIndex(lines, 2_800))
        assertEquals(1, currentLyricMainLineIndex(lines, 3_000))
        assertEquals(2, currentLyricMainLineIndex(lines, 9_999))
    }

    @Test
    fun 和声副行归到所挂主行并按更早起点起算() {
        val lines = listOf(
            line(2_000, 4_000, "主行"),
            line(1_000, 4_500, "副行", isBacking = true),
            line(5_000, 6_000, "下一句"),
        )
        assertEquals(0, currentLyricMainLineIndex(lines, 1_000))
        assertEquals(0, currentLyricMainLineIndex(lines, 1_999))
        assertEquals(0, currentLyricMainLineIndex(lines, 4_800))
        assertEquals(2, currentLyricMainLineIndex(lines, 5_000))
    }

    @Test
    fun 首行就是和声副行时按普通行处理() {
        val lines = listOf(
            line(500, 1_500, "首行副声", isBacking = true),
            line(2_000, 3_000, "下一句"),
        )
        assertEquals(0, currentLyricMainLineIndex(lines, 500))
        assertEquals(1, currentLyricMainLineIndex(lines, 2_000))
    }
}
