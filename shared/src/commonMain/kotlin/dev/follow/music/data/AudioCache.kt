package dev.follow.music.data

import dev.follow.music.core.AppLog
import dev.follow.music.core.BilibiliSession
import dev.follow.music.net.BILIBILI_REFERER
import dev.follow.music.net.FOLLOW_USER_AGENT
import dev.follow.music.net.FollowHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** 缓存文件的分块写入器：先写临时文件，[close] 时改名为正式文件。 */
interface AudioCacheWriter {
    fun write(buffer: ByteArray, offset: Int, length: Int)

    /** 写完并改名为正式文件，返回写入的字节数。 */
    fun close(): Long

    /** 放弃写入并删掉临时文件。 */
    fun abort()
}

/** 音频缓存文件的平台读写；共享层只传曲目 id 与字节块。 */
expect object AudioCacheFiles {

    /** 缓存文件已存在时返回可直接播放的本地地址，不存在时返回 null。 */
    fun uriOf(trackId: String): String?

    fun openWriter(trackId: String): AudioCacheWriter

    fun delete(trackId: String)

    /** 目录内缓存文件的总字节数。 */
    fun totalBytes(): Long

    /** 清空全部缓存文件，返回释放的字节数。 */
    fun clear(): Long
}

// 音频本体落盘缓存，容量到上限后按最久未使用淘汰
// agents see: .agents/memories/codes/data-FollowDatabase.md#音频文件缓存
/**
 * 音频本体的磁盘缓存。
 *
 * 在线曲目解析出直链后，在后台把音频文件下载到应用私有目录，
 * 索引记在数据库的 `audio_cache` 表中（曲目 id、字节数、最后使用时间）。
 * 再次播放同一首时直接播放本地文件，不依赖网络与直链有效期。
 *
 * 下载刻意延后一小段时间再开始：冷启动点歌时这段网络与写盘会和胶囊入场、
 * 播放页展开抢主线程和内存带宽，推迟到展开结束后就看不到卡顿。
 * 容量超过 [MAX_BYTES] 时按最后使用时间从旧到新删除，正在播放的文件刚被访问过，
 * 不会成为第一个被淘汰的对象。下载失败只记录日志，不影响正常播放。
 */
object AudioCache {

    /** 缓存容量上限；超过后按最久未使用淘汰。 */
    const val MAX_BYTES: Long = 512L * 1024 * 1024

    /** 解析出直链后延迟多久再开始下载，让播放页展开动画先走完。 */
    private const val DOWNLOAD_START_DELAY_MS = 1500L

    /** 下载缓冲块大小，边下边写，避免把整首音频一次读进内存。 */
    private const val BUFFER_BYTES = 64 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val downloading = mutableSetOf<String>()

    /** 已缓存时返回可直接播放的本地地址；命中时更新最后使用时间。 */
    fun cachedUri(trackId: String): String? {
        val uri = runCatching { AudioCacheFiles.uriOf(trackId) }.getOrNull() ?: return null
        FollowDatabase.exec(
            "UPDATE audio_cache SET used_at = ? WHERE track_id = ?",
            listOf(FollowDatabase.nowMs().toString(), trackId),
        )
        return uri
    }

    /** 在后台把远程音频写入缓存；已在缓存中或正在下载时不重复发起。 */
    fun ensureCached(trackId: String, url: String) {
        if (trackId.isBlank() || !url.startsWith("http", ignoreCase = true)) return
        if (runCatching { AudioCacheFiles.uriOf(trackId) }.getOrNull() != null) return
        synchronized(downloading) {
            if (!downloading.add(trackId)) return
        }
        scope.launch {
            delay(DOWNLOAD_START_DELAY_MS)
            runCatching { download(trackId, url) }
                .onFailure { error -> AppLog.warn("cache", "音频缓存失败：$trackId / ${error.message}") }
            synchronized(downloading) { downloading.remove(trackId) }
        }
    }

    suspend fun download(trackId: String, url: String) {
        val response = FollowHttp.get(url) {
            header("User-Agent", FOLLOW_USER_AGENT)
            // 哔哩哔哩的音轨地址绑定来源页，缺少 Referer 会返回 403
            if (url.contains("bilivideo") || url.contains("bilibili")) {
                header("Referer", BILIBILI_REFERER)
                val cookie = BilibiliSession.cookie
                if (cookie.isNotBlank()) header("Cookie", cookie)
            }
        }
        if (response.status.value !in 200..299) {
            throw IllegalStateException("下载音频失败：HTTP ${response.status.value}")
        }

        val writer = AudioCacheFiles.openWriter(trackId)
        val written = try {
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(BUFFER_BYTES)
            while (!channel.isClosedForRead) {
                val read = channel.readAvailable(buffer, 0, buffer.size)
                if (read < 0) break
                if (read > 0) writer.write(buffer, 0, read)
            }
            writer.close()
        } catch (error: Throwable) {
            writer.abort()
            throw error
        }
        if (written <= 0L) return

        FollowDatabase.exec(
            "INSERT OR REPLACE INTO audio_cache (track_id, bytes, used_at) VALUES (?, ?, ?)",
            listOf(trackId, written.toString(), Clock.System.now().toEpochMilliseconds().toString()),
        )
        evictIfNeeded(keepTrackId = trackId)
    }

    /** 清理数据库里没有对应文件的残留记录，再按容量淘汰最久未使用的条目。 */
    private fun evictIfNeeded(keepTrackId: String) {
        val rows = FollowDatabase.query("SELECT track_id, bytes FROM audio_cache ORDER BY used_at ASC")
        var total = rows.sumOf { it.long("bytes") }
        for (row in rows) {
            if (total <= MAX_BYTES) break
            val trackId = row.string("track_id")
            if (trackId == keepTrackId) continue
            runCatching { AudioCacheFiles.delete(trackId) }
            FollowDatabase.exec("DELETE FROM audio_cache WHERE track_id = ?", listOf(trackId))
            total -= row.long("bytes")
        }
    }

    fun totalBytes(): Long = runCatching { AudioCacheFiles.totalBytes() }.getOrDefault(0L)

    /** 清空音频缓存文件与索引，返回释放的字节数。 */
    fun clear(): Long {
        val before = totalBytes()
        runCatching { AudioCacheFiles.clear() }
        FollowDatabase.exec("DELETE FROM audio_cache")
        return before
    }
}
