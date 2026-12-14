package dev.follow.music

import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.LyricClock
import dev.follow.music.core.LyricLine
import dev.follow.music.core.currentLineIndex
import dev.follow.music.core.floatingLyricsWindow
import dev.follow.music.core.floatingLyricsWindowAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 悬浮歌词的纯逻辑：选行、时钟外推与设置默认值。 */
class FloatingLyricsTest {

    private fun line(start: Long, end: Long, text: String = "第 ${start}ms 行") =
        LyricLine(startMs = start, endMs = end, text = text)

    private val lines = listOf(
        line(0, 1000),
        line(1000, 2000),
        line(2000, 3000),
        line(3000, 4000),
    )

    @Test
    fun 当前行按起点二分定位() {
        assertEquals(0, currentLineIndex(lines, 0))
        assertEquals(0, currentLineIndex(lines, 999))
        assertEquals(1, currentLineIndex(lines, 1000))
        assertEquals(3, currentLineIndex(lines, 9_999))
    }

    @Test
    fun 空歌词没有可显示的行() {
        assertNull(floatingLyricsWindow(emptyList(), 0, 1))
        assertEquals(-1, currentLineIndex(emptyList(), 0))
    }

    @Test
    fun 上下文窗口在两端夹住() {
        assertEquals(0..2, floatingLyricsWindow(lines, 1500, 1)?.indices)
        assertEquals(0..1, floatingLyricsWindow(lines, 0, 1)?.indices)
        assertEquals(2..3, floatingLyricsWindow(lines, 3500, 1)?.indices)
        // 只显示当前行
        assertEquals(1..1, floatingLyricsWindow(lines, 1500, 0)?.indices)
        assertEquals(3, floatingLyricsWindow(lines, 3500, 1)?.current)
    }

    @Test
    fun 已知当前行下标时窗口一致() {
        assertEquals(floatingLyricsWindow(lines, 1_500, 1), floatingLyricsWindowAt(lines, 1, 1))
        assertNull(floatingLyricsWindowAt(lines, -1, 1))
        assertNull(floatingLyricsWindowAt(lines, 99, 1))
    }

    @Test
    fun 播放中按消逝时间外推且小偏差不打断() {
        val clock = LyricClock()
        clock.report(positionMs = 10_000, isPlaying = true, nowMs = 0)

        // 两帧之间没有上报：继续外推
        assertEquals(10_250, clock.positionAt(250))

        // 上报值与外推值只差 50ms：不重排基准，继续按本地消逝时间外推
        clock.report(positionMs = 10_350, isPlaying = true, nowMs = 300)
        assertEquals(10_500, clock.positionAt(500))
    }

    @Test
    fun 大偏差直接对齐() {
        val clock = LyricClock()
        clock.report(positionMs = 10_000, isPlaying = true, nowMs = 0)

        // 拖动进度：上报值远超外推
        clock.report(positionMs = 40_000, isPlaying = true, nowMs = 100)
        assertEquals(40_100, clock.positionAt(200))
    }

    @Test
    fun 暂停冻结且恢复时以新上报为准() {
        val clock = LyricClock()
        clock.report(positionMs = 5_000, isPlaying = true, nowMs = 0)
        clock.report(positionMs = 5_500, isPlaying = false, nowMs = 500)

        // 暂停后时间流逝，位置不动
        assertEquals(5_500, clock.positionAt(9_000))

        // 恢复播放：播放器上报的位置可能是暂停点，直接采纳
        clock.report(positionMs = 5_500, isPlaying = true, nowMs = 9_500)
        assertEquals(6_000, clock.positionAt(10_000))
    }

    @Test
    fun 默认设置是关闭且样式可序列化往返() {
        val settings = FloatingLyricsSettings()
        assertEquals(false, settings.enabled)
        assertEquals(1, settings.style.contextLines)

        val style = FloatingLyricsStyle(textSizeSp = 30f, highlightColorArgb = 0xFF00FF00)
        assertEquals(30f, style.copy().textSizeSp)
        assertEquals(0xFF00FF00, style.copy().highlightColorArgb)
    }
}
