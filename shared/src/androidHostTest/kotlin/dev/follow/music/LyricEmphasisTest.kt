package dev.follow.music

import dev.follow.music.core.LyricLine
import dev.follow.music.core.LyricWord
import dev.follow.music.ui.lyrics.wordFloatEm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 逐词上浮效果的纯计算测试。 */
class LyricEmphasisTest {

    @Test
    fun 普通词在整词时长内缓慢上浮() {
        // 动画时长取词长与 1 秒的较大值；弹簧曲线开始时速度接近零，1 秒时接近 0.05em。
        assertEquals(0f, wordFloatEm(0, 400, 0))
        val early = wordFloatEm(0, 400, 50)
        assertTrue(early > 0f && early < 0.05f * 0.05f, "起步应是缓加速而不是瞬间顶起")
        val half = wordFloatEm(0, 400, 500)
        assertTrue(half > 0f && half < 0.05f)
        val full = wordFloatEm(0, 400, 1_000)
        assertTrue(full > 0.045f && full <= 0.05f)
        assertEquals(0.05f, wordFloatEm(0, 400, 5_000), 1e-4f)
        // 背景人声的上浮幅度是普通词的两倍。
        assertEquals(0.1f, wordFloatEm(0, 400, 5_000, isBacking = true), 1e-4f)
    }

    @Test
    fun 长词按自己的时长缓慢上浮() {
        // 2000ms 的词按自身时长缩放，1 秒时尚未升满，4 秒时达到最终高度。
        val mid = wordFloatEm(0, 2_000, 1_000)
        assertTrue(mid > 0f && mid < 0.05f * 0.9f)
        val end = wordFloatEm(0, 2_000, 2_000)
        assertTrue(end > 0.045f && end <= 0.05f)
        assertEquals(0.05f, wordFloatEm(0, 2_000, 4_000), 1e-4f)
    }

    @Test
    fun 文本类型与词结构保持兼容() {
        val line = LyricLine(
            startMs = 0L,
            endMs = 1_000L,
            text = "夜色",
            words = listOf(LyricWord("夜", 0L, 500L), LyricWord("色", 500L, 1_000L)),
        )
        assertEquals("夜色", line.text)
    }
}
