package dev.follow.music.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.follow.music.core.LoudnessMath
import dev.follow.music.data.AudioProcessingRuntime
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 交叉淡化阶段：空闲、已预载下一首与正在淡入淡出。 */
internal enum class CrossfadePhase { Idle, Prepared, Fading }

/** 交叉淡化空闲时的检查间隔。 */
private const val CROSSFADE_WATCH_MS = 120L

/** 淡化进行时的音量刷新间隔。 */
private const val CROSSFADE_TICK_MS = 16L

/** 提前创建辅助播放器预载下一首的时间余量。 */
private const val CROSSFADE_PRELOAD_LEAD_MS = 2_000L

/** 剩余时长不足此值时不开始淡化，由播放器自然切歌。 */
private const val CROSSFADE_MIN_DURATION_MS = 350L

/** 距结尾不足此值时提前交接，避免主播放器自动切歌。 */
private const val CROSSFADE_HANDOVER_GUARD_MS = 150L

internal fun FollowPlaybackService.startCrossfadeWatch() {
    if (watchJob != null) return
    watchJob = serviceScope.launch {
        while (isActive) {
            val fading = crossfadePhase == CrossfadePhase.Fading
            delay(if (fading) CROSSFADE_TICK_MS else CROSSFADE_WATCH_MS)
            tickCrossfade()
        }
    }
}

private fun FollowPlaybackService.tickCrossfade() {
    val active = player ?: return
    val settings = AudioProcessingRuntime.settings
    val fadeMs = settings.crossfadeMs
    if (!settings.crossfadeEnabled || fadeMs <= 0L) {
        if (crossfadePhase != CrossfadePhase.Idle) cancelCrossfade()
        return
    }
    when (crossfadePhase) {
        CrossfadePhase.Idle -> maybePrepareCrossfade(active, fadeMs)
        CrossfadePhase.Prepared -> maybeStartFade(active, fadeMs)
        CrossfadePhase.Fading -> updateFade(active)
    }
}

private fun FollowPlaybackService.maybePrepareCrossfade(active: ExoPlayer, fadeMs: Long) {
    if (!active.isPlaying || active.playbackState != Player.STATE_READY) return
    if (active.repeatMode == Player.REPEAT_MODE_ONE) return
    val duration = active.duration
    if (duration <= 0L) return
    val remaining = duration - active.currentPosition
    val lead = fadeMs + CROSSFADE_PRELOAD_LEAD_MS
    if (remaining <= 0L || remaining > lead) return

    val nextIndex = active.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET || nextIndex == active.currentMediaItemIndex) return
    val nextItem = runCatching { active.getMediaItemAt(nextIndex) }.getOrNull() ?: return
    val nextId = nextItem.mediaId

    val (secondary, secondaryProc) = createPlayer(handleAudioFocus = false, publishesRhythm = false)
    secondary.repeatMode = active.repeatMode
    secondary.shuffleModeEnabled = active.shuffleModeEnabled
    secondary.setMediaItem(nextItem)
    secondary.volume = 0f
    secondaryProc.startTrack(nextId, loudnessRecords[nextId])
    secondary.prepare()

    secondaryPlayer = secondary
    secondaryProcessor = secondaryProc
    secondaryTrackId = nextId
    crossfadeSourceIndex = active.currentMediaItemIndex
    crossfadePhase = CrossfadePhase.Prepared
}

private fun FollowPlaybackService.maybeStartFade(active: ExoPlayer, fadeMs: Long) {
    val secondary = secondaryPlayer
    if (secondary == null || !active.isPlaying || active.repeatMode == Player.REPEAT_MODE_ONE ||
        active.currentMediaItemIndex != crossfadeSourceIndex
    ) {
        cancelCrossfade()
        return
    }
    if (secondary.playbackState != Player.STATE_READY) {
        if (secondary.playerError != null) {
            cancelCrossfade()
            return
        }
        val remaining = active.duration - active.currentPosition
        if (active.duration > 0L && remaining < CROSSFADE_MIN_DURATION_MS) cancelCrossfade()
        return
    }
    val duration = active.duration
    if (duration <= 0L) return
    val remaining = duration - active.currentPosition
    if (remaining <= 0L) {
        cancelCrossfade()
        return
    }
    if (remaining > fadeMs) return

    crossfadeDurationMs = minOf(fadeMs, remaining).coerceAtLeast(CROSSFADE_MIN_DURATION_MS)
    crossfadeStartedAtMs = SystemClock.elapsedRealtime()
    crossfadePhase = CrossfadePhase.Fading
    active.volume = 1f
    secondary.volume = 0f
    secondary.play()
}

private fun FollowPlaybackService.updateFade(active: ExoPlayer) {
    val secondary = secondaryPlayer
    if (secondary == null || secondary.playerError != null || !active.playWhenReady || !active.isPlaying) {
        cancelCrossfade()
        return
    }
    if (active.repeatMode == Player.REPEAT_MODE_ONE || active.currentMediaItemIndex != crossfadeSourceIndex) {
        // 主播放器已自动切到下一首：若下一首就是辅助实例的曲目，则直接交接。
        if (active.currentMediaItem?.mediaId == secondaryTrackId) {
            active.volume = 0f
            secondary.volume = 1f
            handoverCrossfade()
        } else {
            cancelCrossfade()
        }
        return
    }

    val progress = if (crossfadeDurationMs <= 0L) {
        1f
    } else {
        ((SystemClock.elapsedRealtime() - crossfadeStartedAtMs).toFloat() / crossfadeDurationMs)
            .coerceIn(0f, 1f)
    }
    val (outGain, inGain) = LoudnessMath.crossfadeGains(progress)
    active.volume = outGain
    secondary.volume = inGain

    val remaining = active.duration - active.currentPosition
    val nearEnd = active.duration > 0L && remaining <= CROSSFADE_HANDOVER_GUARD_MS
    if (progress >= 1f || nearEnd) {
        active.volume = 0f
        secondary.volume = 1f
        handoverCrossfade()
    }
}

/** 把 MediaSession 的播放器切换为已准备好下一首的辅助实例，并释放旧播放器。 */
internal fun FollowPlaybackService.handoverCrossfade() {
    val oldPlayer = player ?: return
    val oldProcessor = processor
    val nextPlayer = secondaryPlayer
    val nextProcessor = secondaryProcessor
    val nextId = secondaryTrackId

    crossfadePhase = CrossfadePhase.Idle
    secondaryPlayer = null
    secondaryProcessor = null
    secondaryTrackId = null
    crossfadeDurationMs = 0L
    crossfadeSourceIndex = C.INDEX_UNSET

    if (nextPlayer == null || nextProcessor == null) {
        cancelCrossfade()
        return
    }

    oldPlayer.volume = 0f
    nextPlayer.volume = 1f
    oldPlayer.removeListener(playerListener)
    oldProcessor?.setPublishesRhythm(false)
    nextProcessor.setPublishesRhythm(true)

    player = nextPlayer
    processor = nextProcessor
    boundActiveTrackId = nextId
    session?.setPlayer(nextPlayer)
    nextPlayer.addListener(playerListener)
    liveUpdate?.attach(nextPlayer)

    oldProcessor?.finishTrack()
    runCatching { oldPlayer.release() }
    syncActiveTrack(nextPlayer)
}

internal fun FollowPlaybackService.cancelCrossfade() {
    val secondary = secondaryPlayer
    val secondaryProc = secondaryProcessor
    crossfadePhase = CrossfadePhase.Idle
    secondaryPlayer = null
    secondaryProcessor = null
    secondaryTrackId = null
    crossfadeDurationMs = 0L
    crossfadeSourceIndex = C.INDEX_UNSET
    if (secondary != null) {
        secondaryProc?.setPublishesRhythm(false)
        secondaryProc?.finishTrack()
        runCatching { secondary.release() }
    }
    player?.volume = 1f
    processor?.setPublishesRhythm(true)
}
