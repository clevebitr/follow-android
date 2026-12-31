package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.PlaySource
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.Track
import dev.follow.music.core.resumePointMs
import dev.follow.music.data.AudioCache
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.net.BilibiliApi
import dev.follow.music.player.Playback
import kotlinx.coroutines.launch

// 播放上下文须由调用方显式传入
// agents see: .agents/memories/codes/state-FollowAppState.md#续播位置与播放上下文
/**
 * 播放一首曲目，默认从头开始。
 *
 * 若该曲目正在播放，只切换到播放页，不重新开始。
 * 不会自动从暂停点继续，需要续播时使用 [resumeFrom]。
 */
fun FollowAppState.play(track: Track, restart: Boolean = false, context: List<String>? = null) {
    val currentId = pendingTrackId ?: playback.value.trackId
    if (!restart && currentId == track.id) {
        // 点击正在播放的曲目只切换到播放页，不清除当前收听所属的歌单。
        navigateTo(Screen.Player)
        return
    }
    // 通用入口默认不归属任何歌单；从歌单开始播放的路径会在调用后设置归属。
    listeningPlaylistId = null
    listeningSource = PlaySource.Library
    playFrom(track, startPositionMs = 0L, context = context)
}

/** 从上次暂停处继续；没有可用的暂停点时等同于 [play]。 */
fun FollowAppState.resumeFrom(track: Track) {
    playFrom(track, startPositionMs = resumePointOf(track))
}

/**
 * 曲目当前的续播位置。不足 3 秒或距结尾不足 5 秒时返回 0，
 * 界面据此决定是否显示「继续上次」入口。
 */
fun FollowAppState.resumePointOf(track: Track): Long = resumePointMs(track)

/** 换曲与设置起点的公共逻辑：解析音轨后从 [startPositionMs] 开始播放。 */
private fun FollowAppState.playFrom(track: Track, startPositionMs: Long, context: List<String>? = null) {
    listeningPlaylistId = null
    listeningSource = PlaySource.Library
    val requestToken = ++playRequestToken
    pendingTrackId = track.id.takeIf { it != playback.value.trackId }
    // 切换到缓存曲目或本地曲目时不会进入 Loading，需要先清除之前解析的加载状态。
    if (!importSession.loading && importState is ImportState.Loading) importState = ImportState.Idle
    navigateTo(Screen.Player)
    // 单曲点播以曲库为来源队列；随机开关打开时把来源顺序打乱并把当前曲目放在首位。
    val sourceOrder = (context?.takeIf { it.isNotEmpty() } ?: tracksWithSource().map { it.id })
        .let { order -> if (track.id in order) order else listOf(track.id) + order }
    queueSourceOrder = sourceOrder
    queueGeneratedIds = emptySet()
    playContext = if (queueShuffle) shuffledOrderAround(sourceOrder, track.id) else sourceOrder

    val cached = resolved[track.id]
    if (cached != null) {
        Playback.controller.playQueue(listOf(cached), 0, startPositionMs)
        loadLyrics(track, subtitleUrls[track.id])
        prepareNext(track.id)
        return
    }

    if (track.isLocal) {
        val playable = PlayableTrack(track, track.localAudioUri.orEmpty())
        resolved[track.id] = playable
        Playback.controller.playQueue(listOf(playable), 0, startPositionMs)
        loadLyrics(track, null)
        prepareNext(track.id)
        return
    }

    // 音频文件已缓存时直接播本地文件，离线也能重放
    val cachedFileUri = AudioCache.cachedUri(track.id)
    if (cachedFileUri != null) {
        playResolved(track, cachedFileUri, startPositionMs)
        return
    }
    // 直链仍在有效期内时无需重新解析
    val cachedUrl = AudioSourceStore.loadUrl(track.id)
    if (cachedUrl != null) {
        AudioCache.ensureCached(track.id, cachedUrl)
        playResolved(track, cachedUrl, startPositionMs)
        return
    }

    importState = ImportState.Loading
    // 歌词获取与音轨解析互不依赖，提前开始以便播放页展开时已有歌词可排版；
    // 解析成功后再次调用会在仍失败时带上站内字幕地址重试。
    loadLyrics(track, subtitleUrls[track.id])
    scope.launch {
        runCatching { BilibiliApi.resolve(track.pageUrl) }
            .onSuccess { result ->
                if (requestToken != playRequestToken) return@onSuccess
                importState = ImportState.Idle
                val playable = result.playable.copy(
                    track = mergeMetadata(result.playable.track, track),
                )
                resolved[track.id] = playable
                subtitleUrls[track.id] = result.subtitleUrl
                AudioSourceStore.save(track.id, playable.audioUrl)
                AudioCache.ensureCached(track.id, playable.audioUrl)

                if (track.id != playback.value.trackId) pendingTrackId = track.id
                Playback.controller.playQueue(listOf(playable), 0, startPositionMs)
                loadLyrics(track, result.subtitleUrl)
                prepareNext(track.id)
            }
            .onFailure { error ->
                if (requestToken != playRequestToken) return@onFailure
                if (pendingTrackId == track.id) pendingTrackId = null
                AppLog.error("play", "音轨解析失败：${track.title}", error)
                importState = ImportState.Failure(error.message ?: "音轨解析失败")
            }
    }
}

/** 从局域网互联设备接管播放：按对方给出的进度开始播放。 */
fun FollowAppState.playFromRemote(track: Track, positionMs: Long) {
    playFrom(track, startPositionMs = positionMs.coerceAtLeast(0L))
}

/** 用已得到的音频地址开始播放，并接上歌词与下一首预处理。 */
private fun FollowAppState.playResolved(track: Track, audioUrl: String, startPositionMs: Long) {
    val playable = resolved[track.id]?.takeIf { it.audioUrl == audioUrl } ?: PlayableTrack(track, audioUrl)
    resolved[track.id] = playable
    Playback.controller.playQueue(listOf(playable), 0, startPositionMs)
    loadLyrics(track, subtitleUrls[track.id])
    prepareNext(track.id)
}
