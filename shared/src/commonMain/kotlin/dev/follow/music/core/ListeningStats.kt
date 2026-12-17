package dev.follow.music.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** 一天的收听时长。dayStartMs 是当地时区零点的毫秒时间戳。 */
data class DailyListening(
    val dayStartMs: Long,
    val listenedMs: Long,
)

/** 按艺人聚合的收听结果。 */
data class ArtistListening(
    val artist: String,
    val listenedMs: Long,
    val playCount: Int,
)

/** 按曲目聚合的收听结果。 */
data class TrackListening(
    val track: Track,
    val listenedMs: Long,
    val playCount: Int,
)

/** 最近播放的一条记录，已关联到曲目本体。 */
data class RecentPlay(
    val track: Track,
    val record: PlayRecord,
)

/**
 * 统计页的一次性聚合结果。
 *
 * 仅在曲库或播放记录变化时重新计算，界面不做二次遍历；
 * 时长按本地时区的日期划分，切换时区后按新时区重新划分。
 */
data class ListeningStats(
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val totalPlayedMs: Long = 0L,
    val totalPlayCount: Int = 0,
    val todayPlayedMs: Long = 0L,
    /** 最近七天，按时间升序，缺日补零。 */
    val daily: List<DailyListening> = emptyList(),
    val topArtists: List<ArtistListening> = emptyList(),
    val topTracks: List<TrackListening> = emptyList(),
    val recent: List<RecentPlay> = emptyList(),
    /** 截至今天连续有收听记录的天数。 */
    val streakDays: Int = 0,
    /** 最近十二周的热力图，每列七天，周一在首位，未来日期补零。 */
    val heatmap: List<List<DailyListening>> = emptyList(),
    /** 热力图窗口内的单日峰值，用于决定色阶。 */
    val heatmapPeakMs: Long = 0L,
) {
    val isEmpty: Boolean get() = trackCount == 0

    /** 今日时长相对近七天峰值的比例，用于条形图。 */
    val todayPeakRatio: Float
        get() {
            val peak = daily.maxOfOrNull { it.listenedMs } ?: 0L
            if (peak <= 0L) return 0f
            return (todayPlayedMs.toFloat() / peak).coerceIn(0f, 1f)
        }
}

private const val RECENT_LIMIT = 12
private const val TOP_LIMIT = 5
private const val DAILY_WINDOW = 7
private const val HEATMAP_WEEKS = 12

/** 聚合曲库与播放记录。nowMs 决定「今日」与最近七天的窗口。 */
fun listeningStats(
    tracks: List<Track>,
    history: List<PlayRecord>,
    nowMs: Long,
    zone: TimeZone = TimeZone.currentSystemDefault(),
): ListeningStats {
    // 占位曲目只有元数据、没有音频源，不计入曲库数量与艺人/曲目统计。
    val visibleTracks = tracks.filterNot { it.pendingSource }
    if (visibleTracks.isEmpty()) return ListeningStats()

    val byId = visibleTracks.associateBy { it.id }
    val today = Instant.fromEpochMilliseconds(nowMs).toLocalDateTime(zone).date

    val dailySlots = (DAILY_WINDOW - 1 downTo 0).map { offset ->
        dateStartMs(today.plusDays(-offset), zone)
    }

    val dailyTotals = HashMap<Long, Long>()
    for (record in history) {
        if (record.listenedMs <= 0L) continue
        val dayDate = Instant.fromEpochMilliseconds(record.startedAtMs).toLocalDateTime(zone).date
        val slot = dateStartMs(dayDate, zone)
        dailyTotals[slot] = (dailyTotals[slot] ?: 0L) + record.listenedMs
    }

    val daily = dailySlots.map { startMs -> DailyListening(startMs, dailyTotals[startMs] ?: 0L) }
    val todayStart = dateStartMs(today, zone)

    val heatmap = heatmapWeeks(today, zone) { date ->
        dailyTotals[dateStartMs(date, zone)] ?: 0L
    }

    // 合作曲按每位作者分别统计，把整串「A/B/C」当作一个艺人会使常听榜结果失真。
    val topArtists = visibleTracks
        .flatMap { track ->
            val names = track.artists.ifEmpty { listOf("未知艺人") }
            names.distinct().map { name -> name to track }
        }
        .groupBy({ it.first }, { it.second })
        .map { (artist, group) ->
            ArtistListening(
                artist = artist,
                listenedMs = group.sumOf { it.listenedMs },
                playCount = group.sumOf { it.playCount },
            )
        }
        .sortedWith(compareByDescending<ArtistListening> { it.listenedMs }.thenByDescending { it.playCount })
        .take(TOP_LIMIT)

    val topTracks = visibleTracks
        .filter { it.listenedMs > 0L || it.playCount > 0 }
        .sortedWith(compareByDescending<Track> { it.listenedMs }.thenByDescending { it.playCount })
        .take(TOP_LIMIT)
        .map { TrackListening(it, it.listenedMs, it.playCount) }

    val recent = history
        .asReversed()
        .mapNotNull { record -> byId[record.trackId]?.let { RecentPlay(it, record) } }
        .take(RECENT_LIMIT)

    return ListeningStats(
        trackCount = visibleTracks.size,
        totalDurationMs = visibleTracks.sumOf { it.durationMs },
        totalPlayedMs = visibleTracks.sumOf { it.listenedMs },
        totalPlayCount = visibleTracks.sumOf { it.playCount },
        todayPlayedMs = dailyTotals[todayStart] ?: 0L,
        daily = daily,
        topArtists = topArtists,
        topTracks = topTracks,
        recent = recent,
        streakDays = streakOf(history, today, zone),
        heatmap = heatmap,
        heatmapPeakMs = heatmap.flatten().maxOfOrNull { it.listenedMs } ?: 0L,
    )
}

/**
 * 生成按周对齐的热力图。
 *
 * 最后一列是今天所在的自然周，每列以周一开头；
 * 本周尚未到来的日期填零，使每列固定为七天。
 */
private fun heatmapWeeks(
    today: LocalDate,
    zone: TimeZone,
    listenedOn: (LocalDate) -> Long,
): List<List<DailyListening>> {
    val weekStart = today.minusDays(today.dayOfWeek.ordinal)
    return (HEATMAP_WEEKS - 1 downTo 0).map { back ->
        val columnStart = weekStart.minusDays(back * 7)
        (0..6).map { offset ->
            val date = columnStart.plusDays(offset)
            DailyListening(dateStartMs(date, zone), listenedOn(date))
        }
    }
}

/** 计算连续收听天数：从今天向前回溯，遇到没有收听记录的日期即停止。 */
private fun streakOf(history: List<PlayRecord>, today: LocalDate, zone: TimeZone): Int {
    if (history.isEmpty()) return 0

    val days = history
        .filter { it.listenedMs > 0L }
        .map { Instant.fromEpochMilliseconds(it.startedAtMs).toLocalDateTime(zone).date }
        .toHashSet()

    var streak = 0
    var cursor = today
    if (!days.contains(cursor)) {
        // 今天还没有收听记录时从昨天开始计算，避免清晨被判定为中断。
        cursor = cursor.minusDays(1)
    }
    while (days.contains(cursor)) {
        streak++
        cursor = cursor.minusDays(1)
    }
    return streak
}

private fun LocalDate.minusDays(days: Int): LocalDate = LocalDate.fromEpochDays((toEpochDays() - days).toInt())

private fun LocalDate.plusDays(days: Int): LocalDate = LocalDate.fromEpochDays((toEpochDays() + days).toInt())

private fun dateStartMs(date: LocalDate, zone: TimeZone): Long =
    date.atStartOfDayIn(zone).toEpochMilliseconds()
