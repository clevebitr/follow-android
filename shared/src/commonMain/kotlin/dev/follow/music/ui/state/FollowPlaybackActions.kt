package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.BilibiliLinks
import dev.follow.music.core.LibrarySort
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.findPlaceholderToClaim
import dev.follow.music.core.localTrackId
import dev.follow.music.core.playableOnly
import dev.follow.music.core.replacePlaylistTrackId
import dev.follow.music.core.resumePointMs
import dev.follow.music.core.withParsedArtists
import dev.follow.music.net.BilibiliApi
import dev.follow.music.platform.deleteLocalCover
import dev.follow.music.platform.pickLocalAudioFiles
import dev.follow.music.platform.readLocalAudioMetadata
import dev.follow.music.player.Playback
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
            if (lyricsRepository.cached(track) != null) continue
            lyricsRepository.autoMatch(track, null)
                .onSuccess { lyricFailedTrackIds.remove(track.id) }
                .onFailure { error ->
                    lyricFailedTrackIds += track.id
                    AppLog.warn("lyrics", "本地歌曲取词失败：${track.title} / ${error.message}")
                }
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
    val requestToken = ++playRequestToken
    pendingTrackId = track.id.takeIf { it != playback.value.trackId }
    // 切换到缓存曲目或本地曲目时不会进入 Loading，需要先清除之前解析的加载状态。
    if (!importSession.loading && importState is ImportState.Loading) importState = ImportState.Idle
    navigateTo(Screen.Player)
    // 没有显式上下文（用户只点击单首曲目）时，以该曲目开头随机生成队列，
    // 避免队列只有一首歌或总是按曲库顺序播放。
    playContext = context ?: shuffledQueueAround(track.id)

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

    importState = ImportState.Loading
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
private fun FollowAppState.shuffledQueueAround(trackId: String): List<String> {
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

fun FollowAppState.navigateTo(target: Screen) {
    // 曲库为空时播放页没有可播放内容；有曲目就允许进入，
    // 因为刚提交导入时播放快照尚未更新。
    if (target is Screen.Player && tracksWithSource().isEmpty()) return
    screen = target
}

/** 切换曲库分区内的页面，由顶部选项点击和左右滑动触发。 */
fun FollowAppState.selectLibraryPage(page: LibraryPage) {
    libraryPage = page
}

/**
 * 曲库的列表或网格显示模式。
 *
 * 保存在曲库数据中而非界面状态：进出播放页会重建整个分区，
 * 使用 `rememberSaveable` 时子树被移除后无法恢复。
 */
val FollowAppState.libraryGrid: Boolean get() = library.libraryGrid

fun FollowAppState.toggleLibraryGrid() {
    library = library.copy(libraryGrid = !library.libraryGrid)
    persistLibrary()
}

/** 曲库的排序方式，随曲库一起保存到文件。 */
val FollowAppState.librarySort: LibrarySort get() = library.librarySort

fun FollowAppState.selectLibrarySort(sort: LibrarySort) {
    if (library.librarySort == sort) return
    library = library.copy(librarySort = sort)
    persistLibrary()
}

/** 返回上一级，返回 false 表示交由系统处理。 */
fun FollowAppState.back(): Boolean {
    if (artistPicker.visible) {
        dismissArtistPicker()
        return true
    }
    if (popDetail()) return true

    return when (screen) {
        is Screen.Player -> {
            screen = lastTab
            true
        }

        // 悬浮歌词样式是设置的下级页面。
        is Screen.FloatingLyrics -> {
            screen = Screen.Settings
            true
        }

        // 歌单详情是曲库的下级页面，返回时回到曲库并停在歌单页。
        is Screen.PlaylistDetail -> {
            screen = Screen.Library
            libraryPage = LibraryPage.Playlists
            true
        }

        else -> false
    }
}
