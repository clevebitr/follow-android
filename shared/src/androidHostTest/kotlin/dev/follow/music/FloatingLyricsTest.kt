package dev.follow.music

import dev.follow.music.core.FloatingLyricsPlacement
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.LyricClock
import dev.follow.music.core.LyricLine
import dev.follow.music.core.currentLineIndex
import dev.follow.music.core.FloatingLyricsMotion
import dev.follow.music.core.FloatingLyricsStyleSpec
import dev.follow.music.core.floatingLyricsOffsets
import dev.follow.music.core.lineLightProgress
import dev.follow.music.core.preExpandLeadMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 悬浮歌词纯逻辑测试：选行、时钟外推、位置换算与设置默认值。 */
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
        assertEquals(-1, currentLineIndex(emptyList(), 0))
    }

    @Test
    fun 行与行之间的空隙算作上一行还在唱() {
        // 第一行在 800ms 结束、第二行在 1200ms 开始，中间的空隙仍归属第一行。
        val gapped = listOf(line(0, 800), line(1_200, 2_000))
        assertEquals(0, currentLineIndex(gapped, 900))
        assertEquals(0, currentLineIndex(gapped, 1_199))
        assertEquals(1, currentLineIndex(gapped, 1_200))
    }

    @Test
    fun 播放中按消逝时间外推且小偏差不打断() {
        val clock = LyricClock()
        clock.report(positionMs = 10_000, isPlaying = true, nowMs = 0)

        // 两次上报之间没有新数据时继续外推。
        assertEquals(10_250, clock.positionAt(250))

        // 上报值与外推值相差 50ms 时保留原基准，继续按本地时间外推。
        clock.report(positionMs = 10_350, isPlaying = true, nowMs = 300)
        assertEquals(10_500, clock.positionAt(500))
    }

    @Test
    fun 大偏差直接对齐() {
        val clock = LyricClock()
        clock.report(positionMs = 10_000, isPlaying = true, nowMs = 0)

        // 拖动进度后上报值远超外推值，直接对齐到上报值。
        clock.report(positionMs = 40_000, isPlaying = true, nowMs = 100)
        assertEquals(40_100, clock.positionAt(200))
    }

    @Test
    fun 暂停冻结且恢复时以新上报为准() {
        val clock = LyricClock()
        clock.report(positionMs = 5_000, isPlaying = true, nowMs = 0)
        clock.report(positionMs = 5_500, isPlaying = false, nowMs = 500)

        // 暂停后本地时间继续流逝，位置保持不变。
        assertEquals(5_500, clock.positionAt(9_000))

        // 恢复播放时直接采用播放器上报的位置。
        clock.report(positionMs = 5_500, isPlaying = true, nowMs = 9_500)
        assertEquals(6_000, clock.positionAt(10_000))
    }

    @Test
    fun 默认设置是关闭且未锁定并且样式可序列化往返() {
        val settings = FloatingLyricsSettings()
        assertEquals(false, settings.enabled)
        assertEquals(false, settings.locked)
        assertEquals(FloatingLyricsPlacement(), settings.placement)

        val style = FloatingLyricsStyle(textSizeSp = 30f, textColorArgb = 0xFF00FF00)
        assertEquals(30f, style.copy().textSizeSp)
        assertEquals(0xFF00FF00, style.copy().textColorArgb)
        // 仅包含 400/500/700 字重的系统字体会把 600 回退为 Medium，因此默认字重必须为 700。
        assertEquals(700, style.fontWeight)
    }

    @Test
    fun 位置分数按窗口中心换算成左上角() {
        val offsets = floatingLyricsOffsets(
            placement = FloatingLyricsPlacement(xFraction = 0.5f, yFraction = 0.72f),
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            windowWidthPx = 400,
            windowHeightPx = 120,
        )
        // 横向居中时减去半个窗口宽度，而非半个屏幕宽度。
        assertEquals(340, offsets.x)
        assertEquals(1668, offsets.y)
    }

    @Test
    fun 越界分数被钳进屏幕() {
        fun offsetsAt(fraction: Float) = floatingLyricsOffsets(
            placement = FloatingLyricsPlacement(xFraction = fraction, yFraction = fraction),
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            windowWidthPx = 400,
            windowHeightPx = 120,
        )

        // 中心分数接近 0 时浮层仍限制在屏幕内，左上角坐标为 0。
        assertEquals(0, offsetsAt(0.02f).x)
        assertEquals(0, offsetsAt(0.02f).y)
        // 右端与底端同样按窗口尺寸限制在屏幕内。
        assertEquals(680, offsetsAt(1f).x)
        assertEquals(2280, offsetsAt(1f).y)
    }

    @Test
    fun 屏幕尺寸缺失或窗口比屏幕还大时退回原点() {
        val placement = FloatingLyricsPlacement()
        val noScreen = floatingLyricsOffsets(placement, 0, 0, 400, 120)
        assertEquals(0, noScreen.x)
        assertEquals(0, noScreen.y)

        val wideWindow = floatingLyricsOffsets(placement, 1080, 2400, 1200, 2600)
        assertEquals(0, wideWindow.x)
        assertEquals(0, wideWindow.y)
    }

    @Test
    fun 没有逐字时间轴的行整行点亮而不按比例切一半() {
        val line = line(1_000, 3_000)

        // 尚未到达行首时整行都不点亮。
        assertEquals(0f, lineLightProgress(999, line))
        // 到达行首后开始点亮，并在 LineLightMs 内达到最亮。
        assertEquals(0f, lineLightProgress(1_000, line))
        assertEquals(0.5f, lineLightProgress(1_000 + FloatingLyricsMotion.LineLightMs / 2, line))
        // 直接跳到行中间时整行立即点亮，不按比例显示部分进度。
        assertEquals(1f, lineLightProgress(2_500, line))
    }

    @Test
    fun 换行缓动端点固定且单调递增() {
        assertEquals(0f, FloatingLyricsMotion.lineEase(0f))
        assertEquals(1f, FloatingLyricsMotion.lineEase(1f))

        var previous = 0f
        for (step in 1..10) {
            val value = FloatingLyricsMotion.lineEase(step / 10f)
            assertTrue(value >= previous, "缓动回退了：$step -> $value")
            previous = value
        }
    }

    @Test
    fun 样式参数表与默认样式自洽() {
        // 各滑杆的默认值位于自身范围内，步长为正。
        val style = FloatingLyricsStyle()
        FloatingLyricsStyleSpec.sliders.forEach { slider ->
            assertTrue(slider.min < slider.max, "${slider.label} 范围无效")
            assertTrue(slider.step > 0f, "${slider.label} 步长无效")
            val value = slider.read(style)
            assertTrue(value in slider.min..slider.max, "${slider.label} 默认值越界：$value")
            assertTrue(slider.steps > 0, "${slider.label} 没有可用档位")
        }

        // 默认字重必须在可选项内，否则设置页无法显示选中状态。
        assertTrue(FloatingLyricsStyleSpec.weights.any { it.first == style.fontWeight })

        // 各预设名称互不相同，且第一个是默认样式。
        assertEquals(FloatingLyricsStyle(), FloatingLyricsStyleSpec.presets.first().style)
        assertEquals(
            FloatingLyricsStyleSpec.presets.size,
            FloatingLyricsStyleSpec.presets.map { it.label }.distinct().size,
        )
    }

    @Test
    fun 历史存档里系统字体没有的字重被收拢到最近的档位() {
        assertEquals(400, FloatingLyricsStyleSpec.normalizedWeight(400))
        assertEquals(500, FloatingLyricsStyleSpec.normalizedWeight(500))
        assertEquals(700, FloatingLyricsStyleSpec.normalizedWeight(700))
        // 600 与 500 和 700 距离相同，取更粗的一侧。
        assertEquals(700, FloatingLyricsStyleSpec.normalizedWeight(600))
        // 超出范围的字重取最近的可用端点。
        assertEquals(400, FloatingLyricsStyleSpec.normalizedWeight(100))
        assertEquals(700, FloatingLyricsStyleSpec.normalizedWeight(900))
    }

    @Test
    fun 词起始后上浮并停在高处() {
        assertEquals(0f, FloatingLyricsMotion.wordLift(0f))
        assertEquals(0f, FloatingLyricsMotion.wordLift(-50f))

        // 起始后逐步上升，且单调递增。
        var previous = 0f
        for (step in 1..8) {
            val value = FloatingLyricsMotion.wordLift(step * 80f)
            assertTrue(value > previous, "上浮回退了：${step * 80}ms -> $value")
            previous = value
        }
        assertEquals(1f, FloatingLyricsMotion.wordLift(2_000f), 0.001f)
    }

    @Test
    fun 预扩宽度按句长提前并夹在上下限内() {
        // 常规句提前三分之一时长。
        assertEquals(300L, preExpandLeadMs(line(0, 900)))
        // 长句最多提前 700ms。
        assertEquals(700L, preExpandLeadMs(line(0, 9_000)))
        // 短句至少提前 280ms，大于宽度过渡本身的 240ms，避免宽度尚未展开就换行。
        assertEquals(280L, preExpandLeadMs(line(0, 200)))
        // 行时长为 0 时无法判断，不提前展开。
        assertEquals(0L, preExpandLeadMs(line(1_000, 1_000)))
    }
}
