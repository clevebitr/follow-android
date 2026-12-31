package dev.follow.music.ui.state

import dev.follow.music.core.PlaySource
import dev.follow.music.core.QueueMode
import dev.follow.music.core.RadioMode
import dev.follow.music.core.RadioRecommendationInput
import dev.follow.music.core.RadioRecommender
import dev.follow.music.core.Track
import dev.follow.music.core.playableOnly
import dev.follow.music.data.QueueSettings
import dev.follow.music.data.QueueStore
import dev.follow.music.data.RadioSettings
import dev.follow.music.data.RadioStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.random.Random

/** 电台开局时一次生成的曲目数量。 */
private const val RadioBatchSize = 20

/** 每日推荐的随机种子按自然日切换，同一天重复进入保持相同内容。 */
private const val DAY_MS = 86_400_000L

// 电台推荐由离线引擎生成，开局后由 QueueMode.Radio 持续补充
/**
 * 以当前口味生成一批电台曲目并开始播放。
 *
 * 以正在播放的曲目与最近播放作为种子，混合长期口味、今日新鲜度与探索位；
 * 首曲由本批得分最高者担任，其余作为待播队列。
 */
fun FollowAppState.startTasteRadio() {
    val playable = tracksWithSource()
    if (playable.isEmpty()) {
        notify("曲库为空，先导入曲目再开电台")
        return
    }
    val currentId = playback.value.trackId
    val seeds = buildList {
        currentId?.let { add(it) }
        library.history.takeLast(6).forEach { record -> add(record.trackId) }
    }.distinct()
    val order = RadioRecommender.recommend(
        RadioRecommendationInput(
            mode = RadioMode.Taste,
            tracks = library.tracks,
            history = library.history,
            artistStats = library.artistStats,
            playlists = library.playlists,
            dislikedIds = radioDislikedIds,
            seedTrackIds = seeds,
            excludeIds = emptySet(),
            nowMs = nowMs(),
            limit = RadioBatchSize,
        ),
    )
    startRadioOrder(order, "已开始为你电台")
}

/** 按日期固定随机种子生成每日推荐，减少同一天多次生成的随机波动。 */
fun FollowAppState.startDailyMix() {
    if (tracksWithSource().isEmpty()) {
        notify("曲库为空，先导入曲目再开电台")
        return
    }
    val daySeed = (nowMs() / DAY_MS).toInt()
    val order = RadioRecommender.recommend(
        RadioRecommendationInput(
            mode = RadioMode.Daily,
            tracks = library.tracks,
            history = library.history,
            artistStats = library.artistStats,
            playlists = library.playlists,
            dislikedIds = radioDislikedIds,
            seedTrackIds = emptyList(),
            excludeIds = emptySet(),
            nowMs = nowMs(),
            limit = RadioBatchSize,
        ),
        Random(daySeed),
    )
    startRadioOrder(order, "已生成今日推荐")
}

/** 以指定曲目为种子开电台：立即播放该曲目，后续由电台引擎按相似度补充。 */
fun FollowAppState.startTrackRadio(track: Track) {
    if (track.pendingSource) return
    queueMode = QueueMode.Radio
    queueShuffle = false
    QueueStore.save(QueueSettings(QueueMode.Radio))
    play(track, context = listOf(track.id))
    listeningSource = PlaySource.Radio
    notify("已按《${track.title}》开电台")
}

/** 以歌单内的多首曲目为种子开电台，推荐结果排除歌单原有曲目。 */
fun FollowAppState.startPlaylistRadio(playlistId: String) {
    val playlist = library.playlists.firstOrNull { it.id == playlistId } ?: return
    val seeds = playlist.trackIds
        .mapNotNull { id -> trackById(id) }
        .playableOnly()
        .take(6)
        .map { it.id }
    if (seeds.isEmpty()) {
        notify("歌单里没有可播放的曲目")
        return
    }
    val order = RadioRecommender.recommend(
        RadioRecommendationInput(
            mode = RadioMode.Taste,
            tracks = library.tracks,
            history = library.history,
            artistStats = library.artistStats,
            playlists = library.playlists,
            dislikedIds = radioDislikedIds,
            seedTrackIds = seeds,
            excludeIds = playlist.trackIds.toSet(),
            nowMs = nowMs(),
            limit = RadioBatchSize,
        ),
    )
    startRadioOrder(order, "已按《${playlist.name}》开电台")
}

/** 标记电台不想再听的曲目：后续批次直接排除，并移除尚未播放的同一首。 */
fun FollowAppState.dislikeRadioTrack(track: Track) {
    if (track.id in radioDislikedIds) return
    val updated = radioDislikedIds + track.id
    radioDislikedIds = updated
    scope.launch(Dispatchers.Default) {
        runCatching { RadioStore.save(RadioSettings(updated)) }
    }
    val currentId = playback.value.trackId
    val currentIndex = if (currentId == null) -1 else playContext.indexOf(currentId)
    val targetIndex = playContext.indexOf(track.id)
    if (currentIndex >= 0 && targetIndex > currentIndex) {
        val remaining = playContext.toMutableList().apply { removeAt(targetIndex) }
        playContext = remaining
        queueGeneratedIds = queueGeneratedIds - track.id
        refreshUpcomingQueue()
    }
    notify("将减少《${track.title}》的推荐")
}

private fun FollowAppState.startRadioOrder(order: List<String>, notice: String) {
    val firstId = order.firstOrNull() ?: return
    val first = trackById(firstId) ?: return
    queueMode = QueueMode.Radio
    queueShuffle = false
    QueueStore.save(QueueSettings(QueueMode.Radio))
    play(first, context = order)
    listeningSource = PlaySource.Radio
    queueGeneratedIds = order.drop(1).toSet()
    notify(notice)
}
