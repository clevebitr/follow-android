package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 曲目排序方式。 */
@Serializable
enum class LibrarySort(val label: String) {
    Recent("最近添加"),
    Title("名称"),
    Artist("艺人"),
    Duration("时长"),
    ;

    companion object {
        val Default = Recent
    }
}

/** 首页聚合块每组最多展示的条目数。 */
const val HomeSectionLimit = 10

/** 续播点下限：位置小于该值时视为未暂停过，从头开始播放。 */
private const val ResumeMinMs = 3_000L

/** 续播点距结尾的余量：位置距结尾小于该值时不提供续播。 */
private const val ResumeTailMs = 5_000L

/**
 * 曲目可用的续播位置；位置不足三秒或距结尾不足五秒时返回 0。
 *
 * 判断规则只写在这里，续播入口与「继续收听」聚合共用同一份结果。
 */
fun resumePointMs(track: Track): Long {
    val position = track.resumePositionMs
    if (position < ResumeMinMs) return 0L
    val duration = track.durationMs
    if (duration > 0 && position > duration - ResumeTailMs) return 0L
    return position
}

/** 规范化关键词：去掉首尾空白、转为小写并合并连续空白。 */
private fun normalizeQuery(raw: String): String =
    raw.trim().lowercase().replace(WhitespaceRun, " ")

private val WhitespaceRun = Regex("""\s+""")

/**
 * 按关键词过滤曲目。
 *
 * 关键词按空白拆分为多个词，全部命中才保留；每个词在标题、艺人或专辑任一处出现即可。
 * 关键词为空时原样返回，调用方无需单独处理空输入。
 */
fun filterTracks(tracks: List<Track>, query: String): List<Track> {
    val normalized = normalizeQuery(query)
    if (normalized.isEmpty()) return tracks
    val keywords = normalized.split(' ').filter { it.isNotEmpty() }
    if (keywords.isEmpty()) return tracks
    return tracks.filter { track ->
        val haystack = buildString {
            append(track.title.lowercase())
            append(' ')
            append(track.displayArtist.lowercase())
            append(' ')
            append(track.album.lowercase())
        }
        keywords.all { haystack.contains(it) }
    }
}

/**
 * 按指定方式排序曲目。
 *
 * 最近添加按加入时间倒序，其余按升序；排序稳定，同名条目保持原有相对顺序。
 */
fun sortTracks(tracks: List<Track>, sort: LibrarySort): List<Track> = when (sort) {
    LibrarySort.Recent -> tracks.sortedByDescending { it.addedAtMs }
    LibrarySort.Title -> tracks.sortedWith(
        compareBy({ it.title.lowercase() }, { it.displayArtist.lowercase() }),
    )
    LibrarySort.Artist -> tracks.sortedWith(
        compareBy({ it.artistSortKey() }, { it.title.lowercase() }),
    )
    LibrarySort.Duration -> tracks.sortedBy { it.durationMs }
}

/** 艺人排序键：没有艺人的曲目排在末尾，其余按规范化后的艺人名比较。 */
private fun Track.artistSortKey(): String =
    displayArtist.takeIf { it.isNotBlank() }?.let { artistKey(it) }?.let { "0$it" } ?: "1"

/**
 * 「继续收听」的目标：有可用续播点且最近播放过的曲目。
 *
 * 占位曲目没有音频源，不参与筛选；没有可用续播点时返回 null，调用方不渲染该区块。
 */
fun continueListeningTrack(tracks: List<Track>): Track? =
    tracks
        .asSequence()
        .filterNot { it.pendingSource }
        .filter { resumePointMs(it) > 0L }
        .maxWithOrNull(
            compareBy<Track> { it.lastPlayedAtMs }.thenBy { resumePointMs(it) },
        )

/** 「最近添加」：按加入时间倒序取前 [limit] 首，占位曲目不参与筛选。 */
fun recentlyAddedTracks(tracks: List<Track>, limit: Int = HomeSectionLimit): List<Track> =
    tracks
        .asSequence()
        .filterNot { it.pendingSource }
        .sortedByDescending { it.addedAtMs }
        .take(limit)
        .toList()

/** 「常听艺人」：按累计收听时长取前 [limit] 位，没有收听记录的艺人不包含在内。 */
fun topListenedArtists(artistStats: List<ArtistStat>, limit: Int = HomeSectionLimit): List<ArtistStat> =
    artistStats
        .filter { it.listenedMs > 0L || it.playCount > 0 }
        .sortedWith(compareByDescending<ArtistStat> { it.listenedMs }.thenByDescending { it.playCount })
        .take(limit)
