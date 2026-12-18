package dev.follow.music.ui.state

import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.playableOnly
import dev.follow.music.platform.deleteLocalCover
import dev.follow.music.player.Playback

// ---------------------------------------------------------------- 播放队列

/** 队列里当前曲目之后的曲目，按播放顺序，已去掉屏蔽项。 */
fun FollowAppState.upcomingQueue(): List<Track> {
    val currentId = playback.value.trackId
    val order = playContext.ifEmpty { tracksWithSource().map { it.id } }
    val start = order.indexOf(currentId).let { if (it < 0) -1 else it }
    return order.drop(start + 1)
        .filterNot { it in hiddenFromQueue }
        .mapNotNull { trackById(it) }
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

/** 重新随机生成播放队列，把当前曲目放在最前面。 */
fun FollowAppState.regenerateQueue() {
    val currentId = playback.value.trackId ?: return
    playContext = shuffledQueueAround(currentId)
    hiddenFromQueue = emptySet()
    refreshUpcomingQueue()
    notify("已按曲库重新生成队列")
}

/** 当前曲目排在首位，其余曲目随机排列。 */
internal fun FollowAppState.shuffledQueueAround(trackId: String): List<String> {
    val others = tracksWithSource().map { it.id }
        .filter { it != trackId }
        .shuffled()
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
private fun FollowAppState.refreshUpcomingQueue() {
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
