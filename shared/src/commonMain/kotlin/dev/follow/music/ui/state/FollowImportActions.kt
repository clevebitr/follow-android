package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.BilibiliLinks
import dev.follow.music.core.Track
import dev.follow.music.core.findPlaceholderToClaim
import dev.follow.music.core.localTrackId
import dev.follow.music.core.replacePlaylistTrackId
import dev.follow.music.core.withParsedArtists
import dev.follow.music.data.AudioCache
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.net.BilibiliApi
import dev.follow.music.platform.pickLocalAudioFiles
import dev.follow.music.platform.readLocalAudioMetadata
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 提交链接解析：打开底部导入面板，解析中显示进度指示器，成功后留在面板中操作。 */
fun FollowAppState.submitInput(raw: String) {
    val text = raw.trim()
    if (text.isEmpty()) return
    if (importSession.loading) return

    importToken += 1
    val token = importToken
    importLyricToken += 1
    importJob?.cancel()
    importLyricJob?.cancel()

    importSession = ImportSessionState(visible = true, rawInput = text, loading = true)
    importState = ImportState.Loading
    AppLog.info("import", "导入链接：$text")

    importJob = scope.launch {
        runCatching { BilibiliApi.resolve(text) }
            .onSuccess { result ->
                if (token != importToken) return@onSuccess
                val playable = result.playable
                val id = playable.track.id
                subtitleUrls[id] = result.subtitleUrl

                val existing = library.tracks.firstOrNull { it.id == id }
                // 分享歌单中的占位曲目等待用户准备音频：导入的链接匹配时直接替换该占位曲目。
                val claimed = if (existing == null) {
                    findPlaceholderToClaim(library.tracks, playable.track.title, playable.track.artist)
                } else {
                    null
                }

                val finalTrack = when {
                    existing != null -> existing
                    claimed != null -> {
                        val promoted = playable.track.copy(addedAtMs = nowMs())
                        library = library.copy(
                            tracks = library.tracks.filterNot { it.id == claimed.id } + promoted,
                            playlists = replacePlaylistTrackId(
                                library.playlists,
                                fromId = claimed.id,
                                toId = promoted.id,
                            ),
                        )
                        promoted
                    }

                    else -> {
                        val added = playable.track.copy(addedAtMs = nowMs())
                        library = library.copy(tracks = library.tracks + added)
                        added
                    }
                }
                resolved[id] = playable.copy(track = finalTrack)
                AudioSourceStore.save(id, playable.audioUrl)
                AudioCache.ensureCached(id, playable.audioUrl)
                if (existing == null) persistLibrary()
                AppLog.info("import", "解析成功：${finalTrack.title}")

                importState = ImportState.Idle
                input = ""
                importSession = importSession.copy(
                    loading = false,
                    failure = null,
                    trackId = id,
                    alreadyInLibrary = existing != null,
                    claimedPlaceholder = claimed != null,
                )
                // 解析完成后不自动播放或跳页，由面板中的操作入口决定。
                fetchImportLyrics(finalTrack, result.subtitleUrl)
                ensureMusicMetadata(id)
            }
            .onFailure { error ->
                if (token != importToken) return@onFailure
                AppLog.error("import", "解析失败", error)
                val message = error.message?.takeIf { it.isNotBlank() } ?: "解析失败，请检查链接"
                importState = ImportState.Failure(message)
                importSession = importSession.copy(loading = false, failure = message)
            }
    }
}

/** 打开导入面板并停在未提交的输入状态；面板中的输入和两个导入动作由面板处理。 */
fun FollowAppState.openImportSheet() {
    if (importSession.visible) return
    importSession = ImportSessionState(visible = true)
}

/** 关闭导入面板；解析中关闭时取消本次解析并复位。 */
fun FollowAppState.dismissImportSheet() {
    val wasLoading = importSession.loading
    importToken += 1
    importLyricToken += 1
    importJob?.cancel()
    importLyricJob?.cancel()
    importJob = null
    importLyricJob = null
    importSession = ImportSessionState()
    if (wasLoading) importState = ImportState.Idle
}

/** 解析失败后在面板里重试同一个链接。 */
fun FollowAppState.retryImport() {
    val raw = importSession.rawInput.trim()
    if (raw.isEmpty() || importSession.loading) return
    submitInput(raw)
}

/** 歌词匹配失败后在面板中手动重试。 */
fun FollowAppState.retryImportLyrics() {
    val track = trackById(importSession.trackId) ?: return
    fetchImportLyrics(track)
}

/** 只为面板中的曲目获取歌词：更新面板状态并写入歌词缓存，不影响正在播放的曲目。 */
private fun FollowAppState.fetchImportLyrics(track: Track, subtitleFromResolve: String? = null) {
    importLyricToken += 1
    val token = importLyricToken
    importLyricJob?.cancel()
    importSession = importSession.copy(lyricLoading = true, lyricFailure = null, lyricSource = null)
    val subtitle = subtitleFromResolve ?: subtitleUrls[track.id]

    importLyricJob = scope.launch {
        lyricsRepository.autoMatch(track, subtitle)
            .onSuccess { document ->
                if (token != importLyricToken) return@onSuccess
                lyricFailedTrackIds.remove(track.id)
                importSession = importSession.copy(
                    lyricLoading = false,
                    lyricFailure = null,
                    lyricSource = document.sourceLabel.ifBlank { "本地歌词" },
                )
            }
            .onFailure { error ->
                if (token != importLyricToken) return@onFailure
                lyricFailedTrackIds += track.id
                AppLog.warn("lyrics", "取词失败：${track.title} / ${error.message}")
                importSession = importSession.copy(
                    lyricLoading = false,
                    lyricSource = null,
                    lyricFailure = error.message?.takeIf { it.isNotBlank() } ?: "没有取到歌词",
                )
            }
    }
}

fun FollowAppState.importFromClipboard(clipText: String?) {
    val text = clipText?.takeIf { BilibiliLinks.looksPlayable(it) }
    if (text == null) {
        importState = ImportState.Failure("剪贴板里没有可解析的哔哩哔哩链接")
        return
    }
    input = text
    submitInput(text)
}

// 本地音频直接使用持久化 URI 播放
// agents see: .agents/memories/codes/platform-LocalAudio.md#本地音频导入与播放
/** 打开系统文件选择器选择本地音频；获得 URI 后逐个读取标签并写入曲库。 */
fun FollowAppState.chooseLocalAudioFiles() {
    if (localImportBusy) return
    pickLocalAudioFiles { uris ->
        if (uris.isNotEmpty()) importLocalSongs(uris)
    }
}

/**
 * 导入一批本地音频：读取标签与内嵌封面，跳过已在曲库的曲目，
 * 能匹配分享歌单占位时替换占位；完成后在后台依次预取歌词。
 */
private fun FollowAppState.importLocalSongs(uris: List<String>) {
    if (localImportBusy) return
    localImportBusy = true
    AppLog.info("import", "导入本地音频：${uris.size} 个文件")

    scope.launch {
        var added = 0
        var skipped = 0
        var failed = 0
        val imported = mutableListOf<Track>()

        try {
            for (uri in uris.distinct()) {
                val id = localTrackId(uri)
                if (library.tracks.any { it.id == id || it.localAudioUri == uri }) {
                    skipped++
                    continue
                }
                val metadata = runCatching { readLocalAudioMetadata(uri, id) }.getOrNull()
                if (metadata == null) {
                    failed++
                    AppLog.warn("import", "本地音频解析失败：$uri")
                    continue
                }

                val base = Track(
                    id = id,
                    bvid = null,
                    pageUrl = "",
                    localAudioUri = uri,
                    title = metadata.title.trim().ifBlank { "本地音频" },
                    artist = metadata.artist.trim(),
                    album = metadata.album.trim(),
                    coverUrl = metadata.coverUrl,
                    durationMs = metadata.durationMs,
                    addedAtMs = nowMs(),
                    metadataSource = "本地文件",
                ).withParsedArtists()

                val claimed = findPlaceholderToClaim(library.tracks, base.title, base.artist)
                if (claimed != null) {
                    library = library.copy(
                        tracks = library.tracks.filterNot { it.id == claimed.id } + base,
                        playlists = replacePlaylistTrackId(
                            library.playlists,
                            fromId = claimed.id,
                            toId = base.id,
                        ),
                    )
                } else {
                    library = library.copy(tracks = library.tracks + base)
                }
                added++
                imported += base
                AppLog.info("import", "本地歌曲解析成功：${base.title}")
            }
        } finally {
            localImportBusy = false
        }

        if (added > 0) persistLibrary()
        if (added > 0) {
            val parts = buildList {
                add("已导入 $added 首本地歌曲")
                if (skipped > 0) add("跳过 $skipped 首已存在")
                if (failed > 0) add("$failed 首解析失败")
            }
            notify(parts.joinToString("，"))
        } else {
            notify(
                when {
                    skipped > 0 && failed == 0 -> "本地歌曲已在曲库中"
                    failed > 0 -> "未能解析本地音频，请确认是有效的音频文件"
                    else -> "没有可导入的本地音频"
                },
            )
        }

        if (imported.isNotEmpty()) prefetchLocalLyrics(imported)
    }
}

/** 依次为刚导入的本地歌曲匹配歌词并写入缓存，不阻塞导入结果的提示。 */
private fun FollowAppState.prefetchLocalLyrics(tracks: List<Track>) {
    scope.launch {
        for (track in tracks) {
            if (lyricsRepository.cached(track) != null) {
                enrichMusicMetadata(track.id)
                continue
            }
            lyricsRepository.autoMatch(track, null)
                .onSuccess { lyricFailedTrackIds.remove(track.id) }
                .onFailure { error ->
                    lyricFailedTrackIds += track.id
                    AppLog.warn("lyrics", "本地歌曲取词失败：${track.title} / ${error.message}")
                }
            enrichMusicMetadata(track.id)
            delay(LOCAL_LYRIC_INTERVAL_MS)
        }
    }
}

// 取词失败后修改元数据会自动重搜歌词
// agents see: .agents/memories/codes/ui-ImportMusicSheet.md#元数据变更后自动重搜歌词
/** 曲目元数据被手动修改或匹配后，若之前获取歌词失败则用新信息重新搜索。 */
internal fun FollowAppState.onTrackMetadataChanged(updated: Track) {
    if (updated.id !in lyricFailedTrackIds) return
    when {
        lyricsTrackId == updated.id && lyricState is LyricLoadState.Failure ->
            loadLyrics(updated, subtitleUrls[updated.id])

        importSession.visible && importSession.trackId == updated.id ->
            fetchImportLyrics(updated)

        else -> prefetchLyrics(updated)
    }
}

/** 曲目不是当前播放项且不在导入面板中时，重新搜索一次歌词并写入缓存，不修改当前歌词显示。 */
private fun FollowAppState.prefetchLyrics(track: Track) {
    scope.launch {
        lyricsRepository.autoMatch(track, subtitleUrls[track.id])
            .onSuccess { lyricFailedTrackIds.remove(track.id) }
            .onFailure { error ->
                AppLog.warn("lyrics", "按新元数据重搜失败：${track.title} / ${error.message}")
            }
    }
}

fun FollowAppState.clearError() {
    if (importState is ImportState.Failure) importState = ImportState.Idle
}

/** 本地导入后依次预取歌词的间隔，避免批量导入时请求过密。 */
internal const val LOCAL_LYRIC_INTERVAL_MS = 300L
