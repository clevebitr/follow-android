package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.Track
import dev.follow.music.core.segmentTitleWords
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
    val titleTokens = segmentTitleWords(track.title)
        .ifEmpty { listOf(track.title.trim()) }
        .filter { it.isNotBlank() }
        .map { MatchToken(it) }
    val artistTokens = track.artists
        .filter { it.isNotBlank() }
        .map { MatchToken(it, fromArtist = true) }
    val tokens = (artistTokens + titleTokens).distinctBy { it.fromArtist to it.text.lowercase() }
    match = MatchState(
        visible = true,
        trackId = track.id,
        phase = MatchPhase.Segment,
        tokens = tokens,
    )
}

/** 在分词窗口切换一个词的选中状态。 */
fun FollowAppState.toggleMatchToken(index: Int) {
    if (index !in match.tokens.indices) return
    match = match.copy(
        selectedTokens = if (index in match.selectedTokens) {
            match.selectedTokens - index
        } else {
            match.selectedTokens + index
        },
    )
}

fun FollowAppState.selectAllMatchTokens() {
    match = match.copy(selectedTokens = match.tokens.indices.toSet())
}

fun FollowAppState.clearMatchTokens() {
    match = match.copy(selectedTokens = emptySet())
}

/** 分词确认：只有选中的词参与拼词并进入候选搜索。 */
fun FollowAppState.confirmMatchSegments() {
    val query = matchQueryFromSelection(match.tokens, match.selectedTokens)
    if (query.isBlank()) return
    match = match.copy(phase = MatchPhase.Search, query = query, results = emptyList(), message = null)
    runMatch(query)
}

/** 从候选搜索返回分词窗口，取消尚未完成的搜索并保留上次选中的词。 */
fun FollowAppState.reopenMatchSegments() {
    matchRequestToken += 1
    match = match.copy(phase = MatchPhase.Segment, loading = false, message = null)
}

/** 按原顺序拼接选中的词，未选中的词不会进入检索词。 */
internal fun matchQueryFromSelection(tokens: List<MatchToken>, selected: Set<Int>): String =
    tokens.indices
        .asSequence()
        .filter { it in selected }
        .map { tokens[it].text }
        .filter { it.isNotBlank() }
        .joinToString(" ")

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
