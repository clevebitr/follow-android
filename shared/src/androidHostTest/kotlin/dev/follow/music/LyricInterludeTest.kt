package dev.follow.music

import dev.follow.music.core.LyricLine
import dev.follow.music.ui.lyrics.LYRIC_GAP_MIN_MS
import dev.follow.music.ui.lyrics.interludeDotsFrame
import dev.follow.music.ui.lyrics.lyricGaps
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 前奏与间奏的等待圆点：间隔识别与演出曲线。 */
class LyricInterludeTest {

    private fun line(startMs: Long, endMs: Long) =
        LyricLine(startMs = startMs, endMs = endMs, text = "第 ${startMs}ms 行")

    @Test
    fun 前奏足够长时生成圆点行() {
        val gaps = lyricGaps(listOf(line(6_000, 8_000)))

        assertEquals(1, gaps.size)
        assertEquals(0L, gaps[0].startMs)
        assertEquals(6_000L, gaps[0].endMs)
        assertEquals(0, gaps[0].beforeLine)
        assertTrue(gaps[0].isIntro)
    }

    @Test
    fun 前奏太短不生成圆点行() {
        assertTrue(lyricGaps(listOf(line(LYRIC_GAP_MIN_MS - 1, 6_000))).isEmpty())
    }

    @Test
    fun 普通行尾紧贴下一行行首时不生成圆点行() {
        // 标准 LRC 的行尾就是下一行行首，没有空白可用
        val lines = listOf(line(0, 4_000), line(4_000, 8_000), line(8_000, 12_000))
        assertTrue(lyricGaps(lines).isEmpty())
    }

    @Test
    fun 真实间奏生成圆点行并挂到下一行之前() {
        val lines = listOf(line(0, 3_000), line(9_000, 12_000))
        val gaps = lyricGaps(lines)

        assertEquals(1, gaps.size)
        assertEquals(3_000L, gaps[0].startMs)
        assertEquals(9_000L, gaps[0].endMs)
        assertEquals(1, gaps[0].beforeLine)
        assertFalse(gaps[0].isIntro)
    }

    @Test
    fun 短间奏不生成圆点行() {
        val lines = listOf(line(0, 3_000), line(3_500, 6_000))
        assertTrue(lyricGaps(lines).isEmpty())
    }

    @Test
    fun 零长度行不抢圆点行的起点() {
        val lines = listOf(line(2_000, 2_000), line(9_000, 12_000))
        val gaps = lyricGaps(lines)

        // 首行起点 2s 不足阈值；第二段因为行本身零长度，不生成圆点
        assertTrue(gaps.isEmpty())
    }

    @Test
    fun 圆点演出按间隔时长编排() {
        // 8s 前奏：主体 7s，每颗分段约 2.58s；5.6s 时前两颗已点亮，第三颗正在亮
        val frame = interludeDotsFrame(elapsedMs = 5_600, durationMs = 8_000, isIntro = true)

        assertTrue(frame.visible)
        assertEquals(1f, frame.opacity, 0.001f)
        assertEquals(0.9f, frame.dot0, 0.001f)
        assertEquals(0.9f, frame.dot1, 0.001f)
        assertTrue(frame.dot2 in 0.21f..0.89f, "第三颗应处于点亮过程中：${frame.dot2}")
    }

    @Test
    fun 间奏开始先留入场延迟() {
        // 非前奏的间奏：前 500ms 圆点占位但不显示
        val frame = interludeDotsFrame(elapsedMs = 200, durationMs = 8_000, isIntro = false)
        assertFalse(frame.visible)
    }

    @Test
    fun 间隔结束前圆点收干净() {
        val frame = interludeDotsFrame(elapsedMs = 8_000, durationMs = 8_000, isIntro = true)
        assertFalse(frame.visible)
    }

    @Test
    fun 间隔过短不显示圆点() {
        assertFalse(interludeDotsFrame(500, 1_500, isIntro = true).visible)
        assertFalse(interludeDotsFrame(0, 0, isIntro = true).visible)
    }

    @Test
    fun 呼吸缩放不超过上限且不落到零() {
        val durationMs = 12_000L
        var sawGrow = false
        var previous = 1f
        for (step in 0..durationMs step 100) {
            val frame = interludeDotsFrame(step, durationMs, isIntro = true)
            if (!frame.visible) continue
            assertTrue(frame.scale in 0.4f..1.251f, "缩放越界：${step}ms -> ${frame.scale}")
            if (frame.scale > previous + 0.01f) sawGrow = true
            previous = frame.scale
        }
        assertTrue(sawGrow, "呼吸阶段应当有缩放起伏")
    }
}
