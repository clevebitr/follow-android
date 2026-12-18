package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.Track
import dev.follow.music.core.withParsedArtists
import dev.follow.music.lyrics.LyricCandidate
import kotlinx.coroutines.launch
fun FollowAppState.openEditTrack(track: Track) {
    edit = TrackEditState(
        track = track,
        title = track.title,
        artist = track.artist,
        album = track.album,
    )
}

fun FollowAppState.updateEditTitle(value: String) {
    edit = edit.copy(title = value)
}

fun FollowAppState.updateEditArtist(value: String) {
    edit = edit.copy(artist = value)
}

fun FollowAppState.updateEditAlbum(value: String) {
    edit = edit.copy(album = value)
}

fun FollowAppState.closeEditTrack() {
    edit = TrackEditState()
}

fun FollowAppState.saveEditTrack() {
    val track = edit.track ?: return
    val title = edit.title.trim()
    if (title.isEmpty()) {
        edit = edit.copy(track = track)
        return
    }

    val updated = track.copy(
        title = title,
        artist = edit.artist.trim(),
        album = edit.album.trim(),
    ).withParsedArtists()
    replaceTrack(updated)
    edit = TrackEditState()
    AppLog.info("metadata", "手动修改曲目信息：$title")
    onTrackMetadataChanged(updated)
}

fun FollowAppState.openMatch(track: Track) {
    // 预填第一位作者：整串「A/B/C 歌名」在歌词和元数据接口中都搜不到。
    val query = "${track.artists.firstOrNull().orEmpty()} ${track.title}".trim()
    match = MatchState(visible = true, trackId = track.id, query = query)
    if (query.isNotBlank()) runMatch(query)
}

fun FollowAppState.closeMatch() {
    matchRequestToken += 1
    match = match.copy(visible = false)
}

fun FollowAppState.updateMatchQuery(value: String) {
    match = match.copy(query = value)
}

fun FollowAppState.runMatch(term: String) {
    if (term.isBlank()) return
    val token = ++matchRequestToken
    match = match.copy(loading = true, message = null)

    scope.launch {
        val results = runCatching { lyricsRepository.search(term) }
            .onFailure { AppLog.error("metadata", "元数据搜索失败", it) }
            .getOrDefault(emptyList())
        if (token != matchRequestToken) return@launch

        match = match.copy(
            loading = false,
            results = results,
            message = if (results.isEmpty()) "没有搜到结果，换一组关键词试试" else null,
        )
    }
}

fun FollowAppState.applyMatch(candidate: LyricCandidate) {
    val trackId = match.trackId ?: return
    val track = trackById(trackId) ?: return

    val token = ++matchRequestToken
    match = match.copy(loading = true, message = null)
    scope.launch {
        val cover = runCatching { lyricsRepository.coverFor(candidate) }.getOrNull()
        if (token != matchRequestToken) return@launch

        val updated = track.copy(
            title = candidate.title.ifBlank { track.title },
            artist = candidate.artist.ifBlank { track.artist },
            album = candidate.album.ifBlank { track.album },
            coverUrl = cover ?: track.coverUrl,
            metadataSource = candidate.provider,
        ).withParsedArtists()
        replaceTrack(updated)
        match = MatchState()
        AppLog.info("metadata", "匹配元数据：${candidate.title} / ${candidate.artist}")
        onTrackMetadataChanged(updated)
    }
}
