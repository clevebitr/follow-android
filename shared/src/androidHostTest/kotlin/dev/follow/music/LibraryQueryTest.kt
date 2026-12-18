package dev.follow.music

import dev.follow.music.core.ArtistStat
import dev.follow.music.core.LibrarySort
import dev.follow.music.core.Track
import dev.follow.music.core.continueListeningTrack
import dev.follow.music.core.filterTracks
import dev.follow.music.core.recentlyAddedTracks
import dev.follow.music.core.resumePointMs
import dev.follow.music.core.sortTracks
import dev.follow.music.core.topListenedArtists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryQueryTest {

    private fun track(
        id: String,
        title: String,
        artist: String = "某艺人",
        album: String = "",
        durationMs: Long = 180_000L,
        addedAtMs: Long = 0L,
        resumePositionMs: Long = 0L,
        lastPlayedAtMs: Long = 0L,
        listenedMs: Long = 0L,
        playCount: Int = 0,
        pending: Boolean = false,
    ) = Track(
        id = id,
        bvid = null,
        pageUrl = "",
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        addedAtMs = addedAtMs,
        resumePositionMs = resumePositionMs,
        lastPlayedAtMs = lastPlayedAtMs,
        listenedMs = listenedMs,
        playCount = playCount,
        pendingSource = pending,
    )

    @Test
    fun emptyQueryKeepsTracks() {
        val tracks = listOf(track("1", "晴天"), track("2", "七里香"))

        assertEquals(tracks, filterTracks(tracks, "   "))
    }

    @Test
    fun queryMatchesTitleArtistAndAlbum() {
        val tracks = listOf(
            track("1", "晴天", artist = "周杰伦", album = "叶惠美"),
            track("2", "夜曲", artist = "周杰伦", album = "十一月的萧邦"),
            track("3", "Yellow", artist = "Coldplay", album = "Parachutes"),
        )

        assertEquals(listOf("1"), filterTracks(tracks, "晴天").map { it.id })
        assertEquals(listOf("1", "2"), filterTracks(tracks, "周杰伦").map { it.id })
        assertEquals(listOf("1"), filterTracks(tracks, "叶惠美").map { it.id })
        assertEquals(listOf("3"), filterTracks(tracks, "yellow").map { it.id })
    }

    @Test
    fun queryRequiresEveryKeyword() {
        val tracks = listOf(
            track("1", "晴天", artist = "周杰伦"),
            track("2", "晴天", artist = "某翻唱歌手"),
        )

        assertEquals(listOf("1"), filterTracks(tracks, "晴天 周杰伦").map { it.id })
        assertTrue(filterTracks(tracks, "晴天 不存在的艺人").isEmpty())
    }

    @Test
    fun sortByRecentPutsNewestFirst() {
        val tracks = listOf(
            track("1", "甲", addedAtMs = 100L),
            track("2", "乙", addedAtMs = 300L),
            track("3", "丙", addedAtMs = 200L),
        )

        assertEquals(listOf("2", "3", "1"), sortTracks(tracks, LibrarySort.Recent).map { it.id })
    }

    @Test
    fun sortByTitleIgnoresCaseAndKeepsStableOrder() {
        val tracks = listOf(
            track("1", "beta"),
            track("2", "Alpha"),
            track("3", "Gamma"),
            track("4", "alpha"),
        )

        val sorted = sortTracks(tracks, LibrarySort.Title)
        assertEquals(listOf("2", "4", "1", "3"), sorted.map { it.id })
    }

    @Test
    fun sortByArtistGroupsSameArtistAndLeavesBlankLast() {
        val tracks = listOf(
            track("1", "甲", artist = "Zed"),
            track("2", "a2", artist = "Amy", addedAtMs = 1L),
            track("3", "a3", artist = "Amy", addedAtMs = 2L),
            track("4", "丁", artist = ""),
        )

        val sorted = sortTracks(tracks, LibrarySort.Artist)
        assertEquals(listOf("2", "3", "1", "4"), sorted.map { it.id })
    }

    @Test
    fun sortByDurationIsAscending() {
        val tracks = listOf(
            track("1", "长", durationMs = 300_000L),
            track("2", "短", durationMs = 90_000L),
            track("3", "中", durationMs = 180_000L),
        )

        assertEquals(listOf("2", "3", "1"), sortTracks(tracks, LibrarySort.Duration).map { it.id })
    }

    @Test
    fun resumePointDropsShortAndFinishedPositions() {
        assertEquals(0L, resumePointMs(track("1", "短", durationMs = 200_000L, resumePositionMs = 2_000L)))
        assertEquals(0L, resumePointMs(track("2", "尾声", durationMs = 200_000L, resumePositionMs = 197_000L)))
        assertEquals(60_000L, resumePointMs(track("3", "正常", durationMs = 200_000L, resumePositionMs = 60_000L)))
    }

    @Test
    fun continueListeningPicksMostRecentResumableTrack() {
        val tracks = listOf(
            track("1", "刚刚停", resumePositionMs = 60_000L, lastPlayedAtMs = 500L),
            track("2", "更早停", resumePositionMs = 60_000L, lastPlayedAtMs = 100L),
            track("3", "太短", resumePositionMs = 1_000L, lastPlayedAtMs = 900L),
            track("4", "占位", resumePositionMs = 60_000L, lastPlayedAtMs = 1_000L, pending = true),
        )

        assertEquals("1", continueListeningTrack(tracks)?.id)
    }

    @Test
    fun continueListeningIsNullWithoutResumableTrack() {
        val tracks = listOf(
            track("1", "刚加入", resumePositionMs = 0L, lastPlayedAtMs = 500L),
            track("2", "太短", resumePositionMs = 1_000L, lastPlayedAtMs = 500L),
        )

        assertNull(continueListeningTrack(tracks))
    }

    @Test
    fun recentlyAddedSkipsPendingAndRespectsLimit() {
        val tracks = listOf(
            track("1", "甲", addedAtMs = 100L),
            track("2", "乙", addedAtMs = 300L),
            track("3", "丙", addedAtMs = 200L),
            track("4", "占位", addedAtMs = 900L, pending = true),
        )

        assertEquals(listOf("2", "3"), recentlyAddedTracks(tracks, limit = 2).map { it.id })
    }

    @Test
    fun topArtistsRankByListenedTimeAndSkipSilent() {
        val stats = listOf(
            ArtistStat(name = "甲", listenedMs = 1_000L, playCount = 3),
            ArtistStat(name = "乙", listenedMs = 5_000L, playCount = 1),
            ArtistStat(name = "丙", listenedMs = 0L, playCount = 0),
            ArtistStat(name = "丁", listenedMs = 1_000L, playCount = 5),
        )

        val ranked = topListenedArtists(stats, limit = 3)
        assertEquals(listOf("乙", "丁", "甲"), ranked.map { it.name })
    }
}
