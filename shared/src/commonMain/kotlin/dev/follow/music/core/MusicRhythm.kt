package dev.follow.music.core

import kotlin.math.exp

/**
 * 音乐律动的一帧快照。
 *
 * 所有量都归一化到 0..1：整体响度、低/中/高三个频段的能量，以及低频与高频的起拍脉冲。
 * 由播放链的音频分析写入，界面按自己的刷新节拍读取；不使用 Compose 状态，
 * 避免 50Hz 的音频更新触发重组。
 */
data class MusicRhythmSnapshot(
    val level: Float = 0f,
    /** 低频段（约 20–250 Hz）能量，对应鼓点与贝斯。 */
    val bass: Float = 0f,
    /** 中频段（约 250–2000 Hz）能量，对应人声与主旋律。 */
    val mid: Float = 0f,
    /** 高频段（约 2000 Hz 以上）能量，对应镲片与泛音。 */
    val high: Float = 0f,
    /** 低频起拍脉冲。 */
    val pulse: Float = 0f,
    /** 高频起拍脉冲。 */
    val highPulse: Float = 0f,
)

/** 当前音频律动的快照，仅在播放进程内共享。 */
object MusicRhythm {

    /** 面板律动与光晕律动都关闭时设为 false，音频处理器据此跳过分析。 */
    @Volatile
    var enabled: Boolean = true

    @Volatile
    var snapshot: MusicRhythmSnapshot = MusicRhythmSnapshot()
        private set

    fun publish(snapshot: MusicRhythmSnapshot) {
        this.snapshot = snapshot
    }

    /** 仅包含响度、低频与脉冲的简化发布入口，其余频段按零处理。 */
    fun publish(level: Float, bass: Float, pulse: Float) {
        publish(
            MusicRhythmSnapshot(
                level = level.coerceIn(0f, 1f),
                bass = bass.coerceIn(0f, 1f),
                pulse = pulse.coerceIn(0f, 1f),
            ),
        )
    }

    fun silence() {
        snapshot = MusicRhythmSnapshot()
    }

    /** 设置是否启用律动分析；关闭时同时清空快照，避免界面残留旧值。 */
    fun setAnalysisEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) silence()
    }
}

/**
 * 界面侧共用的律动平滑器。
 *
 * 音频快照已由 [MusicRhythmTracker] 在音频线程上平滑一次；界面按固定节拍读取时
 * 再以更慢的起落时间收敛并映射为平滑曲线，避免瞬态让粒子位移与光晕亮度突然跳动。
 * 每个读取方持有独立实例，实例只在自身节拍上更新，不依赖 Compose 状态。
 */
class MusicRhythmSmoother {

    private var smoothLevel = 0f
    private var smoothBass = 0f
    private var smoothMid = 0f
    private var smoothHigh = 0f
    private var smoothPulse = 0f
    private var smoothHighPulse = 0f

    var level: Float = 0f
        private set
    var bass: Float = 0f
        private set
    var mid: Float = 0f
        private set
    var high: Float = 0f
        private set
    var pulse: Float = 0f
        private set
    var highPulse: Float = 0f
        private set

    /** 按 [dtSeconds] 的间隔向目标快照收敛，并把结果映射为平滑曲线。 */
    fun update(dtSeconds: Float, snapshot: MusicRhythmSnapshot) {
        val dt = dtSeconds.coerceIn(0.005f, 0.5f)
        smoothLevel = approach(smoothLevel, snapshot.level, dt, LevelAttackSeconds, LevelReleaseSeconds)
        smoothBass = approach(smoothBass, snapshot.bass, dt, BassAttackSeconds, BassReleaseSeconds)
        smoothMid = approach(smoothMid, snapshot.mid, dt, MidAttackSeconds, MidReleaseSeconds)
        smoothHigh = approach(smoothHigh, snapshot.high, dt, HighAttackSeconds, HighReleaseSeconds)
        smoothPulse = approach(smoothPulse, snapshot.pulse, dt, PulseAttackSeconds, PulseReleaseSeconds)
        smoothHighPulse = approach(smoothHighPulse, snapshot.highPulse, dt, PulseAttackSeconds, PulseReleaseSeconds)
        level = shapeBand(smoothLevel)
        bass = shapeBand(smoothBass)
        mid = shapeBand(smoothMid)
        high = shapeBand(smoothHigh)
        pulse = shapePulse(smoothPulse)
        highPulse = shapePulse(smoothHighPulse)
    }

    /** 向静音状态收敛，供律动关闭或暂停后逐步回落到零。 */
    fun decay(dtSeconds: Float) = update(dtSeconds, MusicRhythmSnapshot())

    fun reset() {
        smoothLevel = 0f
        smoothBass = 0f
        smoothMid = 0f
        smoothHigh = 0f
        smoothPulse = 0f
        smoothHighPulse = 0f
        level = 0f
        bass = 0f
        mid = 0f
        high = 0f
        pulse = 0f
        highPulse = 0f
    }

    /** 全部输出已回落到接近零，调用方可停止后续更新。 */
    val isSettled: Boolean
        get() = smoothLevel < 0.004f && smoothBass < 0.004f && smoothMid < 0.004f &&
            smoothHigh < 0.004f && smoothPulse < 0.004f && smoothHighPulse < 0.004f

    private fun approach(current: Float, target: Float, dt: Float, attack: Float, release: Float): Float {
        val targetClamped = target.coerceIn(0f, 1f)
        val timeConstant = if (targetClamped > current) attack else release
        val factor = (1.0 - exp(-dt / timeConstant)).toFloat().coerceIn(0f, 1f)
        return current + (targetClamped - current) * factor
    }

    private fun shapeBand(value: Float): Float {
        val clamped = value.coerceIn(0f, 1f)
        return clamped * clamped * (3f - 2f * clamped)
    }

    private fun shapePulse(value: Float): Float {
        val clamped = value.coerceIn(0f, 1f)
        return clamped * (0.55f + 0.45f * clamped)
    }

    private companion object {
        const val LevelAttackSeconds = 0.18f
        const val LevelReleaseSeconds = 0.50f
        const val BassAttackSeconds = 0.16f
        const val BassReleaseSeconds = 0.42f
        const val MidAttackSeconds = 0.20f
        const val MidReleaseSeconds = 0.50f
        const val HighAttackSeconds = 0.14f
        const val HighReleaseSeconds = 0.38f
        const val PulseAttackSeconds = 0.10f
        const val PulseReleaseSeconds = 0.30f
    }
}
