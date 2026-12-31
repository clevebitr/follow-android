package dev.follow.music.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** 电台推荐的三种场景：口味电台、每日推荐与单曲电台。 */
internal enum class RadioMode {
    Taste,
    Daily,
    Track,
}

/** 生成一批电台推荐所需的曲库、画像与排除条件。 */
internal data class RadioRecommendationInput(
    val mode: RadioMode,
    val tracks: List<Track>,
    val history: List<PlayRecord>,
    val artistStats: List<ArtistStat>,
    val playlists: List<Playlist>,
    val dislikedIds: Set<String>,
    val seedTrackIds: List<String>,
    val excludeIds: Set<String>,
    val nowMs: Long,
    val limit: Int,
)

// 电台推荐全离线计算，不依赖外部接口
// agents see: .agents/memories/codes/core-RadioRecommender.md#画像与打分
/**
 * 离线电台推荐。
 *
 * 画像由播放记录与艺人统计构建：听完、重播与近期播放提高作者与标签亲和，
 * 低完成度的播放作为轻量负反馈；歌单成员与连续会话播放提供本地共现信号。
 * 候选打分叠加口味亲和、种子相似度、共现、新鲜度与负反馈，
 * 选曲过程中按作者重复与标签相似度做多样性惩罚，避免一批里挤满同质曲目。
 */
internal object RadioRecommender {

    private const val DAY_MS = 86_400_000L
    private const val HOUR_MS = 3_600_000L
    private const val RECENT_SESSION_MS = 30 * 60 * 1000L
    private const val RECENT_HISTORY_LIMIT = 24

    fun recommend(
        input: RadioRecommendationInput,
        random: Random = Random.Default,
    ): List<String> {
        val playable = input.tracks.filterNot { it.pendingSource || it.id in input.dislikedIds }
        if (playable.isEmpty() || input.limit <= 0) return emptyList()

        val byId = playable.associateBy { it.id }
        val features = FeatureSpace(playable)
        val profile = buildProfile(input, byId, features)
        val seeds = input.seedTrackIds.mapNotNull { byId[it] }
        val recentIds = input.history.takeLast(RECENT_HISTORY_LIMIT).map { it.trackId }.toSet()
        val seedPlaylistBias = seedPlaylistBias(seeds, input.playlists, byId)
        val excluded = input.excludeIds.toMutableSet()
        seeds.forEach { seed -> excluded += seed.id }

        val picked = mutableListOf<Track>()
        val artistPickCounts = HashMap<String, Int>()
        val temperature = when (input.mode) {
            RadioMode.Daily -> 0.45
            RadioMode.Taste -> 0.85
            RadioMode.Track -> 0.65
        }
        val diversityScale = when (input.mode) {
            RadioMode.Track -> 0.7
            RadioMode.Daily, RadioMode.Taste -> 1.0
        }
        val neverPlayedBonus = when (input.mode) {
            RadioMode.Daily -> 0.9
            RadioMode.Taste -> 0.4
            RadioMode.Track -> 0.15
        }

        for (index in 0 until input.limit) {
            val pool = playable.filter { candidate -> candidate.id !in excluded }
            if (pool.isEmpty()) break

            var best: Track? = null
            var bestKey = Double.NEGATIVE_INFINITY
            for (candidate in pool) {
                val base = scoreCandidate(
                    candidate = candidate,
                    seeds = seeds,
                    seedPlaylistBias = seedPlaylistBias,
                    input = input,
                    profile = profile,
                    features = features,
                    recentIds = recentIds,
                    neverPlayedBonus = neverPlayedBonus,
                )
                val diversity = diversityPenalty(
                    candidate = candidate,
                    picked = picked,
                    artistPickCounts = artistPickCounts,
                    features = features,
                ) * diversityScale
                val unit = random.nextDouble().coerceIn(1e-6, 1.0 - 1e-6)
                val key = base - diversity + temperature * -ln(-ln(unit))
                if (key > bestKey) {
                    bestKey = key
                    best = candidate
                }
            }
            val choice = best ?: break
            picked += choice
            excluded += choice.id
            choice.artistKeys().forEach { key ->
                artistPickCounts[key] = (artistPickCounts[key] ?: 0) + 1
            }
        }
        return picked.map { it.id }
    }

    private fun scoreCandidate(
        candidate: Track,
        seeds: List<Track>,
        seedPlaylistBias: Map<String, Double>,
        input: RadioRecommendationInput,
        profile: TasteProfile,
        features: FeatureSpace,
        recentIds: Set<String>,
        neverPlayedBonus: Double,
    ): Double {
        val seedSim = seedSimilarity(candidate, seeds, features)
        val artistTaste = candidate.artistKeys().maxOfOrNull { profile.artistAffinity[it] ?: 0.0 } ?: 0.0
        val tokenTaste = tokenAffinity(candidate, profile.tokenAffinity, features)
        val playlistBias = profile.playlistBias[candidate.id] ?: 0.0
        val sessionBias = profile.sessionBias[candidate.id] ?: 0.0
        val seedCooccur = seedPlaylistBias[candidate.id] ?: 0.0
        val rotation = rotationBonus(candidate, input, profile.maxPlay)
        val neverPlayed = if (candidate.playCount == 0 && candidate.lastPlayedAtMs <= 0L) {
            neverPlayedBonus
        } else {
            0.0
        }
        val recency = recencyPenalty(candidate, recentIds, input.nowMs)
        val skipPenalty = profile.skipPenalty(candidate.id)
        val familiarity = trackFamiliarity(candidate, profile.maxPlay, profile.maxListened)

        return when (input.mode) {
            RadioMode.Daily -> seedSim * 0.5 +
                artistTaste * 1.1 +
                tokenTaste * 1.1 +
                playlistBias * 0.8 +
                sessionBias * 0.5 +
                seedCooccur * 0.4 +
                rotation * 1.0 +
                neverPlayed +
                familiarity * 0.15 -
                recency -
                skipPenalty

            RadioMode.Taste -> seedSim * 1.3 +
                artistTaste * 1.4 +
                tokenTaste * 1.2 +
                playlistBias * 0.9 +
                sessionBias * 0.6 +
                seedCooccur * 0.7 +
                rotation * 0.5 +
                neverPlayed +
                familiarity * 0.3 -
                recency -
                skipPenalty

            RadioMode.Track -> seedSim * 2.5 +
                artistTaste * 0.7 +
                tokenTaste * 0.8 +
                playlistBias * 0.5 +
                sessionBias * 0.3 +
                seedCooccur * 0.9 +
                rotation * 0.25 +
                neverPlayed +
                familiarity * 0.2 -
                recency -
                skipPenalty
        }
    }

    private fun diversityPenalty(
        candidate: Track,
        picked: List<Track>,
        artistPickCounts: Map<String, Int>,
        features: FeatureSpace,
    ): Double {
        if (picked.isEmpty()) return 0.0
        var penalty = 0.0
        val artists = candidate.artistKeys()
        if (picked.lastOrNull()?.artistKeys()?.any { it in artists } == true) {
            penalty += 1.8
        }
        val repeats = artists.maxOfOrNull { artistPickCounts[it] ?: 0 } ?: 0
        if (repeats > 0) penalty += 0.85 * repeats
        val maxSim = picked.takeLast(4).maxOfOrNull { features.tokenSimilarity(candidate.id, it.id) } ?: 0.0
        penalty += maxSim * 0.7
        return penalty
    }

    /** 与种子曲目的综合相似度，按同作者、同专辑、标签向量、语种与 BPM 相加。 */
    private fun seedSimilarity(candidate: Track, seeds: List<Track>, features: FeatureSpace): Double {
        if (seeds.isEmpty()) return 0.0
        val best = seeds.maxOfOrNull { seed -> trackSimilarity(candidate, seed, features) } ?: 0.0
        return min(best / 3.0, 2.0)
    }

    private fun trackSimilarity(a: Track, b: Track, features: FeatureSpace): Double {
        var score = 0.0
        val sharedArtists = a.artistKeys().intersect(b.artistKeys()).size
        if (sharedArtists > 0) score += 2.4 + 0.4 * min(sharedArtists - 1, 2)
        if (a.album.isNotBlank() && a.album.equals(b.album, ignoreCase = true)) score += 0.8
        score += features.tokenSimilarity(a.id, b.id) * 3.0
        if (a.language.isNotBlank() && a.language.equals(b.language, ignoreCase = true)) score += 0.25
        if (a.bpm > 0 && b.bpm > 0) {
            val diff = abs(a.bpm - b.bpm).toDouble()
            score += 0.7 * (1.0 - min(diff / 40.0, 1.0))
        }
        return score
    }

    private fun tokenAffinity(
        candidate: Track,
        affinity: Map<String, Double>,
        features: FeatureSpace,
    ): Double {
        val vector = features.vector(candidate.id) ?: return 0.0
        if (vector.isEmpty()) return 0.0
        var weighted = 0.0
        var total = 0.0
        for ((token, weight) in vector) {
            val value = affinity[token] ?: continue
            weighted += value * weight
            total += weight
        }
        return if (total > 0.0) weighted / total else 0.0
    }

    private fun rotationBonus(candidate: Track, input: RadioRecommendationInput, maxPlay: Int): Double {
        val playRatio = if (maxPlay <= 0) {
            0.0
        } else {
            ln(1.0 + candidate.playCount) / ln(1.0 + maxPlay)
        }
        val leastPlayed = (1.0 - playRatio).coerceIn(0.0, 1.0)
        val days = if (candidate.lastPlayedAtMs <= 0L) {
            30.0
        } else {
            (input.nowMs - candidate.lastPlayedAtMs).coerceAtLeast(0L).toDouble() / DAY_MS
        }
        val freshness = min(days / 14.0, 1.0)
        return leastPlayed * 0.6 + freshness * 0.8
    }

    private fun trackFamiliarity(candidate: Track, maxPlay: Int, maxListened: Long): Double {
        val playRatio = if (maxPlay <= 0) {
            0.0
        } else {
            ln(1.0 + candidate.playCount) / ln(1.0 + maxPlay)
        }
        val listenedRatio = if (maxListened > 0L && candidate.listenedMs > 0L) {
            ln(1.0 + candidate.listenedMs) / ln(1.0 + maxListened)
        } else {
            0.0
        }
        return (playRatio * 0.45 + listenedRatio.coerceIn(0.0, 1.0) * 0.55).coerceIn(0.0, 1.0)
    }

    private fun recencyPenalty(candidate: Track, recentIds: Set<String>, nowMs: Long): Double {
        if (candidate.id in recentIds) return 2.4
        val last = candidate.lastPlayedAtMs
        if (last <= 0L) return 0.0
        val age = nowMs - last
        return when {
            age < 0L -> 2.4
            age < 6 * HOUR_MS -> 1.6
            age < 24 * HOUR_MS -> 0.9
            age < 3 * DAY_MS -> 0.4
            else -> 0.0
        }
    }

    private fun seedPlaylistBias(
        seeds: List<Track>,
        playlists: List<Playlist>,
        byId: Map<String, Track>,
    ): Map<String, Double> {
        if (seeds.isEmpty() || playlists.isEmpty()) return emptyMap()
        val seedIds = seeds.map { it.id }.toSet()
        val bias = HashMap<String, Double>()
        for (playlist in playlists) {
            val members = playlist.trackIds.mapNotNull { byId[it] }.distinctBy { it.id }
            if (members.size < 2 || members.none { it.id in seedIds }) continue
            val weight = 1.0 / ln(members.size + 1.0)
            for (member in members) {
                if (member.id !in seedIds) {
                    bias[member.id] = (bias[member.id] ?: 0.0) + weight
                }
            }
        }
        return normalize(bias)
    }

    private fun buildProfile(
        input: RadioRecommendationInput,
        byId: Map<String, Track>,
        features: FeatureSpace,
    ): TasteProfile {
        val artistRaw = HashMap<String, Double>()
        val tokenRaw = HashMap<String, Double>()
        val trackWeights = HashMap<String, Double>()
        val completionTotals = HashMap<String, Double>()
        val completionCounts = HashMap<String, Int>()
        val sessionRaw = HashMap<String, Double>()

        // 历史播放形成主体画像：完成度与近期程度共同决定权重，短播放作为轻量负反馈。
        var previousTrack: Track? = null
        var previousStartedAtMs = 0L
        var previousWeight = 0.0
        for (record in input.history) {
            val track = byId[record.trackId]
            val ageDays = (input.nowMs - record.startedAtMs).coerceAtLeast(0L).toDouble() / DAY_MS
            val recency = exp(-ageDays / 21.0)
            val completion = if (track != null && track.durationMs > 0L) {
                (record.listenedMs.toDouble() / track.durationMs.toDouble()).coerceIn(0.0, 1.0)
            } else {
                if (record.completed) 1.0 else 0.4
            }
            val skipped = track != null && track.durationMs > 60_000L && completion < 0.25
            val weight = if (skipped) {
                -recency * 0.35
            } else {
                recency * (0.25 + completion) * if (record.completed) 1.15 else 1.0
            }

            if (track != null) {
                completionTotals[track.id] = (completionTotals[track.id] ?: 0.0) + completion
                completionCounts[track.id] = (completionCounts[track.id] ?: 0) + 1
                if (weight > 0.0) trackWeights[track.id] = (trackWeights[track.id] ?: 0.0) + weight
                track.artistKeys().forEach { key ->
                    artistRaw[key] = (artistRaw[key] ?: 0.0) + weight
                }
                features.vector(track.id)?.forEach { (token, tokenWeight) ->
                    tokenRaw[token] = (tokenRaw[token] ?: 0.0) + weight * tokenWeight
                }
            }
            // 30 分钟内的相邻播放视为同一段会话，为前后两首互相累计共现权重。
            if (previousTrack != null && track != null) {
                val gap = record.startedAtMs - previousStartedAtMs
                if (gap in 0..RECENT_SESSION_MS) {
                    val pairRecency = exp(
                        -(input.nowMs - record.startedAtMs).coerceAtLeast(0L).toDouble() /
                            (7 * DAY_MS.toDouble()),
                    )
                    sessionRaw[track.id] = (sessionRaw[track.id] ?: 0.0) + previousWeight * pairRecency
                    sessionRaw[previousTrack.id] =
                        (sessionRaw[previousTrack.id] ?: 0.0) +
                        weight.coerceAtLeast(0.0) * pairRecency
                }
            }
            previousTrack = track
            previousStartedAtMs = record.startedAtMs
            previousWeight = weight.coerceAtLeast(0.0)
        }

        // 长期艺人统计补足历史截断前的口味，避免老曲目被历史窗口遗忘。
        val maxArtistListened = input.artistStats.maxOfOrNull { it.listenedMs } ?: 0L
        if (maxArtistListened > 0L) {
            for (stat in input.artistStats) {
                val key = artistKey(stat.name)
                if (key.isEmpty()) continue
                val value = ln(1.0 + stat.listenedMs) / ln(1.0 + maxArtistListened)
                artistRaw[key] = (artistRaw[key] ?: 0.0) + value * 0.6
            }
        }

        // 歌单成员权重来自被收听的曲目：高权重曲目所在的歌单给同歌单曲目带来共现分。
        val playlistRaw = HashMap<String, Double>()
        for (playlist in input.playlists) {
            val members = playlist.trackIds.mapNotNull { byId[it] }.distinctBy { it.id }
            if (members.size < 2) continue
            val strength = members.sumOf { trackWeights[it.id] ?: 0.0 }
            if (strength <= 0.0) continue
            val perMember = strength / ln(members.size + 1.0)
            for (member in members) {
                playlistRaw[member.id] = (playlistRaw[member.id] ?: 0.0) + perMember
            }
        }

        val skipPenalties = HashMap<String, Double>()
        for ((trackId, count) in completionCounts) {
            if (count < 2) continue
            val avg = (completionTotals[trackId] ?: 0.0) / count
            if (avg < 0.35) skipPenalties[trackId] = (0.35 - avg) * 2.4
        }

        return TasteProfile(
            artistAffinity = normalize(artistRaw),
            tokenAffinity = normalize(tokenRaw),
            playlistBias = normalize(playlistRaw),
            sessionBias = normalize(sessionRaw),
            skipPenalties = skipPenalties,
            maxPlay = input.tracks.maxOfOrNull { it.playCount } ?: 0,
            maxListened = input.tracks.maxOfOrNull { it.listenedMs } ?: 0L,
        )
    }

    private fun normalize(raw: Map<String, Double>): Map<String, Double> {
        if (raw.isEmpty()) return emptyMap()
        val peak = raw.values.maxOfOrNull { abs(it) } ?: 0.0
        if (peak <= 1e-9) return emptyMap()
        return raw.mapValues { (_, value) -> (value / peak).coerceIn(-1.0, 1.0) }
    }

    private fun Track.artistKeys(): Set<String> =
        artists.map { artistKey(it) }.filter { it.isNotEmpty() }.toSet()

    private data class TasteProfile(
        val artistAffinity: Map<String, Double>,
        val tokenAffinity: Map<String, Double>,
        val playlistBias: Map<String, Double>,
        val sessionBias: Map<String, Double>,
        val skipPenalties: Map<String, Double>,
        val maxPlay: Int,
        val maxListened: Long,
    ) {
        fun skipPenalty(trackId: String): Double = skipPenalties[trackId] ?: 0.0
    }

    /** 曲目标签向量与 IDF：genres、tags 与语种编码为带前缀的 token。 */
    private class FeatureSpace(tracks: List<Track>) {
        private val vectors: Map<String, Map<String, Double>>
        private val norms: Map<String, Double>

        init {
            val tokensById = tracks.associate { track -> track.id to tokensOf(track) }
            val documentFrequency = HashMap<String, Int>()
            for (tokens in tokensById.values) {
                tokens.forEach { token ->
                    documentFrequency[token] = (documentFrequency[token] ?: 0) + 1
                }
            }
            val idf = documentFrequency.mapValues { (_, df) ->
                ln((tracks.size + 1.0) / (df + 1.0)) + 1.0
            }
            vectors = tokensById.mapValues { (_, tokens) ->
                tokens.associateWith { token -> idf[token] ?: 1.0 }
            }
            norms = vectors.mapValues { (_, vector) ->
                sqrt(vector.values.sumOf { it * it }).coerceAtLeast(1e-6)
            }
        }

        fun vector(trackId: String): Map<String, Double>? = vectors[trackId]

        fun tokenSimilarity(aId: String, bId: String): Double {
            val a = vectors[aId] ?: return 0.0
            val b = vectors[bId] ?: return 0.0
            if (a.isEmpty() || b.isEmpty()) return 0.0
            val (small, large) = if (a.size <= b.size) a to b else b to a
            var dot = 0.0
            for ((token, weight) in small) {
                val other = large[token] ?: continue
                dot += weight * other
            }
            if (dot <= 0.0) return 0.0
            return (dot / ((norms[aId] ?: 1.0) * (norms[bId] ?: 1.0))).coerceIn(0.0, 1.0)
        }

        private fun tokensOf(track: Track): Set<String> {
            val tokens = LinkedHashSet<String>()
            track.genres.forEach { token ->
                val normalized = token.trim().lowercase()
                if (normalized.isNotEmpty()) tokens += "g:$normalized"
            }
            track.tags.forEach { token ->
                val normalized = token.trim().lowercase()
                if (normalized.isNotEmpty()) tokens += "t:$normalized"
            }
            val language = track.language.trim().lowercase()
            if (language.isNotEmpty()) tokens += "l:$language"
            return tokens
        }
    }
}
