package dev.follow.music.core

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

    /** 界面关闭律动背景时设为 false，音频处理器据此跳过分析。 */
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
}
