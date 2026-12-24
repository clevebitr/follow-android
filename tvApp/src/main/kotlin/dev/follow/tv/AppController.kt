package dev.follow.tv

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import dev.follow.tv.core.FollowDeviceInfo
import dev.follow.tv.core.LAN_PUSH_PROTOCOL_VERSION
import dev.follow.tv.core.LanPushPayload
import dev.follow.tv.core.LyricCandidate
import dev.follow.tv.core.TvLibrary
import dev.follow.tv.core.TvLyricDocument
import dev.follow.tv.core.TvMusicMetadata
import dev.follow.tv.core.TvPlaylist
import dev.follow.tv.core.TvSettings
import dev.follow.tv.core.TvTrack
import dev.follow.tv.core.applyLanPushToLibrary
import dev.follow.tv.core.nameMatches
import dev.follow.tv.core.normalizeMatchText
import dev.follow.tv.net.BilibiliClient
import dev.follow.tv.net.LyricsRepository
import dev.follow.tv.net.TrackMetadataRepository
import dev.follow.tv.playback.PlayerState
import dev.follow.tv.playback.TvPlayer
import dev.follow.tv.push.PushReceiver
import dev.follow.tv.push.PushStatus
import dev.follow.tv.storage.TvStorage
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** 等待用户确认的推送。 */
data class IncomingPush(
    val payload: LanPushPayload,
    val senderAddress: String,
)

/** 界面订阅控制器事件的回调集合，所有回调都在主线程触发。 */
interface AppListener {
    fun onLibraryChanged()
    fun onPushInboxChanged()
    fun onSettingsChanged()
    fun onPushStatusChanged(status: PushStatus)
    fun onPlaybackStateChanged(state: PlayerState)
    fun onPlaybackProgress(positionMs: Long, durationMs: Long)
    fun onLyricsChanged()
    fun onMetadataChanged(trackId: String)
    fun onToast(message: String)
}

/**
 * TV 端状态与业务入口。
 *
 * 曲库与设置保存在 [TvStorage]；推送接收、播放、歌词与元数据请求在后台线程执行，
 * 回调统一切回主线程交给界面刷新。
 */
class AppController(context: Context) {

    val storage = TvStorage(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newFixedThreadPool(3)

    var library: TvLibrary = storage.loadLibrary()
        private set
    var settings: TvSettings = storage.loadSettings()
        private set
    var pushStatus: PushStatus = PushStatus(deviceName = deviceInfo().name)
        private set

    var listener: AppListener? = null

    val lyricsRepository = LyricsRepository(storage)
    private val metadataRepository = TrackMetadataRepository(lyricsRepository)
    private val metadataFetching = ConcurrentHashMap<String, Long>()
    private var metadataRequestSeq = 0L
    val player = TvPlayer(context.applicationContext, storage, executor, mainHandler)

    var currentLyrics: TvLyricDocument? = null
        private set
    var lyricsLoading: Boolean = false
        private set

    private val inboxLock = Any()
    private val inbox = ArrayDeque<IncomingPush>()
    private var lyricsTrackId: String? = null
    @Volatile
    private var lyricsToken = 0L
    private val lyricsCacheLock = Any()
    private var foreground = false

    private val pushReceiver = PushReceiver(
        context = context.applicationContext,
        deviceInfo = { deviceInfo() },
        onIncoming = { payload, remote -> enqueueIncoming(payload, remote) },
        onStatusChanged = { status ->
            mainHandler.post {
                pushStatus = status
                listener?.onPushStatusChanged(status)
            }
        },
    )

    init {
        player.listener = object : TvPlayer.Listener {
            override fun onStateChanged(state: PlayerState) {
                listener?.onPlaybackStateChanged(state)
            }

            override fun onProgress(positionMs: Long, durationMs: Long) {
                listener?.onPlaybackProgress(positionMs, durationMs)
            }

            override fun onTrackStarted(track: TvTrack) {
                ensureLyrics(track, force = false)
                ensureMusicMetadata(track)
            }

            override fun onTrackResolved(track: TvTrack) {
                enrichTrackMetadata(track)
            }

            override fun onMessage(message: String) {
                listener?.onToast(message)
            }
        }
    }

    fun deviceInfo(): FollowDeviceInfo = FollowDeviceInfo(
        id = settings.deviceId,
        name = Build.MODEL?.trim().orEmpty().ifEmpty { "Android TV" },
        platform = "Android TV",
        protocolVersion = LAN_PUSH_PROTOCOL_VERSION,
    )

    fun setForeground(value: Boolean) {
        if (foreground == value) return
        foreground = value
        pushReceiver.configure(foreground, settings.receiveEnabled)
    }

    fun setReceiveEnabled(enabled: Boolean) {
        if (settings.receiveEnabled == enabled) return
        settings = settings.copy(receiveEnabled = enabled)
        storage.saveSettings(settings)
        pushReceiver.configure(foreground, enabled)
        listener?.onSettingsChanged()
        listener?.onToast(if (enabled) "已开启局域网接收" else "已关闭局域网接收")
    }

    fun shutdown() {
        lyricsToken += 1
        pushReceiver.shutdown()
        player.release()
        executor.shutdownNow()
    }

    // ---------------------------------------------------------------- 推送接收

    private fun enqueueIncoming(payload: LanPushPayload, remoteAddress: String): Boolean {
        synchronized(inboxLock) {
            if (inbox.size >= MAX_PENDING_PUSHES) return false
            inbox.addLast(IncomingPush(payload, remoteAddress))
        }
        mainHandler.post {
            listener?.onPushInboxChanged()
            listener?.onToast("收到推送：${payload.senderName.ifBlank { remoteAddress }}")
        }
        return true
    }

    fun peekIncoming(): IncomingPush? = synchronized(inboxLock) { inbox.peekFirst() }

    fun acceptIncomingPush() {
        val incoming = synchronized(inboxLock) { inbox.pollFirst() } ?: return
        val now = System.currentTimeMillis()
        val result = applyLanPushToLibrary(
            payload = incoming.payload,
            existingTracks = library.tracks,
            existingPlaylists = library.playlists,
            nowMs = now,
            idSeed = "$now-${library.tracks.size}",
        )
        if (result.newTracks.isNotEmpty() || result.newPlaylists.isNotEmpty()) {
            library = library.copy(
                tracks = library.tracks + result.newTracks,
                playlists = library.playlists + result.newPlaylists,
            )
            storage.saveLibrary(library)
        }
        val playlist = result.newPlaylists.firstOrNull()
        val base = when {
            playlist != null -> "已接收歌单《${playlist.name}》：${playlist.trackIds.size} 首"
            result.newTracks.isNotEmpty() -> "已接收 ${result.newTracks.size} 首曲目"
            result.reusedExistingCount > 0 -> "曲目已在曲库中"
            else -> "推送里没有可导入的曲目"
        }
        val extras = buildList {
            if (playlist != null && result.reusedExistingCount > 0) add("复用曲库已有 ${result.reusedExistingCount} 首")
            if (result.pendingTrackCount > 0) add("${result.pendingTrackCount} 首缺少来源链接，已标为待补源")
        }
        val message = (listOf(base) + extras).joinToString("，")
        listener?.onLibraryChanged()
        listener?.onPushInboxChanged()
        listener?.onToast(message)
    }

    fun rejectIncomingPush() {
        val incoming = synchronized(inboxLock) { inbox.pollFirst() } ?: return
        listener?.onPushInboxChanged()
        listener?.onToast("已拒绝 ${incoming.payload.senderName.ifBlank { "局域网设备" }} 的推送")
    }

    // ---------------------------------------------------------------- 曲库与歌单

    fun trackById(id: String): TvTrack? = library.tracks.firstOrNull { it.id == id }

    fun playlistById(id: String): TvPlaylist? = library.playlists.firstOrNull { it.id == id }

    fun playableTracks(): List<TvTrack> = library.tracks.filterNot { it.pendingSource }

    fun playlistTracks(playlist: TvPlaylist): List<TvTrack> =
        playlist.trackIds.mapNotNull { id -> library.tracks.firstOrNull { it.id == id } }

    fun createPlaylist(name: String, initialTrackId: String? = null): TvPlaylist? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        val playlist = TvPlaylist(
            id = "pl-$now-${library.playlists.size}",
            name = trimmed,
            trackIds = listOfNotNull(initialTrackId),
            createdAtMs = now,
        )
        library = library.copy(playlists = library.playlists + playlist)
        storage.saveLibrary(library)
        listener?.onLibraryChanged()
        return playlist
    }

    fun renamePlaylist(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        library = library.copy(
            playlists = library.playlists.map { if (it.id == id) it.copy(name = trimmed) else it },
        )
        storage.saveLibrary(library)
        listener?.onLibraryChanged()
    }

    fun deletePlaylist(id: String) {
        library = library.copy(playlists = library.playlists.filterNot { it.id == id })
        storage.saveLibrary(library)
        listener?.onLibraryChanged()
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        library = library.copy(
            playlists = library.playlists.map { playlist ->
                if (playlist.id != playlistId || playlist.trackIds.contains(trackId)) playlist
                else playlist.copy(trackIds = playlist.trackIds + trackId)
            },
        )
        storage.saveLibrary(library)
        listener?.onLibraryChanged()
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        library = library.copy(
            playlists = library.playlists.map { playlist ->
                if (playlist.id != playlistId) playlist
                else playlist.copy(trackIds = playlist.trackIds.filterNot { it == trackId })
            },
        )
        storage.saveLibrary(library)
        listener?.onLibraryChanged()
    }

    fun deleteTrack(trackId: String) {
        library = library.copy(
            tracks = library.tracks.filterNot { it.id == trackId },
            playlists = library.playlists.map { it.copy(trackIds = it.trackIds.filterNot { id -> id == trackId }) },
        )
        storage.deleteLyrics(trackId)
        storage.saveLibrary(library)
        if (player.currentTrack()?.id == trackId) player.release()
        listener?.onLibraryChanged()
    }

    // ---------------------------------------------------------------- 链接导入

    fun importLink(rawInput: String, onDone: (Boolean, String) -> Unit) {
        val input = rawInput.trim()
        if (input.isEmpty()) {
            onDone(false, "请粘贴哔哩哔哩分享链接或 BV 号")
            return
        }
        executor.execute {
            val outcome = runCatching { BilibiliClient.resolve(input) }
            mainHandler.post {
                outcome.onSuccess { resolved ->
                    val resolvedTrack = resolved.track.copy(addedAtMs = System.currentTimeMillis())
                    val existing = library.tracks.firstOrNull { track ->
                        (!resolvedTrack.bvid.isNullOrBlank() && track.bvid == resolvedTrack.bvid) ||
                            (resolvedTrack.pageUrl.isNotBlank() && track.pageUrl == resolvedTrack.pageUrl)
                    }
                    if (existing != null) {
                        onDone(true, "已在曲库：${existing.title}")
                        return@post
                    }
                    val placeholder = findPlaceholder(library.tracks, resolvedTrack)
                    if (placeholder != null) {
                        library = library.copy(
                            tracks = library.tracks.filterNot { it.id == placeholder.id } + resolvedTrack,
                            playlists = library.playlists.map { playlist ->
                                playlist.copy(
                                    trackIds = playlist.trackIds
                                        .map { if (it == placeholder.id) resolvedTrack.id else it }
                                        .distinct(),
                                )
                            },
                        )
                    } else {
                        library = library.copy(tracks = library.tracks + resolvedTrack)
                    }
                    storage.saveLibrary(library)
                    listener?.onLibraryChanged()
                    onDone(true, "已导入：${resolvedTrack.title}")
                }.onFailure { error ->
                    onDone(false, error.message?.takeIf { it.isNotBlank() } ?: "解析失败")
                }
            }
        }
    }

    private fun findPlaceholder(tracks: List<TvTrack>, resolved: TvTrack): TvTrack? {
        val title = normalizeMatchText(resolved.title)
        if (title.isEmpty()) return null
        val artist = normalizeMatchText(resolved.artist)
        val pending = tracks.filter { it.pendingSource }
        return pending.firstOrNull { track ->
            normalizeMatchText(track.title) == title &&
                (artist.isEmpty() || track.artists.any { nameMatches(it, artist) })
        } ?: pending.firstOrNull { track ->
            val local = normalizeMatchText(track.title)
            local.isNotEmpty() && (local.contains(title) || title.contains(local))
        }
    }

    // ---------------------------------------------------------------- 元数据匹配

    fun searchMetadata(term: String, onDone: (List<LyricCandidate>) -> Unit) {
        val query = term.trim()
        if (query.isEmpty()) {
            onDone(emptyList())
            return
        }
        executor.execute {
            val results = runCatching { lyricsRepository.searchCandidates(query) }.getOrDefault(emptyList())
            mainHandler.post { onDone(results) }
        }
    }

    fun applyMetadata(trackId: String, candidate: LyricCandidate, onDone: (TvTrack?) -> Unit = {}) {
        val track = trackById(trackId) ?: return
        executor.execute {
            val cover = candidate.coverUrl.ifBlank { runCatching { lyricsRepository.coverFor(candidate) }.getOrNull() }
            mainHandler.post {
                val current = trackById(trackId) ?: return@post
                val updated = current.copy(
                    title = candidate.title.trim().ifBlank { current.title },
                    artist = candidate.artist.trim().ifBlank { current.artist },
                    album = candidate.album.trim().ifBlank { current.album },
                    coverUrl = cover?.takeIf { it.isNotBlank() } ?: current.coverUrl,
                    durationMs = candidate.durationMs.takeIf { it > 0L } ?: current.durationMs,
                    genres = emptyList(),
                    tags = emptyList(),
                    bpm = 0,
                    language = "",
                    musicMetadataFetched = false,
                )
                replaceTrack(updated)
                player.updateTrackMetadata(updated)
                storage.deleteLyrics(trackId)
                if (lyricsTrackId == trackId) {
                    lyricsTrackId = null
                    currentLyrics = null
                    listener?.onLyricsChanged()
                }
                if (player.currentTrack()?.id == trackId) ensureLyrics(updated, force = true)
                listener?.onLibraryChanged()
                ensureMusicMetadata(updated, force = true)
                onDone(updated)
            }
        }
    }

    private fun replaceTrack(updated: TvTrack) {
        library = library.copy(
            tracks = library.tracks.map { if (it.id == updated.id) updated else it },
        )
        storage.saveLibrary(library)
    }

    /** 在线解析成功后补齐曲库中缺失的封面、时长与专辑，不改动用户已有信息。 */
    private fun enrichTrackMetadata(resolved: TvTrack) {
        val existing = trackById(resolved.id) ?: return
        val updated = existing.copy(
            coverUrl = existing.coverUrl?.takeIf { it.isNotBlank() } ?: resolved.coverUrl,
            durationMs = existing.durationMs.takeIf { it > 0L } ?: resolved.durationMs,
            album = existing.album.ifBlank { resolved.album },
            artist = existing.artist.ifBlank { resolved.artist },
        )
        if (updated == existing) return
        replaceTrack(updated)
        player.updateTrackMetadata(updated)
    }

    // ---------------------------------------------------------------- 歌词

    fun ensureLyrics(track: TvTrack, force: Boolean) {
        if (!force && lyricsTrackId == track.id && (currentLyrics != null || lyricsLoading)) return
        lyricsToken += 1
        val token = lyricsToken
        lyricsTrackId = track.id
        lyricsLoading = true
        currentLyrics = null
        listener?.onLyricsChanged()
        executor.execute {
            val document = runCatching {
                lyricsRepository.autoMatch(track, writeCache = false)
            }.getOrNull()
            if (document != null) {
                synchronized(lyricsCacheLock) {
                    // 手动选词或新的匹配请求已开始时不写入旧结果，避免覆盖磁盘缓存。
                    if (token == lyricsToken) storage.writeLyrics(track.id, document)
                }
            }
            mainHandler.post {
                if (token != lyricsToken) return@post
                lyricsLoading = false
                currentLyrics = document
                val source = document?.sourceLabel?.takeIf { it.isNotBlank() }
                if (source != null && track.lyricSource != source) {
                    val latest = trackById(track.id)
                    if (latest != null) {
                        library = library.copy(
                            tracks = library.tracks.map { if (it.id == track.id) it.copy(lyricSource = source) else it },
                        )
                        storage.saveLibrary(library)
                    }
                }
                listener?.onLyricsChanged()
            }
        }
    }

    fun reloadLyrics() {
        val track = player.currentTrack() ?: return
        storage.deleteLyrics(track.id)
        ensureLyrics(track, force = true)
    }

    fun searchLyrics(term: String, onDone: (List<LyricCandidate>) -> Unit) {
        val query = term.trim()
        if (query.isEmpty()) {
            onDone(emptyList())
            return
        }
        executor.execute {
            val results = runCatching { lyricsRepository.searchCandidates(query) }.getOrDefault(emptyList())
            mainHandler.post { onDone(results) }
        }
    }

    /** 应用手动选中的歌词候选，写入缓存；该曲目正在播放时同步更新界面。 */
    fun applyLyricCandidate(trackId: String, candidate: LyricCandidate, onDone: (Boolean, String?) -> Unit) {
        lyricsToken += 1
        executor.execute {
            val document = runCatching { lyricsRepository.load(candidate) }.getOrNull()
            if (document == null || document.lines.isEmpty()) {
                mainHandler.post {
                    if (lyricsTrackId == trackId && lyricsLoading) {
                        lyricsLoading = false
                        listener?.onLyricsChanged()
                    }
                    onDone(false, "歌词加载失败，请换一首候选")
                }
                return@execute
            }
            val current = trackById(trackId)
            if (current == null) {
                mainHandler.post { onDone(false, "曲目已不存在") }
                return@execute
            }
            val source = document.sourceLabel.ifBlank {
                if (candidate.provider == "qq") "QQ 音乐" else "网易云"
            }
            synchronized(lyricsCacheLock) { storage.writeLyrics(trackId, document) }
            mainHandler.post {
                val latest = trackById(trackId) ?: return@post
                if (latest.lyricSource != source) {
                    val updated = latest.copy(lyricSource = source)
                    replaceTrack(updated)
                    player.updateTrackMetadata(updated)
                }
                if (player.currentTrack()?.id == trackId) {
                    lyricsTrackId = trackId
                    lyricsLoading = false
                    currentLyrics = document
                    listener?.onLyricsChanged()
                }
                onDone(true, null)
            }
        }
    }

    fun updateLyricOffset(trackId: String, offsetMs: Long) {
        val track = trackById(trackId) ?: return
        val clamped = offsetMs.coerceIn(-MAX_LYRIC_OFFSET_MS, MAX_LYRIC_OFFSET_MS)
        if (clamped == track.lyricOffsetMs) return
        val updated = track.copy(lyricOffsetMs = clamped)
        replaceTrack(updated)
        player.updateTrackMetadata(updated)
        if (player.currentTrack()?.id == trackId) listener?.onLyricsChanged()
    }

    fun adjustLyricOffset(trackId: String, deltaMs: Long) {
        val track = trackById(trackId) ?: return
        updateLyricOffset(trackId, track.lyricOffsetMs + deltaMs)
    }

    fun resetLyricOffset(trackId: String) {
        updateLyricOffset(trackId, 0L)
    }

    /** 手动刷新音乐标签，请求完成后通过 [AppListener.onMetadataChanged] 通知界面。 */
    fun fetchMusicMetadata(trackId: String, onDone: (String?) -> Unit = {}) {
        val track = trackById(trackId)
        if (track == null) {
            onDone("曲目已不存在")
            return
        }
        requestMusicMetadata(track, force = true, onDone = onDone)
    }

    private fun ensureMusicMetadata(track: TvTrack, force: Boolean = false) {
        val current = trackById(track.id) ?: return
        if (!force && current.musicMetadataFetched) return
        requestMusicMetadata(current, force = force) { }
    }

    private fun requestMusicMetadata(track: TvTrack, force: Boolean, onDone: (String?) -> Unit) {
        if (!force && track.musicMetadataFetched) {
            onDone(null)
            return
        }
        if (!force && metadataFetching.containsKey(track.id)) {
            onDone("正在获取音乐标签…")
            return
        }
        val generation = ++metadataRequestSeq
        metadataFetching[track.id] = generation
        executor.execute {
            val outcome = runCatching { metadataRepository.fetch(track) }
            val metadata = outcome.getOrNull()
            mainHandler.post {
                // 手动刷新或重新匹配元数据会开启新请求，旧请求的结果不能覆盖新曲目。
                if (metadataFetching[track.id] != generation) {
                    onDone("已被新的请求取代")
                    return@post
                }
                metadataFetching.remove(track.id)
                val latest = trackById(track.id)
                if (latest == null) {
                    onDone("曲目已不存在")
                    return@post
                }
                val updated = latest.copy(
                    genres = metadata?.genres?.takeIf { it.isNotEmpty() } ?: latest.genres,
                    tags = metadata?.tags?.takeIf { it.isNotEmpty() } ?: latest.tags,
                    bpm = metadata?.bpm?.takeIf { it > 0 } ?: latest.bpm,
                    language = metadata?.language?.takeIf { it.isNotBlank() } ?: latest.language,
                    musicMetadataFetched = true,
                )
                if (updated != latest) {
                    replaceTrack(updated)
                    player.updateTrackMetadata(updated)
                }
                listener?.onMetadataChanged(track.id)
                val error = when {
                    metadata != null -> null
                    outcome.exceptionOrNull() != null -> outcome.exceptionOrNull()?.message
                        ?.takeIf { it.isNotBlank() } ?: "获取音乐标签失败"
                    else -> "没有获取到音乐标签，可尝试修改检索信息"
                }
                onDone(error)
            }
        }
    }

    private companion object {
        const val MAX_PENDING_PUSHES = 8
        const val MAX_LYRIC_OFFSET_MS = 60_000L
    }
}
