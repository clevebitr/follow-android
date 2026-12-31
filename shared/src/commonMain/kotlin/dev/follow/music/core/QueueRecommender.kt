package dev.follow.music.core

import kotlin.math.ln
import kotlin.math.min
import kotlin.random.Random

/** 推荐批次生成的输入：曲库、播放统计与当前队列状态。 */
internal data class QueueRecommendationInput(
    val mode: QueueMode,
    val tracks: List<Track>,
    val artistStats: List<ArtistStat>,
    val history: List<PlayRecord>,
    val currentTrackId: String?,
    /** 已在待播队列里的曲目 id，本次批次不再重复加入。 */
    val queuedIds: List<String>,
    val hiddenIds: Set<String>,
    val nowMs: Long,
    val limit: Int,
)

// 推荐打分全部离线完成，不调外部推荐接口
// agents see: .agents/memories/codes/core-QueueRecommender.md#打分与冷却
/**
 * 离线队列推荐。
 *
 * 智能推荐以当前曲目为种子，按曲风、标签、BPM、艺人与专辑相似度打分；
 * 无限模式降低相似度权重，叠加最少播放与最久未播奖励来轮换整个曲库。
 * 两种模式都会惩罚最近听过的曲目，并按最近曲目的作者做冷却，避免连续重复。
 */
internal object QueueRecommender {

    private const val RECENT_HISTORY_LIMIT = 24
    private const val HOUR_MS = 3_600_000L
    private const val DAY_MS = 86_400_000L
    private const val BPM_MAX_DIFF = 40.0

    fun recommend(input: QueueRecommendationInput, random: Random = Random.Default): List<String> {
        val playable = input.tracks.filterNot { it.pendingSource || it.id in input.hiddenIds }
        if (playable.isEmpty() || input.limit <= 0) return emptyList()
        if (input.mode == QueueMode.Normal) return emptyList()

        val byId = playable.associateBy { it.id }
        val recentIds = input.history.takeLast(RECENT_HISTORY_LIMIT).map { it.trackId }.toSet()
        val artistAffinity = artistAffinityScores(input.artistStats)
        val maxListened = input.tracks.maxOfOrNull { it.listenedMs } ?: 0L
        val maxPlay = input.tracks.maxOfOrNull { it.playCount } ?: 0
        val excluded = input.queuedIds.toMutableSet()
        input.currentTrackId?.let { excluded.add(it) }

        // 作者冷却只看种子曲目之前的若干首，允许与当前曲目同作者但避免连续同作者。
        val cooldownDepth = if (input.mode == QueueMode.Smart) 1 else 2
        val cooldown = ArrayDeque<Set<String>>()
        val previousTracks = input.history.takeLast(cooldownDepth + 1)
            .mapNotNull { byId[it.trackId] }
            .filter { it.id != input.currentTrackId }
        previousTracks.takeLast(cooldownDepth).forEach { cooldown.addLast(it.artistKeys()) }

        val result = mutableListOf<String>()
        var seed = input.currentTrackId?.let { byId[it] }
        val temperature = if (input.mode == QueueMode.Infinite) 1.4 else 0.85

        repeat(input.limit) {
            // 队列里的曲目不重复推荐；候选池空了就提前结束本批，
            // 等已播前缀被裁掉后下一批再轮换回这些曲目。
            val pool = playable.filterNot { it.id in excluded || it.id == seed?.id }
            if (pool.isEmpty()) return result

            val cooled = pool.filter { candidate ->
                val keys = candidate.artistKeys()
                cooldown.none { recent -> keys.any { it in recent } }
            }
            val candidates = cooled.ifEmpty { pool }
            val picked = pickWeighted(
                candidates = candidates,
                seed = seed,
                input = input,
                artistAffinity = artistAffinity,
                maxListened = maxListened,
                maxPlay = maxPlay,
                recentIds = recentIds,
                temperature = temperature,
                random = random,
            ) ?: return result

            result += picked.id
            excluded += picked.id
            seed?.let { previous ->
                if (previous.id != picked.id) {
                    cooldown.addLast(previous.artistKeys())
                    while (cooldown.size > cooldownDepth) cooldown.removeFirst()
                }
            }
            seed = picked
        }
        return result
    }

    private fun pickWeighted(
        candidates: List<Track>,
        seed: Track?,
        input: QueueRecommendationInput,
        artistAffinity: Map<String, Double>,
        maxListened: Long,
        maxPlay: Int,
        recentIds: Set<String>,
        temperature: Double,
        random: Random,
    ): Track? {
        var best: Track? = null
        var bestKey = Double.NEGATIVE_INFINITY
        for (candidate in candidates) {
            val score = scoreCandidate(
                candidate = candidate,
                seed = seed,
                input = input,
                artistAffinity = artistAffinity,
                maxListened = maxListened,
                maxPlay = maxPlay,
                recentIds = recentIds,
            )
            // 给分数叠加 Gumbel 噪声做加权随机抽样：强匹配仍优先，每次生成的顺序不同。
            val unit = random.nextDouble().coerceIn(1e-6, 1.0 - 1e-6)
            val key = score + temperature * -ln(-ln(unit))
            if (key > bestKey) {
                bestKey = key
                best = candidate
            }
        }
        return best
    }

    private fun scoreCandidate(
        candidate: Track,
        seed: Track?,
        input: QueueRecommendationInput,
        artistAffinity: Map<String, Double>,
        maxListened: Long,
        maxPlay: Int,
        recentIds: Set<String>,
    ): Double {
        val similarity = seed?.let { similarity(candidate, it) } ?: 0.0
        val artistTaste = candidate.artistKeys().maxOfOrNull { artistAffinity[it] ?: 0.0 } ?: 0.0
        val familiarity = trackFamiliarity(candidate, maxPlay, maxListened)
        val recency = recencyPenalty(candidate, recentIds, input.nowMs)
        val neverPlayed = candidate.playCount == 0 && candidate.lastPlayedAtMs <= 0L

        return when (input.mode) {
            QueueMode.Smart -> similarity +
                artistTaste * 2.2 +
                familiarity * 0.8 +
                (if (neverPlayed) 0.4 else 0.0) -
                recency

            QueueMode.Infinite -> similarity * 0.45 +
                artistTaste * 1.2 +
                familiarity * 0.3 +
                rotationBonus(candidate, maxPlay, input.nowMs) +
                (if (neverPlayed) 1.0 else 0.0) -
                recency * 0.8

            QueueMode.Normal, QueueMode.Radio -> 0.0
        }
    }

    /** 与种子曲目的相似度：同作者、同专辑、曲风、标签、语种与 BPM 接近度相加。 */
    private fun similarity(candidate: Track, seed: Track): Double {
        var score = 0.0
        val sharedArtists = seed.artistKeys().intersect(candidate.artistKeys()).size
        if (sharedArtists > 0) score += 3.0 + 0.6 * min(sharedArtists - 1, 2)
        if (seed.album.isNotBlank() && candidate.album.equals(seed.album, ignoreCase = true)) {
            score += 1.2
        }
        score += styleSimilarity(candidate, seed)
        score += tagSimilarity(candidate, seed)
        if (seed.language.isNotBlank() && candidate.language.equals(seed.language, ignoreCase = true)) {
            score += 0.3
        }
        score += bpmSimilarity(candidate.bpm, seed.bpm)
        return score
    }

    private fun styleSimilarity(a: Track, b: Track): Double {
        if (a.genres.isEmpty() || b.genres.isEmpty()) return 0.0
        val aFull = a.genres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val bFull = b.genres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        if (aFull.isEmpty() || bFull.isEmpty()) return 0.0
        val fullHits = aFull.count { it in bFull }
        val aFamily = aFull.map { it.substringBefore('-').trim() }.filter { it.isNotEmpty() }.toSet()
        val bFamily = bFull.map { it.substringBefore('-').trim() }.filter { it.isNotEmpty() }.toSet()
        val familyHits = aFamily.count { it in bFamily }
        return min(1.2, fullHits * 0.9 + familyHits * 0.5)
    }

    private fun tagSimilarity(a: Track, b: Track): Double {
        if (a.tags.isEmpty() || b.tags.isEmpty()) return 0.0
        val aTags = a.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val bTags = b.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        if (aTags.isEmpty() || bTags.isEmpty()) return 0.0
        val union = aTags + bTags
        val shared = aTags.count { it in bTags }
        return if (union.isEmpty()) 0.0 else shared.toDouble() / union.size * 1.5
    }

    private fun bpmSimilarity(a: Int, b: Int): Double {
        if (a <= 0 || b <= 0) return 0.0
        val diff = kotlin.math.abs(a - b).toDouble()
        return 1.4 * (1.0 - min(diff / BPM_MAX_DIFF, 1.0))
    }

    private fun recencyPenalty(candidate: Track, recentIds: Set<String>, nowMs: Long): Double {
        if (candidate.id in recentIds) return 3.0
        val last = candidate.lastPlayedAtMs
        if (last <= 0L) return 0.0
        val age = nowMs - last
        return when {
            age < 0L -> 3.0
            age < 6 * HOUR_MS -> 2.0
            age < 24 * HOUR_MS -> 1.2
            age < 3 * DAY_MS -> 0.5
            else -> 0.0
        }
    }

    /** 无限模式的轮换奖励：播放次数越少、越久没听加分越多。 */
    private fun rotationBonus(candidate: Track, maxPlay: Int, nowMs: Long): Double {
        val playRatio = if (maxPlay <= 0) 0.0 else ln(1.0 + candidate.playCount) / ln(1.0 + maxPlay)
        val leastPlayed = (1.0 - playRatio).coerceIn(0.0, 1.0)
        val days = if (candidate.lastPlayedAtMs <= 0L) {
            30.0
        } else {
            (nowMs - candidate.lastPlayedAtMs).coerceAtLeast(0L).toDouble() / DAY_MS
        }
        val freshness = min(days / 14.0, 1.0)
        return leastPlayed + freshness * 1.2
    }

    private fun trackFamiliarity(candidate: Track, maxPlay: Int, maxListened: Long): Double {
        val playRatio = if (maxPlay <= 0) 0.0 else ln(1.0 + candidate.playCount) / ln(1.0 + maxPlay)
        val listenedRatio = if (maxListened <= 0L) {
            0.0
        } else {
            ln(1.0 + candidate.listenedMs) / ln(1.0 + maxListened)
        }
        return playRatio * 0.45 + listenedRatio * 0.55
    }

    private fun artistAffinityScores(stats: List<ArtistStat>): Map<String, Double> {
        if (stats.isEmpty()) return emptyMap()
        val maxListened = stats.maxOfOrNull { it.listenedMs } ?: 0L
        val maxPlay = stats.maxOfOrNull { it.playCount } ?: 0
        return stats.mapNotNull { stat ->
            val key = artistKey(stat.name)
            if (key.isEmpty()) return@mapNotNull null
            val listenedRatio = if (maxListened > 0L) {
                ln(1.0 + stat.listenedMs) / ln(1.0 + maxListened)
            } else {
                0.0
            }
            val playRatio = if (maxPlay > 0) {
                ln(1.0 + stat.playCount) / ln(1.0 + maxPlay)
            } else {
                0.0
            }
            key to (listenedRatio * 0.55 + playRatio * 0.45)
        }.toMap()
    }

    private fun Track.artistKeys(): Set<String> =
        artists.map { artistKey(it) }.filter { it.isNotEmpty() }.toSet()
}
