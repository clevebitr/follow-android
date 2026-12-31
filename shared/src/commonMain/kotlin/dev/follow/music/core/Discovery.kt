package dev.follow.music.core

import kotlin.math.ln

/** 发现页的一条新歌候选，来自网易云元数据接口。 */
data class DiscoveryEntry(
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val artists: List<ArtistRef> = emptyList(),
    val albumId: Long? = null,
    /** 推荐原因，显示在条目与操作面板上。 */
    val reason: String = "",
) {
    /** 可点击的艺人引用；接口没有给出拆分结果时按分隔符解析。 */
    val artistRefs: List<ArtistRef>
        get() = artists.ifEmpty { ArtistNames.parse(artist).map { ArtistRef(name = it) } }
}

/** 一次发现新歌搜索的关键词与推荐原因。 */
data class DiscoveryQuery(
    val term: String,
    val reason: String,
)

// 发现新歌只取元数据，播放需跳转哔哩哔哩搜索
// agents see: .agents/memories/codes/core-Discovery.md#查询与候选筛选
/**
 * 根据常听艺人与曲风、标签生成发现新歌的搜索关键词。
 *
 * 优先取累计收听最高的艺人，再取播放权重最高的标签与曲风叶子名；
 * 曲库很小时按已有曲目的标签兜底，没有任何元数据时回退到常见曲风。
 */
fun discoveryQueries(
    tracks: List<Track>,
    artistStats: List<ArtistStat>,
    limit: Int = 4,
): List<DiscoveryQuery> {
    if (limit <= 0) return emptyList()
    val queries = LinkedHashMap<String, DiscoveryQuery>()
    fun add(term: String, reason: String) {
        val normalized = term.trim()
        if (normalized.isEmpty() || normalized in queries) return
        queries[normalized] = DiscoveryQuery(normalized, reason)
    }

    val topArtists = artistStats
        .filter { it.name.isNotBlank() && (it.listenedMs > 0L || it.playCount > 0) }
        .sortedWith(compareByDescending<ArtistStat> { it.listenedMs }.thenByDescending { it.playCount })
        .take(2)
    for (stat in topArtists) {
        add(stat.name, "因为你常听 ${stat.name.trim()}")
    }

    val tokenWeights = LinkedHashMap<String, Double>()
    for (track in tracks.playableOnly()) {
        val weight = 1.0 + track.playCount +
            ln(1.0 + track.listenedMs.coerceAtLeast(0L)) / 4.0
        if (weight <= 1.0) continue
        track.tags.forEach { tag ->
            val keyword = tag.trim()
            if (keyword.isNotEmpty()) tokenWeights[keyword] = (tokenWeights[keyword] ?: 0.0) + weight * 1.2
        }
        track.genres.forEach { genre ->
            val full = genre.trim()
            if (full.isNotEmpty()) {
                tokenWeights[full] = (tokenWeights[full] ?: 0.0) + weight
            }
            val leaf = full.substringAfterLast('-').trim()
            if (leaf.isNotEmpty() && leaf != full) {
                tokenWeights[leaf] = (tokenWeights[leaf] ?: 0.0) + weight * 0.8
            }
        }
    }
    tokenWeights.entries
        .sortedByDescending { it.value }
        .asSequence()
        .map { it.key }
        .filter { keyword ->
            // 避免与艺人搜索重复，也避免把太长或过短的异常标签当成搜索词。
            keyword.length in 2..16 && topArtists.none { keyword.equals(it.name.trim(), ignoreCase = true) }
        }
        .take(2)
        .forEach { keyword -> add(keyword, "根据你的「$keyword」口味") }

    if (queries.isEmpty()) {
        val seed = tracks.playableOnly().firstOrNull()
        val fallback = seed?.tags?.firstOrNull { it.isNotBlank() }
            ?: seed?.genres?.firstOrNull { it.isNotBlank() }?.substringAfterLast('-')
            ?: "华语流行"
        add(fallback, "热门新歌")
    }
    return queries.values.take(limit)
}

/**
 * 合并并筛选发现候选：排除曲库中已有的同名曲目，按标题去重后截取上限。
 *
 * 候选顺序保持来源查询的先后顺序，因此常听艺人相关的结果优先展示。
 */
fun selectDiscoveryEntries(
    localTracks: List<Track>,
    candidates: List<DiscoveryEntry>,
    limit: Int = 16,
): List<DiscoveryEntry> {
    if (limit <= 0) return emptyList()
    val localTitles = localTracks.playableOnly()
        .map { normalizeMatchText(it.title) }
        .filter { it.isNotEmpty() }
        .toSet()
    val seen = HashSet<String>()
    val result = ArrayList<DiscoveryEntry>(limit)
    for (candidate in candidates) {
        val title = candidate.title.trim()
        if (title.isEmpty()) continue
        val normalizedTitle = normalizeMatchText(title)
        if (normalizedTitle.isEmpty() || normalizedTitle in localTitles) continue
        val normalizedArtist = normalizeMatchText(candidate.artists.firstOrNull()?.name ?: candidate.artist)
        val key = "$normalizedTitle|$normalizedArtist"
        if (!seen.add(key)) continue
        result += candidate
        if (result.size >= limit) break
    }
    return result
}
