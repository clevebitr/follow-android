package dev.follow.music.core

import kotlin.math.exp

/**
 * 各频段的归一化区间（dB）。
 *
 * 平台实现把原始能量换算成 dB 后按这里的区间归一化到 0..1，再交给 [MusicRhythmTracker]，
 * 使 Android 与桌面端对同一段音频得到一致的频段强弱。
 */
// 频段划分与归一化区间须与两端取样保持一致
// agents see: .agents/memories/codes/core-MusicRhythmTracker.md#频段划分与归一化
object MusicRhythmRange {
    const val LevelFloorDb = -45f
    const val LevelCeilDb = -6f
    const val BassFloorDb = -42f
    const val BassCeilDb = -4f
    const val MidFloorDb = -45f
    const val MidCeilDb = -8f
    const val HighFloorDb = -50f
    const val HighCeilDb = -10f

    /** 把 dB 值按给定区间归一化到 0..1。 */
    fun normalize(db: Float, floorDb: Float, ceilDb: Float): Float =
        ((db - floorDb) / (ceilDb - floorDb)).coerceIn(0f, 1f)
}

/**
 * 跨平台共用的律动平滑与起拍检测。
 *
 * 平台实现只负责把音频换算成整体响度与低、中、高三段的瞬时归一化能量；
 * 平滑、慢基线、起拍脉冲与发布都由本类统一完成，保证两个平台的律动观感一致。
 * 每个播放器实例持有一份，方法不保证线程安全，由调用方在自己的音频线程上串行调用。
 */
class MusicRhythmTracker {

    private var smoothLevel: Float = 0f
    private var smoothBass: Float = 0f
    private var smoothMid: Float = 0f
    private var smoothHigh: Float = 0f
    private var slowBass: Float = 0f
    private var slowHigh: Float = 0f
    private var pulse: Float = 0f
    private var highPulse: Float = 0f

    fun reset() {
        smoothLevel = 0f
        smoothBass = 0f
        smoothMid = 0f
        smoothHigh = 0f
        slowBass = 0f
        slowHigh = 0f
        pulse = 0f
        highPulse = 0f
    }

    /**
     * 接收一帧频段能量并发布平滑后的快照。
     *
     * [dtSeconds] 为距上一帧的间隔；[level]、[bass]、[mid]、[high] 均为 0..1 的瞬时值。
     */
    fun update(dtSeconds: Float, level: Float, bass: Float, mid: Float, high: Float) {
        val dt = dtSeconds.coerceIn(0.005f, 0.25f)
        val targetLevel = level.coerceIn(0f, 1f)
        val targetBass = bass.coerceIn(0f, 1f)
        val targetMid = mid.coerceIn(0f, 1f)
        val targetHigh = high.coerceIn(0f, 1f)

        smoothLevel = approach(smoothLevel, targetLevel, dt, LevelAttackSeconds, LevelReleaseSeconds)
        smoothBass = approach(smoothBass, targetBass, dt, BassAttackSeconds, BassReleaseSeconds)
        smoothMid = approach(smoothMid, targetMid, dt, MidAttackSeconds, MidReleaseSeconds)
        smoothHigh = approach(smoothHigh, targetHigh, dt, HighAttackSeconds, HighReleaseSeconds)

        // 低频相对慢基线明显升高时视为一次鼓点，输出一个短促的脉冲。
        val bassOnset = targetBass - slowBass
        slowBass = approach(slowBass, targetBass, dt, SlowBaselineSeconds, SlowBaselineSeconds)
        pulse *= exp(-dt / PulseDecaySeconds).toFloat()
        if (bassOnset > BassOnsetThreshold) {
            val strength = ((bassOnset - BassOnsetThreshold) * 4f + 0.35f).coerceIn(0f, 1f)
            if (strength > pulse) pulse = strength
        }

        // 高频瞬态（镲片、齿音）单独检测，衰减比低频脉冲更快。
        val highOnset = targetHigh - slowHigh
        slowHigh = approach(slowHigh, targetHigh, dt, HighBaselineSeconds, HighBaselineSeconds)
        highPulse *= exp(-dt / HighPulseDecaySeconds).toFloat()
        if (highOnset > HighOnsetThreshold) {
            val strength = ((highOnset - HighOnsetThreshold) * 5f + 0.25f).coerceIn(0f, 1f)
            if (strength > highPulse) highPulse = strength
        }

        MusicRhythm.publish(
            MusicRhythmSnapshot(
                level = smoothLevel,
                bass = smoothBass,
                mid = smoothMid,
                high = smoothHigh,
                pulse = pulse,
                highPulse = highPulse,
            ),
        )
    }

    private fun approach(current: Float, target: Float, dt: Float, attack: Float, release: Float): Float {
        val timeConstant = if (target > current) attack else release
        if (dt <= 0f || timeConstant <= 0f) return current
        val factor = (1.0 - exp(-dt / timeConstant)).toFloat().coerceIn(0f, 1f)
        return current + (target - current) * factor
    }

    private companion object {
        const val LevelAttackSeconds = 0.05f
        const val LevelReleaseSeconds = 0.28f
        const val BassAttackSeconds = 0.04f
        const val BassReleaseSeconds = 0.22f
        const val MidAttackSeconds = 0.06f
        const val MidReleaseSeconds = 0.26f
        const val HighAttackSeconds = 0.03f
        const val HighReleaseSeconds = 0.16f
        const val SlowBaselineSeconds = 0.9f
        const val HighBaselineSeconds = 0.7f
        const val PulseDecaySeconds = 0.18f
        const val HighPulseDecaySeconds = 0.12f
        const val BassOnsetThreshold = 0.08f
        const val HighOnsetThreshold = 0.12f
    }
}
