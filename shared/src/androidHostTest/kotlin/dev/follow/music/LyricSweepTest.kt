package dev.follow.music

import dev.follow.music.core.LyricLine
import dev.follow.music.core.LyricWord
import dev.follow.music.ui.lyrics.charProgressTimes
import dev.follow.music.ui.lyrics.charSweep
import dev.follow.music.ui.lyrics.lineProgress
import dev.follow.music.ui.lyrics.sweepBands
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 逐字擦色相关几何计算的测试：字符时间表、字符内进度比例与折行后的裁剪带。 */
class LyricSweepTest {

    private fun line(
        text: String,
        words: List<LyricWord>,
        startMs: Long = 0L,
        endMs: Long = 1_000L,
    ): LyricLine = LyricLine(startMs = startMs, endMs = endMs, text = text, words = words)

    @Test
    fun charTimesSplitEachWordEvenly() {
        val lyric = line(
            text = "abcde",
            words = listOf(
                LyricWord("abc", 0L, 600L),
                LyricWord("de", 600L, 1_000L),
            ),
        )

        val times = assertNotNull(charProgressTimes(lyric))
        assertEquals(5, times.size)
        assertEquals(0f, times[0])
        assertEquals(0.2f, times[1])
        assertEquals(0.4f, times[2])
        assertEquals(0.6f, times[3])
        assertEquals(0.8f, times[4])
    }

    @Test
    fun charTimesRejectLineWithoutWordTiming() {
        assertNull(charProgressTimes(line("abc", emptyList())))
        assertNull(charProgressTimes(line("abc", listOf(LyricWord("abc", 0L, 500L)))))
    }

    @Test
    fun charTimesRejectWordTextMismatch() {
        val lyric = line(
            text = "abc",
            words = listOf(LyricWord("ab", 0L, 500L), LyricWord("d", 500L, 1_000L)),
        )

        assertNull(charProgressTimes(lyric))
    }

    @Test
    fun charTimesStayMonotonicWhenWordsAreOutOfOrder() {
        val lyric = line(
            text = "abcd",
            words = listOf(
                LyricWord("ab", 600L, 800L),
                LyricWord("cd", 0L, 200L),
            ),
        )

        val times = assertNotNull(charProgressTimes(lyric))
        for (index in 1 until times.size) {
            assertTrue(times[index] >= times[index - 1], "字符时间必须单调不减")
        }
    }

    @Test
    fun sweepPicksLastStartedChar() {
        val times = floatArrayOf(0f, 0.2f, 0.4f, 0.6f, 0.8f)

        val second = assertNotNull(charSweep(times, 0.25f))
        assertEquals(1, second.charIndex)
        assertEquals(0.25f, second.fraction, 1e-4f)

        val first = assertNotNull(charSweep(times, 0.05f))
        assertEquals(0, first.charIndex)
        assertEquals(0.25f, first.fraction, 1e-4f)
    }

    @Test
    fun sweepIgnoresProgressBeforeLineStart() {
        val times = floatArrayOf(0.2f, 0.6f)

        assertNull(charSweep(times, 0.1f))
    }

    @Test
    fun sweepFillsLastCharToTheEnd() {
        val times = floatArrayOf(0f, 0.5f)

        val last = assertNotNull(charSweep(times, 1f))
        assertEquals(1, last.charIndex)
        assertEquals(1f, last.fraction)
    }

    @Test
    fun lineProgressNeedsPositiveSpan() {
        assertNull(lineProgress(500L, 1_000L, 1_000L))
        assertEquals(0.5f, lineProgress(1_500L, 1_000L, 2_000L))
        assertEquals(1f, lineProgress(3_000L, 1_000L, 2_000L))
        assertEquals(0f, lineProgress(0L, 1_000L, 2_000L))
    }

    @Test
    fun sweepBandsLitPreviousVisualRows() {
        val bands = sweepBands(
            rowTops = listOf(0f, 40f, 80f),
            rowBottoms = listOf(40f, 80f, 120f),
            rowIndex = 1,
        )

        assertEquals(2, bands.size)
        assertTrue(bands[0].fullRow, "已唱完的视觉行应整行点亮")
        assertEquals(0f, bands[0].topPx)
        assertEquals(40f, bands[0].bottomPx)
        assertFalse(bands[1].fullRow)
        assertEquals(40f, bands[1].topPx)
        assertEquals(80f, bands[1].bottomPx)
    }

    @Test
    fun sweepBandsClampRowIndex() {
        val bands = sweepBands(
            rowTops = listOf(0f, 40f),
            rowBottoms = listOf(40f, 80f),
            rowIndex = 9,
        )

        assertEquals(2, bands.size)
        assertFalse(bands.last().fullRow)
    }

    @Test
    fun sweepBandsEmptyWhenRowsMissing() {
        assertTrue(sweepBands(emptyList(), emptyList(), 0).isEmpty())
        assertTrue(sweepBands(listOf(0f), emptyList(), 0).isEmpty())
    }
}
