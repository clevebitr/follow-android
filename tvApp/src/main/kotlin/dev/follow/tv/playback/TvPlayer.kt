package dev.follow.tv.playback

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import dev.follow.tv.core.TvTrack
import dev.follow.tv.net.BilibiliClient
import dev.follow.tv.storage.TvStorage
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService

/** 播放界面所需的播放器快照；进度通过单独回调避免频繁重建界面。 */
data class PlayerState(
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val coverUrl: String? = null,
    val isPlaying: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
)

/**
 * TV 端播放器。
 *
 * 使用平台 MediaPlayer；在线曲目先用 HttpURLConnection 解析并缓存到本地音频文件，
 * 再交给 MediaPlayer 播放，避免旧系统播放器直接处理带 Header 的远程流。
 */
// 在线曲目先缓存为本地文件再播放
// agents see: .agents/memories/codes/tv-播放器缓存与旧系统限制.md#播放器缓存与旧系统限制
class TvPlayer(
    private val context: Context,
    private val storage: TvStorage,
    private val executor: ExecutorService,
    private val mainHandler: Handler,
) {

    interface Listener {
        fun onStateChanged(state: PlayerState)
        fun onProgress(positionMs: Long, durationMs: Long)
        fun onTrackStarted(track: TvTrack)
        fun onTrackResolved(track: TvTrack)
        fun onMessage(message: String)
    }

    var listener: Listener? = null

    @Volatile
    private var requestToken = 0L
    private var queue: List<TvTrack> = emptyList()
    private var index: Int = -1
    private var current: TvTrack? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var loading = false
    private var state = PlayerState()

    private val progressRunnable = object : Runnable {
        override fun run() {
            val mp = player ?: return
            if (!prepared) return
            val position = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                .coerceAtLeast(0L)
            val duration = runCatching { mp.duration.toLong() }.getOrDefault(0L)
                .takeIf { it > 0L } ?: current?.durationMs ?: 0L
            listener?.onProgress(position, duration)
            mainHandler.postDelayed(this, PROGRESS_INTERVAL_MS)
        }
    }

    fun play(track: TvTrack, contextTracks: List<TvTrack>) {
        if (track.pendingSource) {
            listener?.onMessage("这首曲目没有音频源")
            return
        }
        val snapshot = contextTracks.filterNot { it.pendingSource }
        val activeQueue = snapshot.filter { it.id != track.id }.toMutableList().also { list ->
            val positionInSource = snapshot.indexOfFirst { it.id == track.id }
            if (positionInSource >= 0) list.add(positionInSource.coerceAtMost(list.size), track) else list.add(track)
        }
        queue = activeQueue.ifEmpty { listOf(track) }
        index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        startCurrent()
    }

    fun togglePlayPause() {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            if (mp.isPlaying) mp.pause() else mp.start()
        }.onFailure { fail("播放控制失败：${it.message}") }
        publishState()
    }

    fun playNext() {
        if (queue.isEmpty()) return
        if (index + 1 >= queue.size) {
            listener?.onMessage("已经是最后一首")
            return
        }
        index += 1
        startCurrent()
    }

    fun playPrevious() {
        if (queue.isEmpty()) return
        if (index - 1 < 0) {
            listener?.onMessage("已经是第一首")
            return
        }
        index -= 1
        startCurrent()
    }

    fun seekBy(deltaMs: Long) {
        val mp = player ?: return
        if (!prepared) return
        val duration = runCatching { mp.duration.toLong() }.getOrDefault(0L)
        val target = (currentPositionMs() + deltaMs).coerceIn(0L, (duration - 500L).coerceAtLeast(0L))
        runCatching { mp.seekTo(target.toInt()) }
        listener?.onProgress(target, duration)
    }

    fun currentPositionMs(): Long {
        val mp = player ?: return 0L
        return runCatching { mp.currentPosition.toLong() }.getOrDefault(0L).coerceAtLeast(0L)
    }

    fun currentTrack(): TvTrack? = current

    fun currentState(): PlayerState = state

    /** 曲目元数据被编辑或匹配后同步播放队列里的副本，当前曲目正在播放时不中断。 */
    fun updateTrackMetadata(updated: TvTrack) {
        if (queue.none { it.id == updated.id }) return
        queue = queue.map { if (it.id == updated.id) updated else it }
        if (current?.id == updated.id) {
            current = updated
            publishState()
        }
    }

    fun release() {
        requestToken += 1
        mainHandler.removeCallbacks(progressRunnable)
        releasePlayer()
        loading = false
        current = null
        queue = emptyList()
        index = -1
        publishState()
    }

    private fun startCurrent() {
        val track = queue.getOrNull(index) ?: return
        current = track
        requestToken += 1
        val token = requestToken
        mainHandler.removeCallbacks(progressRunnable)
        releasePlayer()
        prepared = false
        loading = true
        state = PlayerState(
            trackId = track.id,
            title = track.title,
            artist = track.displayArtist.ifBlank { "未知艺人" },
            coverUrl = track.coverUrl,
            isPlaying = false,
            loading = true,
            hasPrevious = index > 0,
            hasNext = index + 1 < queue.size,
        )
        listener?.onStateChanged(state)

        val localPath = track.localAudioPath?.takeIf { it.isNotBlank() }
        if (localPath != null) {
            val file = File(localPath)
            if (file.isFile) {
                loading = false
                playFile(file, token)
            } else {
                fail("本地音频不存在")
            }
            return
        }
        val cached = storage.audioCacheFile(track.id)
        if (cached.isFile && cached.length() > 0L) {
            loading = false
            playFile(cached, token)
            return
        }
        executor.execute { prepareOnline(track, token) }
    }

    private fun prepareOnline(track: TvTrack, token: Long) {
        val source = track.pageUrl.ifBlank {
            track.bvid?.let { "https://www.bilibili.com/video/$it" }.orEmpty()
        }
        if (source.isBlank()) {
            postFailure(token, "这首曲目没有来源链接")
            return
        }
        try {
            val resolved = BilibiliClient.resolve(source)
            if (token != requestToken) return
            val target = storage.audioCacheFile(track.id)
            if (!target.isFile || target.length() <= 0L) {
                downloadAudio(resolved.audioUrl, target, token)
            }
            if (token != requestToken) return
            mainHandler.post {
                if (token != requestToken) return@post
                loading = false
                listener?.onTrackResolved(resolved.track)
                playFile(target, token)
            }
        } catch (error: Throwable) {
            postFailure(token, error.message?.takeIf { it.isNotBlank() } ?: "解析音轨失败")
        }
    }

    private fun postFailure(token: Long, message: String) {
        mainHandler.post {
            if (token == requestToken) fail(message)
        }
    }

    private fun downloadAudio(url: String, target: File, token: Long) {
        val temp = File(target.parentFile, target.name + ".part")
        runCatching { temp.delete() }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 25_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Referer", "https://www.bilibili.com/")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("音频下载失败：HTTP $code")
            temp.parentFile?.mkdirs()
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        if (token != requestToken) throw CancellationException()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) output.write(buffer, 0, read)
                    }
                }
            }
            target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } finally {
            runCatching { connection?.disconnect() }
            runCatching { if (temp.exists()) temp.delete() }
        }
    }

    private fun playFile(file: File, token: Long) {
        if (token != requestToken) return
        releasePlayer()
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC)
            mp.setOnPreparedListener { media ->
                if (media !== player) return@setOnPreparedListener
                prepared = true
                loading = false
                runCatching { media.start() }
                current?.let { listener?.onTrackStarted(it) }
                publishState()
                mainHandler.removeCallbacks(progressRunnable)
                mainHandler.post(progressRunnable)
            }
            mp.setOnCompletionListener { media ->
                if (media !== player) return@setOnCompletionListener
                prepared = false
                mainHandler.removeCallbacks(progressRunnable)
                if (index + 1 < queue.size) {
                    index += 1
                    startCurrent()
                } else {
                    publishState()
                    listener?.onProgress(0L, runCatching { media.duration.toLong() }.getOrDefault(0L))
                }
            }
            mp.setOnErrorListener { media, what, extra ->
                if (media === player) {
                    prepared = false
                    loading = false
                    fail("播放器错误（$what/$extra）")
                }
                true
            }
            mp.setDataSource(file.absolutePath)
            mp.prepareAsync()
        } catch (error: Throwable) {
            fail("无法播放音频：${error.message ?: "未知错误"}")
        }
    }

    private fun fail(message: String) {
        loading = false
        prepared = false
        mainHandler.removeCallbacks(progressRunnable)
        releasePlayer()
        state = state.copy(isPlaying = false, loading = false, error = message)
        listener?.onStateChanged(state)
        listener?.onMessage(message)
    }

    private fun releasePlayer() {
        val currentPlayer = player ?: return
        player = null
        prepared = false
        runCatching { currentPlayer.stop() }
        runCatching { currentPlayer.reset() }
        runCatching { currentPlayer.release() }
    }

    private fun publishState() {
        val playing = prepared && runCatching { player?.isPlaying == true }.getOrDefault(false)
        state = PlayerState(
            trackId = current?.id,
            title = current?.title.orEmpty(),
            artist = current?.displayArtist.orEmpty().ifBlank { "未知艺人" },
            coverUrl = current?.coverUrl,
            isPlaying = playing,
            loading = loading,
            error = null,
            hasPrevious = index > 0,
            hasNext = index in 0 until queue.lastIndex,
        )
        listener?.onStateChanged(state)
    }

    private class CancellationException : Exception()

    private companion object {
        const val PROGRESS_INTERVAL_MS = 500L
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Safari/537.36"
    }
}
