package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.Playlist
import dev.follow.music.core.SharedPlaylistTrack
import dev.follow.music.core.Track
import dev.follow.music.core.decodeSharedPlaylistFile
import dev.follow.music.core.encodeSharedPlaylistFile
import dev.follow.music.core.findLibraryMatchFor
import dev.follow.music.core.importedSharedPlaylistOf
import dev.follow.music.core.playableOnly
import dev.follow.music.core.replacePlaylistTrackId
import dev.follow.music.core.sharedPlaylistFileOf
import dev.follow.music.core.withParsedArtists
import dev.follow.music.platform.pickSharedPlaylistFile
import dev.follow.music.platform.shareSharedPlaylistFile
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

fun FollowAppState.playlists(): List<Playlist> = library.playlists

fun FollowAppState.playlistById(id: String?): Playlist? = library.playlists.firstOrNull { it.id == id }

fun FollowAppState.playlistTracks(playlist: Playlist): List<Track> =
    playlist.trackIds.mapNotNull { id -> trackById(id) }

fun FollowAppState.openPlaylistEditor(playlist: Playlist? = null) {
    playlistDialog = PlaylistDialogState(
        visible = true,
        playlistId = playlist?.id,
        name = playlist?.name.orEmpty(),
        description = playlist?.description.orEmpty(),
    )
}

/** 从「加入歌单」面板新建歌单，创建后自动加入该曲目。 */
fun FollowAppState.openPlaylistEditorFromPicker(trackId: String) {
    playlistDialog = PlaylistDialogState(
        visible = true,
        pendingTrackId = trackId,
        name = "",
    )
}

fun FollowAppState.openPlaylistPicker(track: Track) {
    playlistDialog = PlaylistDialogState(visible = true, pickerTrackId = track.id)
}

fun FollowAppState.updatePlaylistName(value: String) {
    playlistDialog = playlistDialog.copy(name = value)
}

fun FollowAppState.updatePlaylistDescription(value: String) {
    playlistDialog = playlistDialog.copy(description = value)
}

fun FollowAppState.closePlaylistDialog() {
    playlistDialog = PlaylistDialogState()
}

fun FollowAppState.savePlaylistName() {
    val name = playlistDialog.name.trim()
    if (name.isEmpty()) {
        playlistDialog = playlistDialog.copy(message = "歌单名不能为空")
        return
    }

    val editingId = playlistDialog.playlistId
    if (editingId == null) {
        val pending = playlistDialog.pendingTrackId
        val playlist = Playlist(
            id = "pl-${nowMs()}",
            name = name,
            trackIds = listOfNotNull(pending),
            createdAtMs = nowMs(),
        )
        library = library.copy(playlists = library.playlists + playlist)
    } else {
        library = library.copy(
            playlists = library.playlists.map {
                if (it.id == editingId) {
                    it.copy(name = name, description = playlistDialog.description.trim())
                } else {
                    it
                }
            },
        )
    }

    persistLibrary()
    playlistDialog = PlaylistDialogState()
}

/** 设置歌单封面；传入 null 表示改回自动，即使用第一首带封面的曲目。 */
fun FollowAppState.setPlaylistCover(playlistId: String, coverUrl: String?) {
    val playlist = playlistById(playlistId) ?: return
    if (playlist.coverUrl == coverUrl) return

    library = library.copy(
        playlists = library.playlists.map {
            if (it.id == playlistId) it.copy(coverUrl = coverUrl) else it
        },
    )
    persistLibrary()
    notify(if (coverUrl == null) "已改回自动封面" else "已更换歌单封面")
}

fun FollowAppState.deletePlaylist(playlist: Playlist) {
    library = library.copy(playlists = library.playlists.filterNot { it.id == playlist.id })
    pruneUnusedPlaceholders()
    persistLibrary()
    if (screen == Screen.PlaylistDetail(playlist.id)) {
        screen = Screen.Library
        libraryPage = LibraryPage.Playlists
    }
}

fun FollowAppState.addTrackToPlaylist(playlistId: String, trackId: String) {
    library = library.copy(
        playlists = library.playlists.map { playlist ->
            if (playlist.id != playlistId || playlist.contains(trackId)) {
                playlist
            } else {
                playlist.copy(trackIds = playlist.trackIds + trackId)
            }
        },
    )
    persistLibrary()
    playlistDialog = PlaylistDialogState()
}

fun FollowAppState.removeTrackFromPlaylist(playlistId: String, trackId: String) {
    library = library.copy(
        playlists = library.playlists.map { playlist ->
            if (playlist.id != playlistId) playlist
            else playlist.copy(trackIds = playlist.trackIds.filterNot { it == trackId })
        },
    )
    pruneUnusedPlaceholders()
    persistLibrary()
}

    // ---------------------------------------------------------------- 歌单分享

/** 曲库中带音频源的曲目；占位曲目只出现在所属歌单中，不计入曲库。 */
fun FollowAppState.tracksWithSource(): List<Track> = library.tracks.playableOnly()

/** 打开导出选择面板，默认选中全部歌单，用户可取消不需要的。 */
fun FollowAppState.openPlaylistExport() {
    if (library.playlists.isEmpty()) {
        notify("还没有歌单可导出")
        return
    }
    playlistExport = PlaylistExportState(
        visible = true,
        selectedIds = library.playlists.map { it.id }.toSet(),
    )
}

fun FollowAppState.togglePlaylistExport(playlistId: String) {
    val selected = playlistExport.selectedIds
    playlistExport = playlistExport.copy(
        selectedIds = if (playlistId in selected) selected - playlistId else selected + playlistId,
    )
}

fun FollowAppState.closePlaylistExport() {
    playlistExport = PlaylistExportState()
}

/** 把选中的歌单写入分享文件，并交给系统分享面板。 */
fun FollowAppState.confirmPlaylistExport() {
    val selected = library.playlists.filter { it.id in playlistExport.selectedIds }
    if (selected.isEmpty()) {
        notify("先勾选要导出的歌单")
        return
    }

    val content = encodeSharedPlaylistFile(
        sharedPlaylistFileOf(selected, library.tracks.associateBy { it.id }),
    )
    val ok = shareSharedPlaylistFile("follow-playlists-${nowMs()}.json", content)
    playlistExport = PlaylistExportState()

    if (ok) {
        AppLog.info("playlist", "导出歌单：${selected.size} 张")
        notify("已准备分享：${selected.size} 张歌单")
    } else {
        AppLog.warn("playlist", "唤起分享面板失败")
        notify("唤不起分享面板")
    }
}

/** 从系统文件选择器读取分享文件并导入，用户取消时不提示。 */
fun FollowAppState.pickSharedPlaylist() {
    pickSharedPlaylistFile { text ->
        if (text != null) importSharedPlaylist(text)
    }
}

/** 解析分享文件内容，为每张歌单创建只含标题、作者与专辑、待补全元数据的歌单。 */
fun FollowAppState.importSharedPlaylist(text: String) {
    val file = decodeSharedPlaylistFile(text)
    if (file == null) {
        notify("这个文件不是有效的歌单分享")
        return
    }

    val stamp = nowMs()
    val imported = file.playlists
        .mapIndexed { index, shared ->
            importedSharedPlaylistOf(shared, idPrefix = "pl-$stamp-$index", createdAtMs = stamp)
        }
        .filterNotNull()
    if (imported.isEmpty()) {
        notify("分享文件里没有可导入的曲目")
        return
    }

    library = library.copy(
        tracks = library.tracks + imported.flatMap { it.placeholders },
        playlists = library.playlists + imported.map { it.playlist },
    )
    persistLibrary()

    AppLog.info("playlist", "导入分享歌单：${imported.size} 张")
    // 导入后直接进入新歌单详情：从文件「打开方式」进入时用户不在歌单页，可直接查看。
    val single = imported.singleOrNull()
    if (single != null) {
        navigateTo(Screen.PlaylistDetail(single.playlist.id))
        notify("已导入《${single.playlist.name}》：${single.playlist.trackIds.size} 首，先获取元数据")
    } else {
        libraryPage = LibraryPage.Playlists
        navigateTo(Screen.Library)
        notify("已导入 ${imported.size} 张歌单，先获取元数据")
    }
}

/**
 * 获取待补全歌单的元数据。
 *
 * 先按标题与作者匹配本机曲库：已有音频源的曲目替换占位并删除占位条目；
 * 未匹配的联网查询一次元数据（专辑与封面），仍查不到则保留占位，等待用户准备音频后替换。
 * 逐首串行并保留间隔，与批量任务相同，避免请求过密。
 */
fun FollowAppState.resolvePlaylistMetadata(playlistId: String) {
    if (playlistMetadataBusy != null) return
    val playlist = playlistById(playlistId) ?: return
    if (!playlist.pendingMetadata) return

    val placeholders = playlistTracks(playlist).filter { it.pendingSource }
    playlistMetadataBusy = playlistId
    AppLog.info("playlist", "获取歌单元数据：${playlist.name}，占位 ${placeholders.size} 首")

    playlistMetadataJob = scope.launch {
        var matched = 0
        var enriched = 0
        val pacer = BatchPacer(baseMs = METADATA_BATCH_INTERVAL_MS)

        try {
            for (placeholder in placeholders) {
                ensureActive()

                val local = findLibraryMatchFor(
                    SharedPlaylistTrack(placeholder.title, placeholder.artist, placeholder.album),
                    library.tracks,
                )
                if (local != null) {
                    library = library.copy(
                        tracks = library.tracks.filterNot { it.id == placeholder.id },
                        playlists = replacePlaylistTrackId(library.playlists, placeholder.id, local.id),
                    )
                    matched++
                    continue
                }

                val term = "${placeholder.artists.firstOrNull().orEmpty()} ${placeholder.title}".trim()
                val outcome = runCatching { lyricsRepository.search(term) }
                pacer.record(success = outcome.isSuccess, reason = outcome.exceptionOrNull()?.message)
                val candidates = outcome.getOrDefault(emptyList())
                val best = pickMetadataCandidate(candidates, placeholder)
                if (best != null) {
                    val cover = runCatching { lyricsRepository.coverFor(best) }.getOrNull()
                    replaceTrack(
                        placeholder.copy(
                            title = best.title.ifBlank { placeholder.title },
                            artist = best.artist.ifBlank { placeholder.artist },
                            album = best.album.ifBlank { placeholder.album },
                            coverUrl = cover ?: placeholder.coverUrl,
                            metadataSource = best.provider,
                        ).withParsedArtists(),
                        persist = false,
                    )
                    enriched++
                }
                if (pacer.shouldAbort) {
                    val reason = pacer.failureReason ?: "连续失败"
                    AppLog.warn("playlist", "获取歌单元数据中止：$reason")
                    notify("获取元数据已中止：$reason")
                    break
                }
                pacer.pause()
            }

            library = library.copy(
                playlists = library.playlists.map { item ->
                    if (item.id == playlistId) item.copy(pendingMetadata = false) else item
                },
            )

            val waiting = placeholders.size - matched
            AppLog.info("playlist", "元数据获取结束：匹配 $matched，补全 $enriched，待补音频源 $waiting")
            notify("元数据获取完成：已有音频源 $matched 首，待补音频源 $waiting 首")
        } finally {
            // 无论成功、失败还是被取消，都要重置忙碌标记并保存已完成的修改。
            playlistMetadataBusy = null
            playlistMetadataJob = null
            persistLibrary()
        }
    }
}

/** 清除不再被任何歌单引用的占位曲目，避免删除歌单后这些曲目仍留在曲库文件中。 */
private fun FollowAppState.pruneUnusedPlaceholders() {
    val referenced = library.playlists.flatMap { it.trackIds }.toSet()
    val kept = library.tracks.filterNot { it.pendingSource && it.id !in referenced }
    if (kept.size != library.tracks.size) library = library.copy(tracks = kept)
}
