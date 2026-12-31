package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.ArtistStat
import dev.follow.music.core.PlayRecord
import dev.follow.music.core.PlaySource
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.QueueMode
import dev.follow.music.core.Track
import dev.follow.music.core.artistKey
import dev.follow.music.data.AudioCache
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.net.BilibiliApi
import dev.follow.music.player.Playback
import dev.follow.music.player.PlaybackProgress
import dev.follow.music.player.PlaybackState
import dev.follow.music.player.RepeatMode
import kotlinx.coroutines.launch

// 播放事件与进度分别由两个入口处理
// agents see: .agents/memories/codes/state-FollowAppState.md#统计与进度分离
internal fun FollowAppState.onPlaybackEvent(snapshot: PlaybackState) {
    val id = snapshot.trackId
    val wasPaused = paused

    // 切歌回调与用户选择一致时清除暂存曲目；实际已切换到其他曲目时也要清除。
    val pending = pendingTrackId
    if (pending != null) {
        if (id == pending || (id != null && id != trackedTrackId)) {
            pendingTrackId = null
        }
    }

    // 曲目不在曲库中时停止播放，避免队列中残留的媒体项导致状态与界面不一致。
    if (id != null && trackById(id) == null) {
        AppLog.warn("player", "播放中的曲目已不在曲库，停止播放：$id")
        Playback.controller.stop()
        return
    }

    if (id != trackedTrackId) {
        // 离开上一首时，若它处于暂停则保留已记录的续播位置，否则清除。
        flushProgress(rememberPosition = if (paused) null else false, force = true)
        trackedTrackId = id
        lastPositionMs = 0L
        if (id != null) {
            // 已经成为当前曲目的条目不再算「已预排」，循环回绕时才能再次追加同一首。
            prepared.remove(id)
            beginListening(id)
            // 自动切歌不经过 play()，需要在这里加载歌词，否则会继续显示上一首歌词。
            trackById(id)?.let { track -> loadLyrics(track, subtitleUrls[id]) }
        }
    }

    paused = !snapshot.playWhenReady

    if (id == null) return

    when {
        // 用户主动暂停：这是唯一写入续播位置的时机。
        paused -> flushProgress(rememberPosition = true, force = true)

        // 从暂停状态恢复播放时清除续播位置，续播位置只表示用户主动暂停时的位置。
        wasPaused -> flushProgress(rememberPosition = false, force = true)

        nowMs() - lastProgressFlushMs > PROGRESS_FLUSH_MS ->
            flushProgress(rememberPosition = false, force = false)
    }

    snapshot.error?.let { message ->
        AppLog.error("player", message)
        // 播放失败可能是直链过期或缓存文件被清掉：清掉会话内地址与直链缓存，下次重新解析
        resolved.remove(id)
        AudioSourceStore.invalidate(id)
    }

    if (snapshot.queueIds.lastOrNull() == id) prepareNext(id)
}

/** 换曲时记录一次播放，并新增一条收听记录。 */
private fun FollowAppState.beginListening(trackId: String) {
    val track = trackById(trackId) ?: return
    val now = nowMs()
    val record = PlayRecord(trackId = trackId, startedAtMs = now, source = listeningSource)

    library = library.copy(
        tracks = library.tracks.map {
            if (it.id == trackId) {
                // 新一次播放会清除旧的续播位置；首次播放时间只记录一次。
                it.copy(
                    playCount = it.playCount + 1,
                    lastPlayedAtMs = now,
                    firstPlayedAtMs = if (it.firstPlayedAtMs == 0L) now else it.firstPlayedAtMs,
                    resumePositionMs = 0L,
                )
            } else {
                it
            }
        },
        artistStats = recordArtistPlay(track, now),
        history = (library.history + record).takeLast(HISTORY_LIMIT),
    )

    activeRecordAtMs = now
    listenAccumMs = 0L
    lastProgressFlushMs = now
    // 用更新后的曲目更新解析缓存，避免重播时把播放次数覆盖回旧值。
    val updated = library.tracks.firstOrNull { it.id == trackId } ?: track
    resolved[trackId]?.let { resolved[trackId] = it.copy(track = updated) }
    persistLibrary()
    // 缺少曲风与 BPM 的曲目在播放时后台补齐，不阻塞当前播放。
    ensureMusicMetadata(trackId)
}

/**
 * 累计实际收听的时长。
 *
 * 只累加连续前进的进度差；拖动或缓冲回跳会使差值超过阈值，直接忽略。
 */
internal fun FollowAppState.onProgressTick(progress: PlaybackProgress) {
    if (trackedTrackId == null) return

    val position = progress.positionMs
    val delta = position - lastPositionMs
    lastPositionMs = position

    if (delta in 1..MAX_LISTEN_STEP_MS) {
        listenAccumMs += delta
    }

    if (nowMs() - lastProgressFlushMs <= PROGRESS_FLUSH_MS) return

    // 暂停中拖动进度也要保存一次，使续播位置始终对应用户最后停留的位置。
    flushProgress(rememberPosition = paused, force = paused)
}

/**
 * 结算当前曲目的收听时长，并按需写入续播位置。
 *
 * [rememberPosition] 为 true 时记录当前位置，为 false 时清零，为 null 时保持原值。
 * 只有用户主动暂停时才需要记录续播位置，因此其他调用点都传 false。
 */
private fun FollowAppState.flushProgress(rememberPosition: Boolean?, force: Boolean) {
    val trackId = trackedTrackId
    if (trackId == null) {
        listenAccumMs = 0L
        activeRecordAtMs = null
        return
    }

    val track = trackById(trackId)
    if (track == null) {
        listenAccumMs = 0L
        return
    }

    val position = lastPositionMs.coerceAtLeast(0L)
    val listened = listenAccumMs
    val recordAt = activeRecordAtMs
    val resume = when (rememberPosition) {
        true -> position
        false -> 0L
        null -> track.resumePositionMs
    }
    if (listened <= 0L && resume == track.resumePositionMs) return

    library = library.copy(
        tracks = library.tracks.map {
            if (it.id != trackId) {
                it
            } else {
                it.copy(
                    resumePositionMs = resume,
                    listenedMs = it.listenedMs + listened,
                )
            }
        },
        // 歌单时长单独累计，仅在播放上下文来自歌单时计入，不影响曲库中逐曲的时长。
        playlists = if (listened > 0L && listeningPlaylistId != null) {
            library.playlists.map {
                if (it.id == listeningPlaylistId) it.copy(listenedMs = it.listenedMs + listened) else it
            }
        } else {
            library.playlists
        },
        history = if (recordAt == null) {
            library.history
        } else {
            library.history.map {
                if (it.trackId == trackId && it.startedAtMs == recordAt) {
                    val totalListened = it.listenedMs + listened
                    val completed = it.completed || trackReachedEnd(track, position, totalListened)
                    it.copy(listenedMs = totalListened, completed = completed)
                } else {
                    it
                }
            }
        },
        artistStats = recordArtistListening(track, listened, nowMs()),
    )

    listenAccumMs = 0L
    resolved[trackId]?.let { cached ->
        val updated = library.tracks.firstOrNull { it.id == trackId }
        if (updated != null) resolved[trackId] = cached.copy(track = updated)
    }

    if (force || nowMs() - lastProgressFlushMs > PROGRESS_FLUSH_MS) {
        lastProgressFlushMs = nowMs()
        persistLibrary()
    }
}

/** 播放位置或累计收听达到曲目时长的 85% 即视为听完。 */
private fun trackReachedEnd(track: Track, positionMs: Long, listenedMs: Long): Boolean {
    val duration = track.durationMs
    if (duration <= 0L) return false
    val reached = maxOf(positionMs, listenedMs)
    return reached >= duration * 85 / 100
}

/**
 * 解析播放上下文中的下一首曲目并追加到播放队列。
 * 哔哩哔哩直链有有效期，因此只提前解析一首，不预取整个歌单。
 */
internal fun FollowAppState.prepareNext(currentId: String) {
    ensureQueueContinuation(currentId)
    val order = playContext.ifEmpty { tracksWithSource().map { it.id } }
    val index = order.indexOf(currentId)
    if (index < 0) return

    // 跳过本次会话中被屏蔽的曲目。
    val nextId = order.drop(index + 1).firstOrNull { it !in hiddenFromQueue }
        ?: loopBackId(order, currentId)
        ?: return
    if (!prepared.add(nextId)) return
    val token = ++queuePrefetchToken

    val next = trackById(nextId) ?: return
    val cached = resolved[nextId]
    if (cached != null) {
        Playback.controller.appendQueue(listOf(cached))
        return
    }

    if (next.isLocal) {
        val playable = PlayableTrack(next, next.localAudioUri.orEmpty())
        resolved[nextId] = playable
        Playback.controller.appendQueue(listOf(playable))
        return
    }

    // 已有缓存地址时直接入队，不重复请求解析接口
    val cachedAudio = AudioCache.cachedUri(nextId) ?: AudioSourceStore.loadUrl(nextId)
    if (cachedAudio != null) {
        val playable = PlayableTrack(next, cachedAudio)
        resolved[nextId] = playable
        Playback.controller.appendQueue(listOf(playable))
        AudioCache.ensureCached(nextId, cachedAudio)
        return
    }

    scope.launch {
        runCatching { BilibiliApi.resolve(next.pageUrl) }.onSuccess { result ->
            if (token != queuePrefetchToken) return@onSuccess
            val playable = result.playable.copy(track = mergeMetadata(result.playable.track, next))
            resolved[nextId] = playable
            subtitleUrls[nextId] = result.subtitleUrl
            AudioSourceStore.save(nextId, playable.audioUrl)
            AudioCache.ensureCached(nextId, playable.audioUrl)
            Playback.controller.appendQueue(listOf(playable))
        }.onFailure { error ->
            if (token != queuePrefetchToken) return@onFailure
            AppLog.warn("queue", "预解析下一首失败：${next.title} / ${error.message}")
            prepared.remove(nextId)
        }
    }
}

/** 常规模式播到来源末尾：仅循环全部时回到来源开头；只有一首时交给播放器的单曲循环。 */
private fun FollowAppState.loopBackId(order: List<String>, currentId: String): String? {
    if (queueMode != QueueMode.Normal) return null
    if (playback.value.repeatMode != RepeatMode.All) return null
    val loop = order.filterNot { it in hiddenFromQueue }
    if (loop.size <= 1) return null
    return loop.first().takeIf { it != currentId } ?: loop.getOrNull(1)
}

// 艺人统计按标准化名称累计并随曲库保存
// agents see: .agents/memories/codes/core-ArtistStats.md#累计口径与补齐
/** 把一次播放记到曲目涉及的全部艺人上。 */
private fun FollowAppState.recordArtistPlay(track: Track, now: Long): List<ArtistStat> {
    val names = track.artists
    if (names.isEmpty()) return library.artistStats
    val byKey = library.artistStats.associateBy { artistKey(it.name) }.toMutableMap()
    for (name in names) {
        val key = artistKey(name)
        if (key.isEmpty()) continue
        val previous = byKey[key]
        byKey[key] = ArtistStat(
            name = previous?.name?.takeIf { it.isNotBlank() } ?: name,
            listenedMs = previous?.listenedMs ?: 0L,
            playCount = (previous?.playCount ?: 0) + 1,
            firstListenedAtMs = previous?.firstListenedAtMs?.takeIf { it > 0L } ?: now,
            lastListenedAtMs = now,
        )
    }
    return byKey.values.toList()
}

/** 把一段实际收听时长累加到曲目涉及的全部艺人上。 */
private fun FollowAppState.recordArtistListening(track: Track, listenedMs: Long, now: Long): List<ArtistStat> {
    if (listenedMs <= 0L) return library.artistStats
    val names = track.artists
    if (names.isEmpty()) return library.artistStats
    val byKey = library.artistStats.associateBy { artistKey(it.name) }.toMutableMap()
    for (name in names) {
        val key = artistKey(name)
        if (key.isEmpty()) continue
        val previous = byKey[key]
        byKey[key] = ArtistStat(
            name = previous?.name?.takeIf { it.isNotBlank() } ?: name,
            listenedMs = (previous?.listenedMs ?: 0L) + listenedMs,
            playCount = previous?.playCount ?: 0,
            firstListenedAtMs = previous?.firstListenedAtMs?.takeIf { it > 0L } ?: now,
            lastListenedAtMs = previous?.lastListenedAtMs ?: now,
        )
    }
    return byKey.values.toList()
}

/** 播放进度结算间隔：暂停或拖动时不受此间隔限制。 */
private const val PROGRESS_FLUSH_MS = 10_000L

/** 单次进度差值上限，超过时视为拖动或跳转，不计入收听时长。 */
private const val MAX_LISTEN_STEP_MS = 2_000L
