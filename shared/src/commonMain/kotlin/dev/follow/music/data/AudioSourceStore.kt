package dev.follow.music.data

import kotlin.time.Clock

/** 音频直链的有效期；直链本身还有更长的保质期，这里留出余量，避免播放到中途失效。 */
const val AUDIO_SOURCE_TTL_MS: Long = 20 * 60 * 1000L

// 直链解析结果存库，短时间内重复播放不再请求解析接口
// agents see: .agents/memories/codes/data-FollowDatabase.md#音频直链缓存
/**
 * 音频直链的本地缓存。
 *
 * 哔哩哔哩的音频直链按次签名且会过期，重复解析既慢又容易触发风控，
 * 因此把解析出的地址与过期时间存进数据库的 `audio_source` 表。
 * 只缓存地址，不缓存音频本体；音频本体由 [AudioCache] 负责。
 */
object AudioSourceStore {

    /** 有效期内返回缓存的直链，过期或没有记录时返回 null。 */
    fun loadUrl(trackId: String, nowMs: Long = now()): String? {
        val row = FollowDatabase.query(
            "SELECT url, expires_at FROM audio_source WHERE track_id = ?",
            listOf(trackId),
        ).firstOrNull() ?: return null
        if (row.long("expires_at") <= nowMs) return null
        return row.stringOrNull("url")?.takeIf { it.isNotBlank() }
    }

    fun save(trackId: String, url: String, nowMs: Long = now(), ttlMs: Long = AUDIO_SOURCE_TTL_MS) {
        if (url.isBlank()) return
        FollowDatabase.exec(
            "INSERT OR REPLACE INTO audio_source (track_id, url, saved_at, expires_at) VALUES (?, ?, ?, ?)",
            listOf(trackId, url, nowMs.toString(), (nowMs + ttlMs).toString()),
        )
    }

    fun invalidate(trackId: String) {
        FollowDatabase.exec("DELETE FROM audio_source WHERE track_id = ?", listOf(trackId))
    }

    fun clear() {
        FollowDatabase.exec("DELETE FROM audio_source")
    }

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()
}
