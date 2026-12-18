package dev.follow.music

import dev.follow.music.ui.lyrics.LyricSpring
import dev.follow.music.ui.lyrics.LyricSpringSpec
import dev.follow.music.ui.lyrics.lyricScrollSpringSpec
import dev.follow.music.ui.lyrics.solveSpring
import dev.follow.music.ui.lyrics.solveSpringVelocity
import dev.follow.music.ui.lyrics.staggerDelayMs
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 滚动弹簧与阶梯式延迟策略。 */
class LyricMotionTest {

    @Test
    fun 间奏与跳转用临界阻尼慢弹簧() {
        val slow = lyricScrollSpringSpec(isSeek = false, isInterlude = true, intervalMs = 500)
        assertEquals(68f, slow.stiffness)
        assertEquals(1f, slow.dampingRatio, 0.001f, "Seek 与间奏不回弹")

        val seek = lyricScrollSpringSpec(isSeek = true, isInterlude = false, intervalMs = 500)
        assertEquals(slow.stiffness, seek.stiffness)
    }

    @Test
    fun 正常播放时行间隔越短弹簧越硬() {
        val shortGap = lyricScrollSpringSpec(isSeek = false, isInterlude = false, intervalMs = 100)
        val longGap = lyricScrollSpringSpec(isSeek = false, isInterlude = false, intervalMs = 800)

        assertTrue(shortGap.stiffness > longGap.stiffness)
        assertEquals(1.06f, shortGap.dampingRatio, 0.01f)
        assertEquals(1.06f, longGap.dampingRatio, 0.01f)
        assertEquals(195f, shortGap.stiffness, 0.001f)
        assertEquals(150f, longGap.stiffness, 0.001f)
    }

    @Test
    fun 没有上一行时退回慢速弹簧() {
        val spec = lyricScrollSpringSpec(isSeek = false, isInterlude = false, intervalMs = null)
        assertEquals(68f, spec.stiffness)
    }

    @Test
    fun 阶梯延迟从顶部向下累加并逐行衰减() {
        val tops = listOf(0f, 100f, 200f, 300f)
        val heights = listOf(100f, 100f, 100f, 100f)

        // 第 0 行不累积延迟。
        assertEquals(0L, staggerDelayMs(0, 1, tops, heights, 0f, 0f))
        // 第一行增加一个 0.05s 的步长。
        assertEquals(50L, staggerDelayMs(1, 1, tops, heights, 0f, 0f))
        // 焦点行之后的步长按 1/1.05 逐步减小。
        val row2 = staggerDelayMs(2, 1, tops, heights, 0f, 0f)
        val row3 = staggerDelayMs(3, 1, tops, heights, 0f, 0f)
        assertEquals(100L, row2)
        assertEquals(148L, row3)
        assertTrue(row3 - row2 < row2 - 50L, "焦点之后的步长应逐步变小")
    }

    @Test
    fun 被视口上沿裁掉的行不参与延迟累加() {
        val tops = listOf(0f, 100f, 200f)
        val heights = listOf(100f, 100f, 100f)

        // 滚动到 250px 时，前两行已完全移出视口顶部。
        assertEquals(0L, staggerDelayMs(2, 2, tops, heights, scrollTargetPx = 250f, topSpacerPx = 0f))
    }
}

/** 逐行位置弹簧，覆盖速度保留、延迟切换目标与收敛行为。 */
class LyricSpringTest {

    private val spec = lyricScrollSpringSpec(isSeek = false, isInterlude = false, intervalMs = 200)

    @Test
    fun 弹簧在有限时间内收敛到目标并停住() {
        val spring = LyricSpring(0f, spec)
        spring.setTargetPosition(120f)

        var elapsed = 0f
        while (!spring.arrived() && elapsed < 5f) {
            spring.update(1f / 60f)
            elapsed += 1f / 60f
        }

        assertTrue(spring.arrived(), "弹簧应在几秒内停稳")
        assertEquals(120f, spring.position, 0.02f)
        assertEquals(0f, spring.velocity, 0.02f)
    }

    @Test
    fun 换目标时保留当前速度不截停() {
        val spring = LyricSpring(0f, spec)
        spring.setTargetPosition(200f)
        repeat(6) { spring.update(1f / 60f) }
        val positionBefore = spring.position
        val velocityBefore = spring.velocity
        assertTrue(velocityBefore > 0f, "起步阶段应朝目标移动")

        spring.setTargetPosition(0f)

        assertEquals(positionBefore, spring.position, 1e-4f)
        assertEquals(velocityBefore, spring.velocity, 1e-4f)
        spring.update(1f / 60f)
        assertTrue(spring.position > positionBefore, "惯性仍在，换目标后不应立刻反向")
    }

    @Test
    fun 延迟期间先维持旧目标到期再切换() {
        val spring = LyricSpring(0f, spec)
        spring.setTargetPosition(100f, delayMs = 100L)

        spring.update(0.05f)
        assertEquals(0f, spring.position, 0.5f)
        assertTrue(!spring.arrived(), "仍有排队目标时不算到位")

        spring.update(0.06f)
        assertEquals(0f, spring.position, 0.5f)

        spring.update(0.1f)
        assertTrue(spring.position > 1f, "延迟到期后应开始向新目标运动")
    }

    @Test
    fun 吸附会清空速度与排队目标() {
        val spring = LyricSpring(0f, spec)
        spring.setTargetPosition(200f)
        repeat(4) { spring.update(1f / 60f) }
        spring.setTargetPosition(400f, delayMs = 200L)

        spring.snapTo(42f)

        assertEquals(42f, spring.position)
        assertEquals(0f, spring.velocity)
        assertTrue(spring.arrived())
        spring.update(0.5f)
        assertEquals(42f, spring.position)
    }

    @Test
    fun 欠阻尼慢弹簧也能收敛到目标() {
        val slow = lyricScrollSpringSpec(isSeek = true, isInterlude = false, intervalMs = null)
        val spring = LyricSpring(0f, slow)
        spring.setTargetPosition(90f)

        var elapsed = 0f
        while (!spring.arrived() && elapsed < 5f) {
            spring.update(1f / 60f)
            elapsed += 1f / 60f
        }

        assertTrue(spring.arrived(), "欠阻尼分支同样应停稳")
        assertEquals(90f, spring.position, 0.02f)
    }

    @Test
    fun 大跳转夹停不会越过目标() {
        val slow = lyricScrollSpringSpec(isSeek = true, isInterlude = false, intervalMs = null)
        val spring = LyricSpring(0f, slow)
        spring.setTargetPosition(3000f, clampAtTarget = true)

        var maxPosition = 0f
        repeat(240) {
            spring.update(1f / 60f)
            maxPosition = maxOf(maxPosition, spring.position)
        }

        assertTrue(maxPosition <= 3000f + 0.01f, "带速度的大跳转不能冲过目标")
        assertEquals(3000f, spring.position, 0.02f)
    }

    @Test
    fun 最大速度限位限制大跳转每帧位移() {
        val slow = lyricScrollSpringSpec(isSeek = true, isInterlude = false, intervalMs = null)
        val spring = LyricSpring(0f, slow)
        val maxVelocity = 1200f
        spring.setTargetPosition(900f, clampAtTarget = true, maxVelocity = maxVelocity)

        var previous = spring.position
        var maxStep = 0f
        repeat(300) {
            spring.update(1f / 60f)
            maxStep = maxOf(maxStep, abs(spring.position - previous))
            previous = spring.position
        }

        assertTrue(maxStep <= maxVelocity / 60f + 0.01f, "单帧位移不能超过速度限位")
        assertEquals(900f, spring.position, 0.05f)
    }
}

/** 弹簧解析解的位移与速度一致性。 */
class LyricSpringMathTest {

    @Test
    fun 三种阻尼分支的速度与位移导数一致() {
        val specs = listOf(
            lyricScrollSpringSpec(isSeek = false, isInterlude = false, intervalMs = 100),
            lyricScrollSpringSpec(isSeek = true, isInterlude = false, intervalMs = null),
            LyricSpringSpec(stiffness = 120f, dampingRatio = 1f),
        )
        for (spec in specs) {
            val h = 0.001f
            val t = 0.35f
            val from = 40f
            val to = -20f
            val v0 = 150f
            val p0 = solveSpring(from, v0, to, spec, t)
            val p1 = solveSpring(from, v0, to, spec, t + h)
            val numeric = (p1 - p0) / h
            val analytic = solveSpringVelocity(from, v0, to, spec, t)
            assertEquals(analytic, numeric, 0.5f, "阻尼比 ${spec.dampingRatio} 的速度解应与位移导数一致")
        }
    }
}
