package dev.follow.music.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import dev.follow.music.core.AppLog
import dev.follow.music.core.AudioQuality
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.Track
import dev.follow.music.platform.AppContextHolder
import dev.follow.music.playback.FollowPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Android 播放实现：界面侧只持有 MediaController，实际播放由后台服务中的 ExoPlayer 完成。
 *
 * 这样播放不依赖界面存活，通知栏、锁屏与耳机按键共用同一个媒体会话。
 */
actual fun createPlayerController(): PlayerController =
    AndroidPlayerController(AppContextHolder.context)

private class AndroidPlayerController(
    private val context: Context,
) : PlayerController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val mutableState = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    private val mutableProgress = MutableStateFlow(PlaybackProgress())
    override val progress: StateFlow<PlaybackProgress> = mutableProgress.asStateFlow()

    private var controller: MediaController? = null
    private var released = false
    private var connectAttempt = 0
    private var ticker: Job? = null
    private var pendingQueue: List<PlayableTrack>? = null
    private var pendingIndex: Int = 0
    private var pendingPositionMs = 0L
    private var pendingSeekMs: Long? = null
    private var pendingSeekAtUptimeMs = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            publishProgress()
            if (player.isPlaying) startTicker() else stopTicker()
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val detail = listOfNotNull(
                error.errorCodeName,
                error.message,
                error.cause?.message,
            ).distinct().filter { it.isNotBlank() }.joinToString(" / ")
            AppLog.error("player", "播放器错误：$detail")
            mutableState.value = mutableState.value.copy(error = error.message ?: "播放失败")
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 换曲后旧的待确认跳转目标不再适用，否则会覆盖新曲的位置。
            pendingSeekMs = null
        }
    }

    init {
        connect()
    }

    private fun connect() {
        if (released || controller != null) return
        val token = SessionToken(context, ComponentName(context, FollowPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()

        future.addListener(
            {
                if (released) {
                    runCatching { future.get() }.getOrNull()?.release()
                    return@addListener
                }
                val mediaController = runCatching { future.get() }.getOrElse { error ->
                    // 连接后台服务失败时界面无法自行恢复，需要把原因写入状态并延迟重试。
                    mutableState.value = mutableState.value.copy(
                        error = "无法连接后台播放服务：${error.message ?: error::class.simpleName}",
                    )
                    scheduleReconnect()
                    return@addListener
                }
                connectAttempt = 0
                controller = mediaController
                mutableState.value = mutableState.value.copy(error = null)
                mediaController.addListener(listener)

                pendingQueue?.let { queue ->
                    applyQueue(mediaController, queue, pendingIndex, pendingPositionMs)
                    pendingQueue = null
                    pendingPositionMs = 0L
                }
                publish()
                publishProgress()
            },
            MoreExecutors.directExecutor(),
        )
    }

    /** 连接失败后延迟重试，次数有上限，避免无限重连。 */
    private fun scheduleReconnect() {
        if (released || connectAttempt >= MAX_CONNECT_RETRIES) return
        connectAttempt += 1
        scope.launch {
            delay(RECONNECT_DELAY_MS)
            connect()
        }
    }

    private fun applyQueue(
        mediaController: MediaController,
        tracks: List<PlayableTrack>,
        startIndex: Int,
        startPositionMs: Long,
    ) {
        pendingSeekMs = null
        val items = tracks.map { playable -> playable.toMediaItem() }
        val index = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        if (items.isEmpty()) return

        mediaController.setMediaItems(items, index, startPositionMs.coerceAtLeast(0L))
        mediaController.prepare()
        mediaController.play()
    }

    override fun playQueue(tracks: List<PlayableTrack>, startIndex: Int, startPositionMs: Long) {
        val mediaController = controller
        if (mediaController == null) {
            pendingQueue = tracks
            pendingIndex = startIndex
            pendingPositionMs = startPositionMs
            return
        }
        applyQueue(mediaController, tracks, startIndex, startPositionMs)
        publishProgress()
    }

    override fun appendQueue(tracks: List<PlayableTrack>) {
        val mediaController = controller ?: return
        if (tracks.isEmpty()) return
        mediaController.addMediaItems(tracks.map { it.toMediaItem() })
        publish()
    }

    override fun clearUpcoming() {
        val mediaController = controller ?: return
        val from = mediaController.currentMediaItemIndex + 1
        val count = mediaController.mediaItemCount - from
        if (count > 0) {
            mediaController.removeMediaItems(from, from + count)
        }
        publish()
    }

    // 元数据属于媒体项，修改标题后必须替换媒体项，通知栏才会更新。
    // agents see: .agents/memories/codes/player-AndroidPlayerController.md#元数据回写
    override fun updateMetadata(track: Track) {
        val mediaController = controller ?: return
        val index = currentIndexOf(mediaController, track.id) ?: return
        val existing = mediaController.getMediaItemAt(index)

        // 只替换元数据，不替换音轨地址：媒体源可原地更新，播放不中断。
        val updated = existing.buildUpon()
            .setMediaMetadata(track.toMediaMetadata())
            .build()

        runCatching { mediaController.replaceMediaItem(index, updated) }
            .onFailure { mutableState.value = mutableState.value.copy(error = "元数据更新失败") }

        publish()
        publishProgress()
    }

    override fun togglePlayPause() {
        val mediaController = controller ?: return
        // 用「是否应当播放」判断而不是 isPlaying：缓冲期间 isPlaying 也为 false，
        // 依据它会把暂停操作变成重新播放。播放结束后再按则从头重播。
        val shouldPause = mediaController.playWhenReady &&
            mediaController.playbackState != Player.STATE_ENDED
        if (shouldPause) mediaController.pause() else mediaController.play()
    }

    override fun next() {
        pendingSeekMs = null
        controller?.seekToNextMediaItem()
    }

    override fun previous() {
        pendingSeekMs = null
        controller?.seekToPreviousMediaItem()
    }

    // 跳转后先上报目标位置，屏蔽旧进度
    // agents see: .agents/memories/codes/player-AndroidPlayerController.md#跳转后的进度回写
    override fun seekTo(positionMs: Long) {
        val mediaController = controller ?: return
        val durationMs = mutableState.value.durationMs
        val target = when {
            durationMs > 0L -> positionMs.coerceIn(0L, durationMs)
            else -> positionMs.coerceAtLeast(0L)
        }
        // MediaController 的跳转是异步命令，立即读取 currentPosition 仍是旧值；
        // 因此先上报目标位置，并在播放器追上之前屏蔽旧位置，否则歌词会先显示旧位置。
        pendingSeekMs = target
        pendingSeekAtUptimeMs = SystemClock.uptimeMillis()
        mediaController.seekTo(target)
        mutableProgress.value = PlaybackProgress(
            positionMs = target,
            bufferedMs = mutableProgress.value.bufferedMs,
        )
    }

    override fun cycleRepeatMode() {
        val mediaController = controller ?: return
        mediaController.repeatMode = when (mediaController.repeatMode) {
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_ALL
        }
        publish()
    }

    override fun stop() {
        val mediaController = controller ?: return
        pendingSeekMs = null
        // 只调用 stop 而不清空队列时，currentMediaItem 仍然存在，界面会继续显示上一首。
        mediaController.stop()
        runCatching { mediaController.clearMediaItems() }
        publish()
        publishProgress()
        stopTicker()
    }

    override fun release() {
        released = true
        stopTicker()
        scope.cancel()
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    private fun startTicker() {
        if (ticker != null) return
        ticker = scope.launch {
            while (true) {
                publishProgress()
                delay(POSITION_POLL_MS)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private fun publishProgress() {
        val mediaController = controller ?: return
        val reportedMs = mediaController.currentPosition.coerceAtLeast(0L)
        val pendingMs = pendingSeekMs
        val positionMs = if (pendingMs != null && isSeekStillPending(pendingMs, reportedMs)) {
            pendingMs
        } else {
            pendingSeekMs = null
            reportedMs
        }
        mutableProgress.value = PlaybackProgress(
            positionMs = positionMs,
            bufferedMs = mediaController.bufferedPosition.coerceAtLeast(0L),
        )
    }

    /** 播放器上报位置尚未跟上跳转目标时，继续使用目标位置，最多等待一个短超时。 */
    private fun isSeekStillPending(targetMs: Long, reportedMs: Long): Boolean {
        if (abs(reportedMs - targetMs) <= SEEK_SETTLE_TOLERANCE_MS) return false
        return SystemClock.uptimeMillis() - pendingSeekAtUptimeMs <= SEEK_SETTLE_TIMEOUT_MS
    }

    private fun publish() {
        val mediaController = controller ?: return

        val metadata = mediaController.currentMediaItem?.mediaMetadata
        val repeatMode = when (mediaController.repeatMode) {
            Player.REPEAT_MODE_OFF -> RepeatMode.Off
            Player.REPEAT_MODE_ONE -> RepeatMode.One
            else -> RepeatMode.All
        }

        val playerError = mediaController.playerError

        mutableState.value = PlaybackState(
            trackId = mediaController.currentMediaItem?.mediaId,
            title = metadata?.title?.toString().orEmpty(),
            artist = metadata?.artist?.toString().orEmpty(),
            coverUrl = metadata?.artworkUri?.toString(),
            isPlaying = mediaController.isPlaying,
            playWhenReady = mediaController.playWhenReady,
            isBuffering = mediaController.playbackState == Player.STATE_BUFFERING,
            durationMs = mediaController.duration.coerceAtLeast(0L),
            queueIds = List(mediaController.mediaItemCount) { index ->
                mediaController.getMediaItemAt(index).mediaId
            },
            index = mediaController.currentMediaItemIndex.coerceAtLeast(0),
            repeatMode = repeatMode,
            // 进入就绪或再次缓冲说明上一次错误已经过去，错误提示随之清除。
            error = when {
                playerError != null -> playerError.message ?: "播放失败"
                mediaController.playbackState == Player.STATE_READY -> null
                mediaController.playbackState == Player.STATE_BUFFERING -> null
                else -> mutableState.value.error
            },
            audioQuality = audioQualityOf(mediaController),
        )
    }

    /** 从当前选中的音轨读取采样率、码率与编码；还没有音轨信息时返回空对象。 */
    private fun audioQualityOf(player: Player): AudioQuality {
        var selected: Format? = null
        var fallback: Format? = null
        for (group in player.currentTracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO || group.length == 0) continue
            val format = group.getTrackFormat(0)
            if (fallback == null) fallback = format
            if (group.isSelected) {
                selected = format
                break
            }
        }
        val format = selected ?: fallback ?: return AudioQuality()
        return AudioQuality(
            sampleRateHz = format.sampleRate.takeIf { it > 0 } ?: 0,
            bitDepth = bitDepthOf(format),
            bitrateKbps = if (format.bitrate > 0) format.bitrate / 1000 else 0,
            codec = codecLabelOf(format),
            channels = format.channelCount.takeIf { it > 0 } ?: 0,
        )
    }

    /** PCM 原始音频按编码类型换算位深，压缩音频不提供位深。 */
    private fun bitDepthOf(format: Format): Int = when (format.sampleMimeType) {
        "audio/raw" -> when (format.pcmEncoding) {
            C.ENCODING_PCM_8BIT -> 8
            C.ENCODING_PCM_16BIT -> 16
            C.ENCODING_PCM_24BIT -> 24
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
            else -> 0
        }
        else -> 0
    }

    private fun codecLabelOf(format: Format): String = when (format.sampleMimeType) {
        "audio/mp4a-latm" -> "AAC"
        "audio/flac", "audio/x-flac" -> "FLAC"
        "audio/mpeg" -> "MP3"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/raw" -> "PCM"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        "audio/alac" -> "ALAC"
        else -> format.codecs.orEmpty().ifBlank { format.sampleMimeType.orEmpty().substringAfter('/') }
    }

    private fun currentIndexOf(mediaController: MediaController, trackId: String): Int? {
        for (index in 0 until mediaController.mediaItemCount) {
            if (mediaController.getMediaItemAt(index).mediaId == trackId) return index
        }
        return null
    }

    private fun PlayableTrack.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(track.id)
        .setUri(audioUrl)
        .setMediaMetadata(track.toMediaMetadata())
        .build()

    private fun Track.toMediaMetadata(): MediaMetadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album.takeIf { it.isNotBlank() })
        .apply { coverUrl?.let { setArtworkUri(Uri.parse(it)) } }
        .build()

    private companion object {
        const val POSITION_POLL_MS = 120L
        const val SEEK_SETTLE_TOLERANCE_MS = 800L
        const val SEEK_SETTLE_TIMEOUT_MS = 1_200L
        const val MAX_CONNECT_RETRIES = 3
        const val RECONNECT_DELAY_MS = 1_000L
    }
}
