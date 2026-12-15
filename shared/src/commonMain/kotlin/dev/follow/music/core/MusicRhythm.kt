package dev.follow.music.core

/**
 * 音乐律动的一帧快照。
 *
 * 三个量都归一到 0..1：整体响度、低频能量与起拍脉冲。
 * 由播放链的音频处理器写入，界面按自己的刷新节拍读取；不用 Compose 状态，
 * 避免 50Hz 的音频更新推动任何重组。
 */
data class MusicRhythmSnapshot(
    val level: Float = 0f,
    val bass: Float = 0f,
    val pulse: Float = 0f,
)

/** 当前音频律动的跨层快照；整个对象只在播放进程内共享。 */
object MusicRhythm {

    /** 界面关闭律动背景时置 false，音频处理器据此跳过整段分析。 */
    @Volatile
    var enabled: Boolean = true

    @Volatile
    var snapshot: MusicRhythmSnapshot = MusicRhythmSnapshot()
        private set

    fun publish(level: Float, bass: Float, pulse: Float) {
        snapshot = MusicRhythmSnapshot(
            level = level.coerceIn(0f, 1f),
            bass = bass.coerceIn(0f, 1f),
            pulse = pulse.coerceIn(0f, 1f),
        )
    }

    fun silence() {
        snapshot = MusicRhythmSnapshot()
    }
}
