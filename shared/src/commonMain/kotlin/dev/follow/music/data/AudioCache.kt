package dev.follow.music.data

import dev.follow.music.core.AppLog
import dev.follow.music.net.BILIBILI_REFERER
import dev.follow.music.net.FOLLOW_USER_AGENT
import dev.follow.music.net.FollowHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 音频缓存文件的平台读写；共享层只传字节与曲目 id。 */
expect object AudioCacheFiles {

    /** 缓存文件已存在时返回可直接播放的本地地址，不存在时返回 null。 */
    fun uriOf(trackId: String): String?

    fun write(trackId: String, bytes: ByteArray)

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
 * 容量超过 [MAX_BYTES] 时按最后使用时间从旧到新删除，正在播放的文件刚被访问过，
 * 不会成为第一个被淘汰的对象。下载失败只记录日志，不影响正常播放。
 */
object AudioCache {

    /** 缓存容量上限；超过后按最久未使用淘汰。 */
    const val MAX_BYTES: Long = 512L * 1024 * 1024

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
            runCatching { download(trackId, url) }
                .onFailure { error -> AppLog.warn("cache", "音频缓存失败：$trackId / ${error.message}") }
            synchronized(downloading) { downloading.remove(trackId) }
        }
    }

    suspend fun download(trackId: String, url: String) {
        val bytes = FollowHttp.get(url) {
            header("User-Agent", FOLLOW_USER_AGENT)
            // 哔哩哔哩的音轨地址绑定来源页，缺少 Referer 会返回 403
            if (url.contains("bilivideo") || url.contains("bilibili")) {
                header("Referer", BILIBILI_REFERER)
            }
        }.readRawBytes()
        if (bytes.isEmpty()) return

        runCatching { AudioCacheFiles.write(trackId, bytes) }.getOrElse { error ->
            throw IllegalStateException("写入缓存文件失败：${error.message}")
        }
        FollowDatabase.exec(
            "INSERT OR REPLACE INTO audio_cache (track_id, bytes, used_at) VALUES (?, ?, ?)",
            listOf(trackId, bytes.size.toString(), Clock.System.now().toEpochMilliseconds().toString()),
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
