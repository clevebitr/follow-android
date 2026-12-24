package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.formatBytes
import dev.follow.music.data.LibraryState
import dev.follow.music.data.LogSettings
import dev.follow.music.data.LogSettingsStore
import dev.follow.music.player.Playback
import dev.follow.music.platform.StorageAdmin
import dev.follow.music.platform.clearLocalCovers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
fun FollowAppState.refreshStorage() {
    scope.launch {
        // 目录遍历可能耗时较长，放到后台计算后再更新界面。
        val usages = withContext(Dispatchers.Default) { StorageAdmin.usage() }
        storage = storage.copy(
            usages = usages,
            rootPath = StorageAdmin.rootPath(),
            logPath = StorageAdmin.logPath(),
        )
    }
}

fun FollowAppState.clearMediaCaches() {
    scope.launch {
        val freed = withContext(Dispatchers.Default) { StorageAdmin.clearMediaCaches() }
        // 磁盘上的目录缓存已删除，内存中的歌手资料缓存也一并清空，下次使用时重新请求。
        artistProfileCache.clear()
        artistProfile = ArtistProfileState()
        refreshStorage()
        storage = storage.copy(message = "已清理歌词、封面与音乐资料缓存，释放 ${formatBytes(freed)}")
        AppLog.info("storage", "清理媒体缓存，释放 $freed 字节")
    }
}

fun FollowAppState.clearImageCache() {
    scope.launch {
        val freed = withContext(Dispatchers.Default) { StorageAdmin.clearImageCache() }
        refreshStorage()
        storage = storage.copy(message = "已清理封面缓存，释放 ${formatBytes(freed)}")
    }
}

fun FollowAppState.clearLogs() {
    scope.launch {
        withContext(Dispatchers.Default) { StorageAdmin.clearLogs() }
        refreshStorage()
        storage = storage.copy(message = "日志已清空")
    }
}

fun FollowAppState.readLog(): String = AppLog.read()

/** 切换运行日志开关：立即更新内存开关并保存，关闭时保留已有日志。 */
fun FollowAppState.setLogEnabled(enabled: Boolean) {
    if (logEnabled == enabled) return
    logEnabled = enabled
    AppLog.setEnabled(enabled)
    LogSettingsStore.save(LogSettings(enabled = enabled))
}

fun FollowAppState.clearPlaybackProgress() {
    library = library.copy(
        tracks = library.tracks.map { it.copy(resumePositionMs = 0L) },
    )
    persistLibrary()
    storage = storage.copy(message = "已清空所有续播位置")
}

fun FollowAppState.clearLibrary() {
    pendingTrackId = null
    playRequestToken += 1
    lyricRequestToken += 1
    matchRequestToken += 1
    searchRequestToken += 1
    profileRequestToken += 1
    // 取消正在进行的导入、批量与歌单补全任务，避免结果在清空后写回。
    importToken += 1
    importLyricToken += 1
    importJob?.cancel()
    importJob = null
    importLyricJob?.cancel()
    importLyricJob = null
    playlistMetadataJob?.cancel()
    playlistMetadataJob = null
    playlistMetadataBusy = null
    batchJob?.cancel()
    batchJob = null
    batch = BatchState()
    if (!importSession.loading && importState is ImportState.Loading) {
        importState = ImportState.Idle
    }
    library = LibraryState()
    resolved.clear()
    subtitleUrls.clear()
    prepared.clear()
    metadataFetching.clear()
    playContext = emptyList()
    queueSourceOrder = emptyList()
    queueGeneratedIds = emptySet()
    hiddenFromQueue = emptySet()
    queuePrefetchToken += 1
    lyrics = null
    lyricsTrackId = null
    lyricState = LyricLoadState.Idle
    detailToken += 1
    detailStack = emptyList()
    artistDetail = ArtistDetailState()
    albumDetail = AlbumDetailState()
    artistPicker = ArtistPickerState()
    lyricFailedTrackIds.clear()
    clearLocalCovers()
    Playback.controller.stop()
    // 清空操作需要立即生效：先同步写入文件；若后台正在写旧快照，则排队在其后覆盖，
    // 避免旧数据写回。
    persistLibraryNow()
    refreshStats()
    storage = storage.copy(message = "曲库与歌单已清空")
}
