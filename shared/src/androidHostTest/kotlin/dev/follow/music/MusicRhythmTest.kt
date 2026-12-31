package dev.follow.music

import dev.follow.music.core.MusicRhythmSnapshot
import dev.follow.music.core.MusicRhythmSmoother
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 界面侧律动平滑曲线测试：单帧响应受限、曲线压低小值、衰减后归零。 */
class MusicRhythmTest {

    @Test
    fun singleFrameResponseStaysBounded() {
        val smoother = MusicRhythmSmoother()
        smoother.update(0.032f, MusicRhythmSnapshot(level = 1f, bass = 1f, mid = 1f, high = 1f, pulse = 1f, highPulse = 1f))
        assertTrue(smoother.level in 0.05f..0.2f)
        assertTrue(smoother.bass in 0.05f..0.2f)
        assertTrue(smoother.mid in 0.05f..0.2f)
        assertTrue(smoother.high in 0.05f..0.2f)
        assertTrue(smoother.pulse in 0.05f..0.3f)
        assertTrue(smoother.highPulse in 0.05f..0.3f)
    }

    @Test
    fun sustainedInputConvergesAndDecaySettles() {
        val smoother = MusicRhythmSmoother()
        val snapshot = MusicRhythmSnapshot(level = 1f, bass = 1f, mid = 1f, high = 1f, pulse = 1f, highPulse = 1f)
        repeat(120) { smoother.update(0.032f, snapshot) }
        assertTrue(smoother.level > 0.9f)
        assertTrue(smoother.pulse > 0.9f)

        repeat(200) { smoother.decay(0.032f) }
        assertTrue(smoother.isSettled)
        assertTrue(smoother.level < 0.001f)
        assertTrue(smoother.pulse < 0.001f)
        smoother.reset()
        assertEquals(0f, smoother.high)
        assertEquals(0f, smoother.highPulse)
    }
}
