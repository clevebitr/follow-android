package dev.follow.music.player

import dev.follow.music.core.PlayableTrack
import kotlinx.coroutines.flow.StateFlow

/** 循环模式，对应 M3 里常见的三态循环按钮。 */
enum class RepeatMode { Off, All, One }

/**
 * 播放状态快照。
 *
 * 界面只读这份快照，不直接接触播放器实例；后台服务重启后状态仍然连续。
 */
data class PlaybackState(
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val coverUrl: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queueIds: List<String> = emptyList(),
    val index: Int = 0,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.All,
    val error: String? = null,
) {
    val hasTrack: Boolean get() = trackId != null

    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * 播放控制的统一入口。
 *
 * 平台实现各自持有真正的播放器（Android 侧是 MediaSessionService 里的 ExoPlayer），
 * 共享层只通过这个接口下发指令、订阅状态。
 */
interface PlayerController {
    val state: StateFlow<PlaybackState>

    fun playQueue(tracks: List<PlayableTrack>, startIndex: Int, startPositionMs: Long = 0L)

    /** 在队尾追加，用于后台补解析下一首。 */
    fun appendQueue(tracks: List<PlayableTrack>)

    fun togglePlayPause()

    fun next()

    fun previous()

    fun seekTo(positionMs: Long)

    fun setShuffle(enabled: Boolean)

    fun cycleRepeatMode()

    fun stop()

    fun release()
}

expect fun createPlayerController(): PlayerController

/** 全应用共用的播放控制器，界面各处通过它订阅状态。 */
object Playback {
    val controller: PlayerController by lazy { createPlayerController() }
}
