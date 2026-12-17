package dev.follow.music.core

/**
 * 浮层的播放时钟。
 *
 * 播放器上报的是某个时刻的位置快照，两帧之间直接使用会让歌词跳动；
 * 这里在两次播放上报之间按本地经过时间外推，仅当上报值与外推值偏差超过阈值时重新对齐。
 *
 * 暂停时位置不再外推，始终取最近一次上报值；恢复播放时以本次上报为新基准，
 * 避免把暂停期间的时长计入外推。
 */
class LyricClock(
    /** 上报值与外推值的偏差超过该阈值时重新对齐。 */
    private val resyncThresholdMs: Long = 400L,
) {
    private var baselineMs = 0L
    private var baselineAtMs = 0L
    private var playing = false

    /** 接收播放器的位置上报，根据播放状态更新基准位置。 */
    fun report(positionMs: Long, isPlaying: Boolean, nowMs: Long) {
        val position = positionMs.coerceAtLeast(0L)

        if (!isPlaying) {
            baselineMs = position
            baselineAtMs = nowMs
            playing = false
            return
        }

        if (!playing) {
            // 从暂停恢复时以本次上报为新基准，避免沿用暂停前的基准时间。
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

    /** 当前应显示的位置；播放中按经过时间外推，暂停时返回最近一次上报值。 */
    fun positionAt(nowMs: Long): Long {
        if (!playing) return baselineMs
        val elapsed = (nowMs - baselineAtMs).coerceAtLeast(0L)
        return baselineMs + elapsed
    }
}
