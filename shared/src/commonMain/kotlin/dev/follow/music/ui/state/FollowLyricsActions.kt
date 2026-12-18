package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.Track
import dev.follow.music.lyrics.LyricCandidate
import kotlinx.coroutines.launch

fun FollowAppState.loadLyrics(track: Track, subtitleUrl: String? = null) {
    // 同一首曲目正在获取歌词或已有可用歌词时不重复请求：
    // 列表选歌会同时触发 playFrom 和播放回调，重复请求会多一次清空与网络请求。
    val existingState = lyricState
    if (lyricsTrackId == track.id &&
        (existingState is LyricLoadState.Loading || existingState is LyricLoadState.Ready)
    ) {
        return
    }
    val token = ++lyricRequestToken
    lyricsTrackId = track.id
    lyrics = null
    lyricState = LyricLoadState.Loading

    scope.launch {
        lyricsRepository.autoMatch(track, subtitleUrl ?: subtitleUrls[track.id])
            .onSuccess { document ->
                if (token != lyricRequestToken || lyricsTrackId != track.id) return@onSuccess
                lyricFailedTrackIds.remove(track.id)
                lyrics = document
                lyricState = LyricLoadState.Ready(document.sourceLabel.ifBlank { "本地歌词" })
            }
            .onFailure { error ->
                if (token != lyricRequestToken || lyricsTrackId != track.id) return@onFailure
                lyricFailedTrackIds += track.id
                AppLog.warn("lyrics", "取词失败：${track.title} / ${error.message}")
                lyricState = LyricLoadState.Failure(
                    error.message?.takeIf { it.isNotBlank() } ?: "没有取到歌词",
                )
            }
    }
}

fun FollowAppState.openLyricOffsetPanel() {
    val track = currentTrack(playback.value) ?: return
    offsetPanel = OffsetPanelState(visible = true, trackId = track.id)
}

fun FollowAppState.closeLyricOffsetPanel() {
    offsetPanel = OffsetPanelState()
}

fun FollowAppState.adjustLyricOffset(trackId: String, deltaMs: Long) {
    val track = trackById(trackId) ?: return
    setLyricOffset(trackId, track.lyricOffsetMs + deltaMs)
}

/** 直接把歌词偏移设为指定值，供面板手动输入使用；超出范围时限制到上下限内。 */
fun FollowAppState.setLyricOffset(trackId: String, offsetMs: Long) {
    val track = trackById(trackId) ?: return
    val clamped = offsetMs.coerceIn(-MAX_LYRIC_OFFSET_MS, MAX_LYRIC_OFFSET_MS)
    if (clamped == track.lyricOffsetMs) return
    replaceTrack(track.copy(lyricOffsetMs = clamped))
}

fun FollowAppState.resetLyricOffset(trackId: String) {
    val track = trackById(trackId) ?: return
    replaceTrack(track.copy(lyricOffsetMs = 0L))
}

fun FollowAppState.openLyricSearch() {
    val track = currentTrack(playback.value) ?: return
    search = LyricSearchState(
        visible = true,
        trackId = track.id,
        query = "${track.artists.firstOrNull().orEmpty()} ${track.title}".trim(),
    )
    if (search.query.isNotBlank()) runSearch(search.query)
}

fun FollowAppState.closeLyricSearch() {
    searchRequestToken += 1
    search = search.copy(visible = false)
}

fun FollowAppState.updateSearchQuery(text: String) {
    search = search.copy(query = text)
}

fun FollowAppState.runSearch(term: String) {
    if (term.isBlank()) return
    val token = ++searchRequestToken
    search = search.copy(loading = true, message = null)

    scope.launch {
        val outcome = runCatching { lyricsRepository.search(term, markWordSync = true) }
        if (token != searchRequestToken) return@launch
        outcome
            .onFailure { error ->
                AppLog.warn("lyrics", "歌词搜索失败：$term / ${error.message}")
            }
        val results = outcome.getOrDefault(emptyList())
        val failure = outcome.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
        search = search.copy(
            loading = false,
            results = results,
            message = when {
                failure != null -> failure
                results.isEmpty() -> "没有搜到结果，换一组关键词试试"
                else -> null
            },
        )
    }
}

fun FollowAppState.applyCandidate(candidate: LyricCandidate) {
    // 歌词归属打开搜索面板时的曲目，应用搜索结果期间不跟随正在播放的曲目变化。
    val track = search.trackId?.let { trackById(it) } ?: currentTrack(playback.value) ?: return
    val token = ++lyricRequestToken
    searchRequestToken += 1
    search = search.copy(loading = true, message = null)

    scope.launch {
        lyricsRepository.load(candidate, track)
            .onSuccess { document ->
                if (token != lyricRequestToken) return@onSuccess
                lyricFailedTrackIds.remove(track.id)
                lyrics = document
                lyricsTrackId = track.id
                lyricState = LyricLoadState.Ready(document.sourceLabel)
                search = search.copy(visible = false, loading = false)
                replaceTrack(track.copy(lyricSource = candidate.provider))
            }
            .onFailure { error ->
                if (token != lyricRequestToken) return@onFailure
                search = search.copy(loading = false, message = error.message ?: "取歌词失败")
            }
    }
}
