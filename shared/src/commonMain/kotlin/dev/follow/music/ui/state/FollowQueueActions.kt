package dev.follow.music.ui.state

import dev.follow.music.core.PlaySource
import dev.follow.music.core.Playlist
import dev.follow.music.core.QueueMode
import dev.follow.music.core.QueueRecommendationInput
import dev.follow.music.core.QueueRecommender
import dev.follow.music.core.RadioMode
import dev.follow.music.core.RadioRecommendationInput
import dev.follow.music.core.RadioRecommender
import dev.follow.music.core.Track
import dev.follow.music.core.playableOnly
import dev.follow.music.data.QueueSettings
import dev.follow.music.data.QueueStore
import dev.follow.music.platform.deleteLocalCover
import dev.follow.music.player.Playback
import dev.follow.music.player.RepeatMode

/** 无限模式希望保留的待播曲目数，低于此值时在队尾补一批。 */
private const val InfiniteQueueAheadTarget = 6

/** 电台模式希望保留的待播曲目数。 */
private const val RadioQueueAheadTarget = 6

/** 智能推荐与无限模式每批追加的曲目数。 */
private const val RecommendedBatchSize = 6

// ---------------------------------------------------------------- 播放队列

/** 队列里当前曲目之后的曲目，按播放顺序，已去掉屏蔽项。 */
fun FollowAppState.upcomingQueue(): List<Track> {
    val currentId = playback.value.trackId
    val order = playContext.ifEmpty { tracksWithSource().map { it.id } }
    val start = order.indexOf(currentId).let { if (it < 0) -1 else it }
    return order.drop(start + 1)
        .filterNot { it in hiddenFromQueue }
        .mapNotNull { trackById(it) }
        .distinctBy { it.id }
}

/** 切换队列模式；切回常规模式时清掉尚未播放的推荐项。 */
fun FollowAppState.setQueueMode(mode: QueueMode) {
    if (queueMode == mode) return
    queueMode = mode
    QueueStore.save(QueueSettings(mode))
    if (mode == QueueMode.Normal) dropGeneratedUpcoming()
    refreshUpcomingQueue()
}

/** 把未播放的推荐项从队列中移除，已播过的前缀保留。 */
private fun FollowAppState.dropGeneratedUpcoming() {
    if (queueGeneratedIds.isEmpty()) return
    val currentId = playback.value.trackId
    val index = playContext.indexOf(currentId)
    if (index < 0) return
    playContext = playContext.take(index + 1) +
        playContext.drop(index + 1).filterNot { it in queueGeneratedIds }
    queueGeneratedIds = emptySet()
}

/**
 * 切换随机播放。
 *
 * 随机在队列层直接打乱待播部分，不交给播放器的 shuffle；
 * 关闭时按来源顺序恢复剩余的原队列曲目，推荐的曲目留在末尾。
 */
fun FollowAppState.toggleQueueShuffle() {
    val enabled = !queueShuffle
    queueShuffle = enabled
    val currentId = playback.value.trackId
    val index = if (currentId == null) -1 else playContext.indexOf(currentId)
    if (index >= 0) {
        val prefix = playContext.take(index + 1)
        val rest = playContext.drop(index + 1)
        val reordered = if (enabled) {
            rest.shuffled()
        } else {
            val restSet = rest.toSet()
            // 只按来源顺序恢复非推荐项，推荐项保留在末尾，不混回来源队列。
            val sourceRest = queueSourceOrder.filter { it in restSet && it !in queueGeneratedIds }
            val sourceSet = sourceRest.toSet()
            sourceRest + rest.filterNot { it in sourceSet }
        }
        playContext = prefix + reordered
    }
    refreshUpcomingQueue()
}

/** 按当前模式在队尾补齐待播推荐项；常规模式不追加。 */
// 模式切换、随机与回绕规则
// agents see: .agents/memories/codes/state-FollowAppState.md#队列模式与回绕
internal fun FollowAppState.ensureQueueContinuation(currentId: String) {
    if (queueMode == QueueMode.Normal) return
    val index = playContext.indexOf(currentId)
    if (index < 0) return
    val upcoming = playContext.drop(index + 1).filterNot { it in hiddenFromQueue }
    when (queueMode) {
        QueueMode.Smart -> if (upcoming.isNotEmpty()) return
        QueueMode.Infinite -> if (upcoming.size >= InfiniteQueueAheadTarget) return
        QueueMode.Radio -> if (upcoming.size >= RadioQueueAheadTarget) return
        QueueMode.Normal -> return
    }

    // 已播前缀不再留在队列里：避免与再次入队的旧曲目重名导致定位歧义，
    // 也让无限模式在轮完一遍后能重新轮换整库。
    if (index > 0) {
        playContext = playContext.drop(index)
        val kept = playContext.toSet()
        queueGeneratedIds = queueGeneratedIds.filterTo(mutableSetOf()) { it in kept }
    }
    val remaining = playContext.drop(1).filterNot { it in hiddenFromQueue }
    val seedId = remaining.lastOrNull() ?: currentId
    val limit = when (queueMode) {
        QueueMode.Smart -> RecommendedBatchSize
        QueueMode.Infinite -> maxOf(RecommendedBatchSize, InfiniteQueueAheadTarget - remaining.size + 2)
        QueueMode.Radio -> maxOf(RecommendedBatchSize, RadioQueueAheadTarget - remaining.size + 2)
        QueueMode.Normal -> 0
    }
    val batch = if (queueMode == QueueMode.Radio) {
        RadioRecommender.recommend(
            RadioRecommendationInput(
                mode = RadioMode.Taste,
                tracks = library.tracks,
                history = library.history,
                artistStats = library.artistStats,
                playlists = library.playlists,
                dislikedIds = radioDislikedIds,
                seedTrackIds = listOf(seedId),
                excludeIds = playContext.toSet(),
                nowMs = nowMs(),
                limit = limit,
            ),
        )
    } else {
        QueueRecommender.recommend(
            QueueRecommendationInput(
                mode = queueMode,
                tracks = library.tracks,
                artistStats = library.artistStats,
                history = library.history,
                currentTrackId = seedId,
                // 整个队列里的 id 都排除，保证同一首不会在队列中重复出现。
                queuedIds = playContext,
                hiddenIds = hiddenFromQueue,
                nowMs = nowMs(),
                limit = limit,
            ),
        )
    }
    if (batch.isEmpty()) return
    queueGeneratedIds = queueGeneratedIds + batch
    playContext = playContext + batch
}

/**
 * 将队列中的一首曲目上移或下移一个位置，跨过屏蔽项时使用最近的可交换项。
 *
 * [commit] 为 false 时只修改内存顺序：拖动过程中每次越过一行都会调用，
 * 每次都清空队列并重排会触发预解析与网络请求，导致拖动卡顿。
 */
fun FollowAppState.moveQueueItem(track: Track, delta: Int, commit: Boolean = true) {
    val order = playContext.toMutableList()
    val index = order.indexOf(track.id)
    if (index < 0) return

    var target = index + delta
    while (target in order.indices && order[target] in hiddenFromQueue) {
        target += delta
    }
    if (target !in order.indices) return

    order.removeAt(index)
    order.add(target, track.id)
    playContext = order
    if (commit) refreshUpcomingQueue()
}

/** 拖动结束后调用，把手势期间的多次移动一次性同步到播放器。 */
fun FollowAppState.commitQueueOrder() {
    refreshUpcomingQueue()
}

/** 从本次播放队列中屏蔽一首曲目；曲库中的条目不受影响，下次播放仍会出现。 */
fun FollowAppState.hideFromQueue(track: Track) {
    hiddenFromQueue = hiddenFromQueue + track.id
    refreshUpcomingQueue()
    notify("已从队列移除《${track.title}》")
}

/** 撤销全部屏蔽。 */
fun FollowAppState.restoreQueue() {
    if (hiddenFromQueue.isEmpty()) return
    hiddenFromQueue = emptySet()
    refreshUpcomingQueue()
}

/** 重新按曲库生成播放队列，保留当前曲目并清空屏蔽项。 */
fun FollowAppState.regenerateQueue() {
    val currentId = playback.value.trackId ?: return
    val sourceOrder = tracksWithSource().map { it.id }
    queueSourceOrder = sourceOrder
    hiddenFromQueue = emptySet()
    queueGeneratedIds = emptySet()
    playContext = when {
        queueShuffle -> shuffledOrderAround(sourceOrder, currentId)
        currentId in sourceOrder -> sourceOrder
        else -> listOf(currentId) + sourceOrder
    }
    refreshUpcomingQueue()
    notify("已按曲库重新生成队列")
}

/** 把 [trackId] 放到首位，其余按 [order] 的顺序随机排列。 */
internal fun shuffledOrderAround(order: List<String>, trackId: String): List<String> {
    val others = order.filter { it != trackId }.shuffled()
    return listOf(trackId) + others
}

fun FollowAppState.openQueuePanel(mode: QueuePanel) {
    queuePanel = mode
}

fun FollowAppState.closeQueuePanel() {
    queuePanel = QueuePanel.Hidden
}

/**
 * 队列被编辑后重新设置播放器中的待播曲目。
 *
 * 播放器只持有当前曲目与预排的一首，因此清空待播后重新补充一首即可，
 * 正在播放的曲目不受影响。
 */
internal fun FollowAppState.refreshUpcomingQueue() {
    queuePrefetchToken += 1
    Playback.controller.clearUpcoming()
    prepared.clear()
    playback.value.trackId?.let { prepareNext(it) }
}

/** 从曲库第一首开始按曲库顺序播放；占位曲目不参与。 */
fun FollowAppState.playAll() {
    val tracks = tracksWithSource()
    val first = tracks.firstOrNull() ?: return
    play(first, context = tracks.map { it.id })
}

/**
 * 从曲库随机选择一首开始播放，后续队列同样按曲库随机排列。
 *
 * 避开当前曲目：选到同一首时 [play] 只会跳转到播放页，不会重新开始播放。
 */
fun FollowAppState.shuffleAll() {
    val tracks = tracksWithSource()
    if (tracks.isEmpty()) return
    val currentId = pendingTrackId ?: playback.value.trackId
    val candidates = tracks.filter { it.id != currentId }.ifEmpty { tracks }
    queueShuffle = true
    play(candidates.random())
}

fun FollowAppState.playPlaylist(playlist: Playlist) {
    val tracks = playlist.trackIds
        .mapNotNull { id -> trackById(id) }
        .playableOnly()
    val first = tracks.firstOrNull() ?: return
    play(first, context = tracks.map { it.id })
    // 这次收听记到该歌单上，与曲库中逐曲的时长分开累计。
    listeningPlaylistId = playlist.id
    listeningSource = PlaySource.Playlist
}

/** 在歌单详情中播放一首曲目：队列按歌单顺序生成，收听时长也记在该歌单上。 */
fun FollowAppState.playFromPlaylist(playlist: Playlist, track: Track) {
    if (track.pendingSource) return
    val order = playlist.trackIds
        .mapNotNull { id -> trackById(id) }
        .playableOnly()
        .map { it.id }
    play(track, context = order.takeIf { it.isNotEmpty() })
    listeningPlaylistId = playlist.id
    listeningSource = PlaySource.Playlist
}

/** 调整曲库内顺序，歌单顺序不受影响。 */
fun FollowAppState.moveTrack(track: Track, delta: Int) {
    val tracks = library.tracks.toMutableList()
    val index = tracks.indexOfFirst { it.id == track.id }
    val target = index + delta
    if (index < 0 || target !in tracks.indices) return

    val moved = tracks.removeAt(index)
    tracks.add(target, moved)
    library = library.copy(tracks = tracks)
    persistLibrary()
}

fun FollowAppState.removeTrack(track: Track) {
    val playing = playback.value.trackId == track.id
    if (pendingTrackId == track.id) {
        pendingTrackId = null
        playRequestToken += 1
        if (!importSession.loading && importState is ImportState.Loading) {
            importState = ImportState.Idle
        }
    }

    library = library.copy(
        tracks = library.tracks.filterNot { it.id == track.id },
        playlists = library.playlists.map { playlist ->
            playlist.copy(trackIds = playlist.trackIds.filterNot { it == track.id })
        },
    )
    resolved.remove(track.id)
    subtitleUrls.remove(track.id)
    prepared.remove(track.id)
    metadataFetching.remove(track.id)
    playContext = playContext.filterNot { it == track.id }
    queueSourceOrder = queueSourceOrder.filterNot { it == track.id }
    queueGeneratedIds = queueGeneratedIds - track.id
    queuePrefetchToken += 1
    lyricsRepository.invalidate(track)
    if (track.isLocal) deleteLocalCover(track.coverUrl)

    // 移出正在播放的曲目时必须同时停止播放器，
    // 否则界面显示未在播放但声音仍在输出。
    if (playing) {
        lyricRequestToken += 1
        lyrics = null
        lyricsTrackId = null
        lyricState = LyricLoadState.Idle
        Playback.controller.stop()
    }

    persistLibrary()
}
