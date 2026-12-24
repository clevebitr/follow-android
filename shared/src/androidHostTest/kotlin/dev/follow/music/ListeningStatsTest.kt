package dev.follow.music

import dev.follow.music.core.PlayRecord
import dev.follow.music.core.Track
import dev.follow.music.core.listeningStats
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** 收听统计聚合函数的测试：按日期分桶、连续天数与排行计算。 */
class ListeningStatsTest {

    private val zone = TimeZone.of("Asia/Shanghai")

    @Test
    fun 记录按本地时区分到对应日期() {
        val tracks = listOf(track("t1"))
        val history = listOf(
            record("t1", "2026-01-01T20:00:00+08:00", listenedMs = 120_000L),
            record("t1", "2026-01-02T09:00:00+08:00", listenedMs = 60_000L),
        )

        val stats = listeningStats(tracks, history, ms("2026-01-02T10:00:00+08:00"), zone)

        assertEquals(7, stats.daily.size)
        assertEquals(60_000L, stats.daily.last().listenedMs)
        assertEquals(120_000L, stats.daily[stats.daily.lastIndex - 1].listenedMs)
        assertEquals(60_000L, stats.todayPlayedMs)
        assertEquals(0.5f, stats.todayPeakRatio)
    }

    @Test
    fun 连续天数从今天往回数() {
        val tracks = listOf(track("t1"))
        val history = listOf(
            record("t1", "2025-12-31T22:00:00+08:00", listenedMs = 30_000L),
            record("t1", "2026-01-01T22:00:00+08:00", listenedMs = 30_000L),
            record("t1", "2026-01-02T09:00:00+08:00", listenedMs = 30_000L),
        )

        assertEquals(3, listeningStats(tracks, history, ms("2026-01-02T10:00:00+08:00"), zone).streakDays)
    }

    @Test
    fun 今天没有记录时连续天数从昨天算起() {
        val tracks = listOf(track("t1"))
        val history = listOf(
            record("t1", "2026-01-01T22:00:00+08:00", listenedMs = 30_000L),
        )

        assertEquals(1, listeningStats(tracks, history, ms("2026-01-02T10:00:00+08:00"), zone).streakDays)
    }

    @Test
    fun 常听曲目按时长排序且过滤零收听() {
        val tracks = listOf(
            track("t1", listenedMs = 60_000L, playCount = 1),
            track("t2", listenedMs = 300_000L, playCount = 2),
            track("t3"),
        )

        val stats = listeningStats(tracks, emptyList(), ms("2026-01-02T10:00:00+08:00"), zone)

        assertEquals(listOf("t2", "t1"), stats.topTracks.map { it.track.id })
        assertEquals(3, stats.totalPlayCount)
    }

    @Test
    fun 最近播放跳过已删除曲目() {
        val tracks = listOf(track("t1"))
        val history = listOf(
            record("gone", "2026-01-02T09:00:00+08:00", listenedMs = 10_000L),
            record("t1", "2026-01-02T09:30:00+08:00", listenedMs = 10_000L),
        )

        val stats = listeningStats(tracks, history, ms("2026-01-02T10:00:00+08:00"), zone)

        assertEquals(1, stats.recent.size)
        assertEquals("t1", stats.recent.first().track.id)
        assertTrue(stats.daily.isNotEmpty())
    }

    @Test
    fun 热力图按五十二周对齐且末列是本周() {
        val tracks = listOf(track("t1"))
        val history = listOf(
            record("t1", "2026-01-02T09:00:00+08:00", listenedMs = 60_000L),
        )

        val stats = listeningStats(tracks, history, ms("2026-01-02T10:00:00+08:00"), zone)

        assertEquals(52, stats.heatmap.size)
        assertTrue(stats.heatmap.all { it.size == 7 })
        // 本周从周一 12-29 开始，2026-01-02 是周五，因此位于第五格。
        assertEquals(60_000L, stats.heatmap.last()[4].listenedMs)
        assertEquals(0L, stats.heatmap.last()[5].listenedMs)
    }

    @Test
    fun 空曲库返回空统计() {
        val stats = listeningStats(emptyList(), emptyList(), ms("2026-01-02T10:00:00+08:00"), zone)

        assertTrue(stats.isEmpty)
        assertEquals(0L, stats.totalPlayedMs)
    }

    private fun track(
        id: String,
        artist: String = "某位 UP 主",
        listenedMs: Long = 0L,
        playCount: Int = 0,
    ): Track = Track(
        id = id,
        bvid = null,
        pageUrl = "https://www.bilibili.com/video/$id",
        title = "曲目 $id",
        artist = artist,
        durationMs = 200_000L,
        listenedMs = listenedMs,
        playCount = playCount,
    )

    private fun record(trackId: String, at: String, listenedMs: Long): PlayRecord =
        PlayRecord(trackId = trackId, startedAtMs = ms(at), listenedMs = listenedMs)

    private fun ms(text: String): Long = Instant.parse(text).toEpochMilliseconds()
}
