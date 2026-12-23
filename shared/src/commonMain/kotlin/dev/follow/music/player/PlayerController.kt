package dev.follow.music.player

import dev.follow.music.core.AudioQuality
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.Track
import kotlinx.coroutines.flow.StateFlow

/** 循环模式，对应 Material 3 中常见的三态循环按钮。 */
enum class RepeatMode { Off, All, One }

/**
 * 播放进度快照。
 *
 * 与 [PlaybackState] 分开发布：进度每秒多次变化，状态只在事件发生时变化，
 * 避免界面因进度数字频繁重组。
 */
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val bufferedMs: Long = 0L,
)

/**
 * 播放状态快照。
 *
 * 界面只读这份快照，不直接访问播放器实例；后台服务重启后状态仍保持连续。
 * 不包含实时进度，进度由 [PlayerController.progress] 提供。
 */
data class PlaybackState(
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val coverUrl: String? = null,
    val isPlaying: Boolean = false,
    /**
     * 播放器是否处于应当播放的状态。
     *
     * 暂停时为 false，缓冲期间仍为 true。结合 [isBuffering] 可以区分用户暂停与正在缓冲，
     * 用户主动暂停是记录续播位置的时机。
     */
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val queueIds: List<String> = emptyList(),
    val index: Int = 0,
    val repeatMode: RepeatMode = RepeatMode.All,
    val error: String? = null,
    /** 当前音轨的采样率、码率与编码；播放器尚未解析出参数时为空对象。 */
    val audioQuality: AudioQuality = AudioQuality(),
) {
    val hasTrack: Boolean get() = trackId != null
}

/**
 * 播放控制的统一入口。
 *
 * 各平台实现持有实际的播放器（Android 侧是 MediaSessionService 中的 ExoPlayer），
 * 共享层只通过此接口下发指令并订阅状态。
 */
interface PlayerController {
    val state: StateFlow<PlaybackState>

    /** 实时进度，与状态流分开更新，供界面按需读取。 */
    val progress: StateFlow<PlaybackProgress>

    fun playQueue(tracks: List<PlayableTrack>, startIndex: Int, startPositionMs: Long = 0L)

    /** 在队尾追加曲目，用于后台解析完成后补充下一首。 */
    fun appendQueue(tracks: List<PlayableTrack>)

    /** 清除当前曲目之后的媒体项；队列被编辑后重新补充后续曲目。 */
    fun clearUpcoming()

    /** 把曲目元数据写回播放器，使通知栏与锁屏同步刷新。 */
    fun updateMetadata(track: Track)

    fun togglePlayPause()

    fun next()

    fun previous()

    fun seekTo(positionMs: Long)

    fun cycleRepeatMode()

    fun stop()

    fun release()
}

expect fun createPlayerController(): PlayerController

/** 全应用共用的播放控制器，界面各处通过它订阅状态。 */
object Playback {
    private var instance: PlayerController? = null

    val controller: PlayerController
        @Synchronized get() = instance ?: createPlayerController().also { instance = it }

    /** 仅释放已经创建的控制器；退出清理时调用，避免为释放而启动播放器。 */
    fun releaseIfCreated() {
        synchronized(this) { instance }?.release()
    }
}
