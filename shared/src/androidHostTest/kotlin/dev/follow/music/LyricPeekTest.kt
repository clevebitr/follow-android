package dev.follow.music

import dev.follow.music.core.LyricLine
import dev.follow.music.ui.lyrics.currentLyricMainLineIndex
import dev.follow.music.ui.lyrics.lyricPeekFitScale
import dev.follow.music.ui.lyrics.lyricPeekSwitchDistance
import kotlin.test.Test
import kotlin.test.assertEquals

/** 胶囊歌词预览的选行测试：规则与歌词页主行一致。 */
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

    @Test
    fun 胶囊预览默认保持与视口相同的缩放() {
        assertEquals(0.55f, lyricPeekFitScale(600f, 300f, 858f, 120f))
    }

    @Test
    fun 内容高度超出胶囊时等比缩小() {
        val scale = lyricPeekFitScale(600f, 180f, 858f, 360f)
        assertEquals(0.5f, scale, 0.0001f)
    }

    @Test
    fun 内容宽度超出胶囊时也等比缩小() {
        val scale = lyricPeekFitScale(300f, 600f, 858f, 120f)
        assertEquals(300f / 858f, scale, 0.0001f)
    }

    @Test
    fun 可用尺寸缺失时退回视口缩放不产生零比例() {
        assertEquals(0.55f, lyricPeekFitScale(0f, 0f, 858f, 360f))
    }

    @Test
    fun 胶囊换句行程保证旧行完全越过裁剪上沿() {
        val available = 200f
        val oldHeight = 80f
        val newHeight = 60f
        val gap = 20f
        val distance = lyricPeekSwitchDistance(available, oldHeight, newHeight, gap)
        // 旧行中心移动到 -distance 时，下沿需不高于裁剪区上沿 -available / 2。
        assertEquals(true, -distance + oldHeight / 2f <= -available / 2f)
        // 新行从 +distance 进入时，顶边需不低于裁剪区下沿 available / 2。
        assertEquals(true, distance - newHeight / 2f >= available / 2f)
    }

    @Test
    fun 胶囊换句行程至少拉开相邻两行() {
        val distance = lyricPeekSwitchDistance(100f, 80f, 80f, 20f)
        assertEquals(true, distance >= 100f)
    }
}
