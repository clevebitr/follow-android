package dev.follow.music.core

/**
 * 浮层的播放时钟。
 *
 * 播放器上报的位置是「某个时刻的快照」，两帧之间直接用它会让歌词一跳一跳；
 * 这里在两次上报之间按本地消逝时间外推，只有当上报值与外推值差得太多
 * （拖动、卡顿、重新缓冲）才直接对齐。
 *
 * 暂停时冻结在外推到的位置，恢复播放时才采纳新的上报值：
 * 恢复瞬间播放器给的位置往往还停在暂停点，直接采纳会让歌词倒退一截。
 */
class LyricClock(
    /** 上报值与外推值相差超过这个阈值就重新对齐。 */
    private val resyncThresholdMs: Long = 400L,
) {
    private var baselineMs = 0L
    private var baselineAtMs = 0L
    private var playing = false

    /** 采纳一次播放器上报：只在必要时重新对齐，其余情况继续外推。 */
    fun report(positionMs: Long, isPlaying: Boolean, nowMs: Long) {
        val position = positionMs.coerceAtLeast(0L)

        if (!isPlaying) {
            baselineMs = position
            baselineAtMs = nowMs
            playing = false
            return
        }

        if (!playing) {
            // 从暂停恢复：以本次上报为新的基准，避免沿用暂停前的外推。
            baselineMs = position
            baselineAtMs = nowMs
            playing = true
            return
        }

        val drift = position - positionAt(nowMs)
        if (drift > resyncThresholdMs || drift < -resyncThresholdMs) {
            baselineMs = position
            baselineAtMs = nowMs
        }
    }

    /** 当前应显示的位置；播放中按消逝时间外推，暂停时保持不变。 */
    fun positionAt(nowMs: Long): Long {
        if (!playing) return baselineMs
        val elapsed = (nowMs - baselineAtMs).coerceAtLeast(0L)
        return baselineMs + elapsed
    }
}
