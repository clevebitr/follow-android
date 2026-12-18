package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.core.SEVEN_DAYS_MS
import dev.follow.music.core.Track
import dev.follow.music.core.isWithinTtl
import dev.follow.music.core.secureImageUrl
import dev.follow.music.data.FollowDatabase
import dev.follow.music.data.LocalFiles
import dev.follow.music.net.FollowJson
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

// 缓存七天后过期，过期先重试再使用旧缓存
// agents see: .agents/memories/codes/lyrics-LyricsRepository.md#七天缓存与过期回退
/** 歌词缓存有效期；超过七天后重新匹配，仍匹配不到时使用旧缓存。 */
const val LYRIC_CACHE_TTL_MS: Long = SEVEN_DAYS_MS

/** 歌词缓存条目，记录使用的候选与写入时间，供界面显示来源并切换歌词源。 */
@Serializable
data class CachedLyric(
    val candidate: LyricCandidate? = null,
    val document: LyricDocument,
    val savedAtMs: Long = 0L,
)

/** 缓存写入时间是否仍在有效期内；未记录写入时间视为已过期。 */
internal fun isLyricCacheFresh(savedAtMs: Long, nowMs: Long): Boolean =
    isWithinTtl(savedAtMs, nowMs, LYRIC_CACHE_TTL_MS)

/**
 * 歌词获取流程。
 *
 * 顺序固定：本地缓存 → 按曲目推导的检索词依次搜索各歌词源 → 站内字幕作为最后来源。
 * 每份歌词都会校验结束时间与音轨时长的差异，差异过大时不采用，避免整段歌词错位。
 */
class LyricsRepository(
    private val providers: List<LyricProvider> = AllLyricProviders,
) {

    suspend fun autoMatch(track: Track, subtitleUrl: String?): Result<LyricDocument> =
        withContext(Dispatchers.Default) { autoMatchBlocking(track, subtitleUrl) }
    // 读取缓存与解析 JSON 放在后台线程，避免展开播放页时同步读盘阻塞主线程
    // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束

    /**
     * 获取歌词的主要流程；读取磁盘缓存、解析 JSON 与网络请求都在后台线程完成，
     * 主线程只接收结果并更新界面状态。
     */
    private suspend fun autoMatchBlocking(track: Track, subtitleUrl: String?): Result<LyricDocument> {
        val previous = readCache(track)
        if (previous != null && isLyricCacheFresh(previous.savedAtMs, nowMs())) {
            return Result.success(previous.document)
        }

        val errors = mutableListOf<String>()

        for (term in LyricQueryBuilder.terms(track)) {
            for (provider in providers) {
                val candidates = runCatching { provider.search(term) }
                    .onFailure { errors += "${provider.displayName} 搜索失败：${it.message}" }
                    .getOrDefault(emptyList())

                val best = pickBest(candidates, track) ?: continue
                val document = runCatching { provider.fetch(best) }
                    .onFailure { errors += "${provider.displayName} 取词失败：${it.message}" }
                    .getOrNull() ?: continue

                if (isUsable(document, track)) {
                    save(track, CachedLyric(best, document))
                    return Result.success(document)
                }
            }
        }

        val subtitle = runCatching { BilibiliSubtitleParser.fetch(subtitleUrl.orEmpty()) }.getOrNull()
        if (subtitle != null && isUsable(subtitle, track)) {
            save(track, CachedLyric(null, subtitle))
            return Result.success(subtitle)
        }

        // 网络获取不到新歌词时使用已过期的旧缓存，避免无歌词可用。
        if (previous != null) return Result.success(previous.document)

        val reason = errors.firstOrNull() ?: "没有找到时间轴匹配的歌词"
        return Result.failure(IllegalStateException(reason))
    }

    /** 返回仍在有效期内的歌词缓存；过期缓存由 [autoMatch] 在匹配失败时使用。 */
    suspend fun cached(track: Track): CachedLyric? = withContext(Dispatchers.Default) {
        val record = readCache(track) ?: return@withContext null
        record.takeIf { isLyricCacheFresh(it.savedAtMs, nowMs()) }
    }

    private fun readCache(track: Track): CachedLyric? {
        val text = FollowDatabase.query(
            "SELECT payload FROM lyrics WHERE track_id = ?",
            listOf(track.id),
        ).firstOrNull()?.stringOrNull("payload") ?: migrateLegacyCache(track) ?: return null
        return runCatching { FollowJson.decodeFromString<CachedLyric>(text) }.getOrNull()
    }

    /** 旧版歌词缓存是 lyrics/<id>.json，读到后写进数据库并删掉旧文件。 */
    private fun migrateLegacyCache(track: Track): String? {
        val legacy = LocalFiles.read(cacheName(track.id)) ?: return null
        LocalFiles.remove(cacheName(track.id))
        val cached = runCatching { FollowJson.decodeFromString<CachedLyric>(legacy) }.getOrNull()
            ?: return null
        save(track, cached)
        return legacy
    }

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    /**
     * 同时搜索两个歌词源并合并候选。
     *
     * [markWordSync] 为 true 时并发检查每条候选是否有逐字歌词（网易云查询 yrc），
     * 供手动筛选面板显示标记；仅按元数据匹配时不需要这组请求。
     */
    suspend fun search(term: String, markWordSync: Boolean = false): List<LyricCandidate> =
        withContext(Dispatchers.Default) { searchBlocking(term, markWordSync) }

    private suspend fun searchBlocking(term: String, markWordSync: Boolean): List<LyricCandidate> {
        if (term.isBlank()) return emptyList()

        val merged = mutableListOf<LyricCandidate>()
        val errors = mutableListOf<String>()
        for (provider in providers) {
            runCatching { provider.search(term, limit = 6) }
                .onSuccess { merged += it }
                .onFailure { error ->
                    errors += "${provider.displayName} 搜索失败：${error.message}"
                }
        }
        // 全部歌词源都失败时交出失败原因，避免界面显示成「没有搜到结果」
        if (merged.isEmpty() && errors.isNotEmpty()) {
            throw IllegalStateException(errors.first())
        }
        if (!markWordSync || merged.isEmpty()) return merged

        return coroutineScope {
            merged.map { candidate ->
                async {
                    val wordSync = runCatching {
                        lyricProvider(candidate.provider)?.hasWordSync(candidate) ?: false
                    }.getOrDefault(false)
                    if (wordSync) candidate.copy(wordSync = true) else candidate
                }
            }.awaitAll()
        }
    }

    /** 返回候选的封面地址；QQ 搜索结果已包含封面，网易云需要额外查询详情。 */
    suspend fun coverFor(candidate: LyricCandidate): String? = withContext(Dispatchers.Default) {
        val url = when (candidate.provider) {
            NeteaseProvider.id -> candidate.coverUrl.ifBlank { NeteaseProvider.coverFor(candidate.id) }
            else -> candidate.coverUrl
        }
        secureImageUrl(url)
    }

    suspend fun load(candidate: LyricCandidate, track: Track): Result<LyricDocument> =
        withContext(Dispatchers.Default) { loadBlocking(candidate, track) }

    private suspend fun loadBlocking(candidate: LyricCandidate, track: Track): Result<LyricDocument> {
        val provider = lyricProvider(candidate.provider)
            ?: return Result.failure(IllegalStateException("未知歌词源 ${candidate.provider}"))

        val document = runCatching { provider.fetch(candidate) }
            .getOrElse { return Result.failure(it) }
            ?: return Result.failure(IllegalStateException("该条目没有可用歌词"))

        save(track, CachedLyric(candidate, document))
        return Result.success(document)
    }

    /** 换源时清除旧缓存，避免下次启动读到旧歌词。 */
    fun invalidate(track: Track) {
        FollowDatabase.exec("DELETE FROM lyrics WHERE track_id = ?", listOf(track.id))
        LocalFiles.remove(cacheName(track.id))
    }

    private fun save(track: Track, cached: CachedLyric) {
        val stamped = cached.copy(savedAtMs = nowMs())
        FollowDatabase.exec(
            "INSERT OR REPLACE INTO lyrics (track_id, saved_at, payload) VALUES (?, ?, ?)",
            listOf(
                track.id,
                stamped.savedAtMs.toString(),
                FollowJson.encodeToString(CachedLyric.serializer(), stamped),
            ),
        )
    }

    private fun cacheName(trackId: String): String = "lyrics/$trackId.json"

    private fun pickBest(candidates: List<LyricCandidate>, track: Track): LyricCandidate? {
        if (candidates.isEmpty()) return null

        return candidates.maxByOrNull { score(it, track) }
    }

    private fun score(candidate: LyricCandidate, track: Track): Double {
        val titleScore = similarity(candidate.title, track.title)
        val durationScore = when {
            candidate.durationMs <= 0L || track.durationMs <= 0L -> 0.0
            else -> {
                val diff = kotlin.math.abs(candidate.durationMs - track.durationMs)
                (1.0 - diff / 30_000.0).coerceIn(-1.0, 1.0)
            }
        }
        return titleScore * 2.0 + durationScore
    }

    private fun similarity(left: String, right: String): Double {
        val a = normalize(left)
        val b = normalize(right)
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        if (a.contains(b) || b.contains(a)) return 0.75
        return 0.0
    }

    private fun normalize(text: String): String =
        text.lowercase().replace(Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’()（）\[\]【】]"""), "")

    /** 歌词行数少于 4，或结束时间与音轨时长相差超过 20 秒与时长的两成中的较大值时，视为不匹配。 */
    private fun isUsable(document: LyricDocument, track: Track): Boolean {
        if (document.lines.size < 4) return false
        if (track.durationMs <= 0L) return true

        val diff = kotlin.math.abs(document.lastEndMs - track.durationMs)
        return diff <= maxOf(20_000L, (track.durationMs * 0.2).toLong())
    }
}
