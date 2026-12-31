package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.MusicRhythm
import dev.follow.music.core.normalized
import dev.follow.music.data.AppearanceStore
import dev.follow.music.data.AudioProcessingRuntime
import dev.follow.music.data.AudioSettingsStore
import dev.follow.music.data.FloatingLyricsStore
import dev.follow.music.data.LocalBackupPayload
import dev.follow.music.data.LogSettings
import dev.follow.music.data.LogSettingsStore
import dev.follow.music.data.OnboardingState
import dev.follow.music.data.OnboardingStore
import dev.follow.music.data.QueueSettings
import dev.follow.music.data.QueueStore
import dev.follow.music.data.StatsLayoutStore
import dev.follow.music.data.WebDavConfig
import dev.follow.music.data.WebDavStore
import dev.follow.music.data.decodeLocalBackup
import dev.follow.music.data.encodeLocalBackup
import dev.follow.music.platform.BackupArchive
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.platform.pickBackupRestoreFile
import dev.follow.music.platform.pickBackupSaveFile
import dev.follow.music.platform.readBackupFromDocument
import dev.follow.music.platform.writeBackupToDocument
import dev.follow.music.player.Playback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private const val BACKUP_TAG = "backup"

/**
 * 生成当前用户数据与设置的压缩包，并打开系统保存位置选择器。
 *
 * 打包在后台完成；期间保持忙碌状态，避免重复发起。保存位置返回后写入所选 URI，
 * 用户取消或写入失败都会结束忙碌状态并提示。
 */
fun FollowAppState.createLocalBackup() {
    if (backup.busy || backup.pendingRestore != null) return
    val createdAt = nowMs()
    backup = backup.copy(action = BackupAction.Exporting)

    scope.launch {
        val outcome = withContext(Dispatchers.Default) {
            runCatching {
                val payload = LocalBackupPayload(
                    createdAtMs = createdAt,
                    library = library.copy(currentTrackId = playback.value.trackId),
                    appearance = appearance,
                    audioSettings = audioSettings,
                    floatingLyrics = floatingLyrics,
                    queueMode = queueMode,
                    statsLayout = statsLayout.normalized(),
                    onboardingCompleted = onboardingCompleted,
                    logEnabled = logEnabled,
                    webDav = sync.config.copy(password = ""),
                )
                val covers = BackupArchive.readLocalCovers()
                encodeLocalBackup(payload, covers) ?: error("压缩备份失败")
            }
        }
        val bytes = outcome.getOrElse { error ->
            backup = backup.copy(action = BackupAction.Idle)
            AppLog.error(BACKUP_TAG, "生成本地备份失败", error)
            notify("生成备份失败：${error.message ?: "未知原因"}")
            return@launch
        }

        val fileName = backupFileName(createdAt)
        pickBackupSaveFile(fileName) { uri ->
            if (uri == null) {
                backup = backup.copy(action = BackupAction.Idle)
                return@pickBackupSaveFile
            }
            scope.launch {
                val saved = withContext(Dispatchers.IO) { writeBackupToDocument(uri, bytes) }
                backup = backup.copy(action = BackupAction.Idle)
                if (saved) {
                    AppLog.info(BACKUP_TAG, "本地备份已保存：$fileName")
                    notify("备份已保存")
                } else {
                    AppLog.warn(BACKUP_TAG, "保存本地备份失败")
                    notify("保存备份失败，请换一个位置重试")
                }
            }
        }
    }
}

/**
 * 打开系统文件选择器选择备份压缩包，解析完成后保存在状态中等待确认。
 *
 * 读取与解析在 IO 线程执行；损坏、非本应用备份或高于当前支持的版本都会被拒绝。
 */
fun FollowAppState.pickLocalBackupRestore() {
    if (backup.busy) return
    if (sync.busy) {
        notify("同步进行中，稍后再恢复")
        return
    }
    pickBackupRestoreFile { uri ->
        if (uri == null) return@pickBackupRestoreFile
        backup = backup.copy(action = BackupAction.Restoring)
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = readBackupFromDocument(uri) ?: error("读取备份文件失败或文件过大")
                    decodeLocalBackup(bytes)
                }
            }
            outcome
                .onSuccess { contents ->
                    val payload = contents.payload
                    backup = backup.copy(
                        action = BackupAction.Idle,
                        pendingRestore = PendingBackupRestore(
                            createdAtMs = payload.createdAtMs,
                            trackCount = payload.library.tracks.size,
                            playlistCount = payload.library.playlists.size,
                            coverCount = contents.covers.size,
                            payload = payload,
                            covers = contents.covers,
                        ),
                    )
                }
                .onFailure { error ->
                    backup = backup.copy(action = BackupAction.Idle)
                    AppLog.warn(BACKUP_TAG, "读取本地备份失败：${error.message}")
                    notify("读取备份失败：${error.message ?: "未知原因"}")
                }
        }
    }
}

/** 取消等待确认的恢复请求并释放解析出的备份内容。 */
fun FollowAppState.cancelPendingBackupRestore() {
    if (backup.action != BackupAction.Idle) return
    backup = backup.copy(pendingRestore = null)
}

/**
 * 确认用已解析的备份覆盖当前本机数据与设置。
 *
 * 应用期间保持忙碌状态并关闭确认面板；完成后重新压缩统计并刷新存储占用。
 */
fun FollowAppState.confirmPendingBackupRestore() {
    val pending = backup.pendingRestore ?: return
    if (backup.busy) return
    if (sync.busy) {
        notify("同步进行中，稍后再恢复")
        return
    }
    backup = backup.copy(action = BackupAction.Restoring, pendingRestore = null)
    scope.launch {
        val outcome = runCatching { applyLocalBackup(pending) }
        backup = backup.copy(action = BackupAction.Idle)
        outcome
            .onSuccess {
                AppLog.info(
                    BACKUP_TAG,
                    "已从本地备份恢复：曲目 ${pending.trackCount}，歌单 ${pending.playlistCount}",
                )
                notify("已从备份恢复")
            }
            .onFailure { error ->
                AppLog.error(BACKUP_TAG, "恢复本地备份失败", error)
                notify("恢复失败：${error.message ?: "未知原因"}")
            }
    }
}

// 恢复须作废旧曲库写入并停播，不能直接替换数据库文件
// agents see: .agents/memories/codes/data-LocalBackup.md#覆盖恢复须作废旧写入
/** 恢复备份的完整流程；调用发生在主线程，文件与数据库操作切到后台。 */
private suspend fun FollowAppState.applyLocalBackup(pending: PendingBackupRestore) {
    val payload = pending.payload
    val restoredConfig = restoredWebDavConfig(payload.webDav)
    val restoredTracks = payload.library.tracks.map { track ->
        val cover = track.coverUrl
        if (cover != null && cover.startsWith("file:")) {
            val fileName = cover.substringAfterLast('/')
            if (fileName in pending.covers) {
                track.copy(coverUrl = BackupArchive.localCoverUrl(fileName))
            } else {
                track.copy(coverUrl = null)
            }
        } else {
            track
        }
    }

    resetTransientStateForRestore()
    replaceLibraryFromBackup(payload.library.copy(tracks = restoredTracks), pending.covers)

    withContext(Dispatchers.Default) {
        AppearanceStore.save(payload.appearance)
        AudioSettingsStore.save(payload.audioSettings)
        FloatingLyricsStore.save(payload.floatingLyrics)
        QueueStore.save(QueueSettings(payload.queueMode))
        StatsLayoutStore.save(payload.statsLayout.normalized())
        OnboardingStore.save(OnboardingState(completed = payload.onboardingCompleted))
        LogSettingsStore.save(LogSettings(enabled = payload.logEnabled))
        WebDavStore.save(restoredConfig)
    }

    appearance = payload.appearance
    audioSettings = payload.audioSettings
    AudioProcessingRuntime.update(audioSettings)
    floatingLyrics = payload.floatingLyrics
    queueMode = payload.queueMode
    statsLayout = payload.statsLayout.normalized()
    onboardingCompleted = payload.onboardingCompleted
    logEnabled = payload.logEnabled
    AppLog.setEnabled(logEnabled)
    sync = SyncState(config = restoredConfig)
    syncFloatingLyricsAfterRestore()
    MusicRhythm.setAnalysisEnabled(appearance.rhythmAnalysisEnabled)
    refreshStorage()
}

/** 备份不含密码；恢复目标与原配置指向同一服务器与用户名时沿用本机现有密码。 */
private fun FollowAppState.restoredWebDavConfig(backup: WebDavConfig): WebDavConfig {
    val current = sync.config
    val sameTarget = current.normalizedUrl == backup.normalizedUrl && current.userName == backup.userName
    return backup.copy(password = if (sameTarget) current.password else "")
}

/** 停止旧播放与后台任务并清空会话状态，避免旧曲目写回恢复后的曲库。 */
private fun FollowAppState.resetTransientStateForRestore() {
    pendingTrackId = null
    playRequestToken += 1
    lyricRequestToken += 1
    matchRequestToken += 1
    searchRequestToken += 1
    profileRequestToken += 1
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
    localImportBusy = false
    importSession = ImportSessionState()
    importState = ImportState.Idle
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
    edit = TrackEditState()
    match = MatchState()
    search = LyricSearchState()
    offsetPanel = OffsetPanelState()
    playlistDialog = PlaylistDialogState()
    playlistExport = PlaylistExportState()
    queuePanel = QueuePanel.Hidden
    queueShuffle = false
    trackedTrackId = null
    listenAccumMs = 0L
    activeRecordAtMs = null
    listeningPlaylistId = null
    lastPositionMs = 0L
    lastProgressFlushMs = 0L
    paused = false
    Playback.controller.stop()
    artistProfileCache.clear()
    artistProfile = ArtistProfileState()
}

/** 让浮层服务与恢复后的开关同步：关闭时停止，开启时拉起或刷新。 */
private fun FollowAppState.syncFloatingLyricsAfterRestore() {
    when {
        !floatingLyrics.enabled && FloatingLyricsHost.isRunning() -> FloatingLyricsHost.stop()
        floatingLyrics.enabled && !FloatingLyricsHost.isRunning() &&
            FloatingLyricsHost.overlayPermissionGranted() -> FloatingLyricsHost.start()
        else -> FloatingLyricsHost.refresh()
    }
}

/** 默认备份文件名按本地时间生成，例如 `follow-backup-20261220-1345.zip`。 */
private fun backupFileName(epochMs: Long): String {
    val moment = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault())
    fun two(value: Int): String = value.toString().padStart(2, '0')
    return "follow-backup-${moment.year}${two(moment.month.number)}${two(moment.day)}-" +
        "${two(moment.hour)}${two(moment.minute)}.zip"
}
