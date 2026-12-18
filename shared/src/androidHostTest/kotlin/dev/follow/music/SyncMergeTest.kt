package dev.follow.music

import dev.follow.music.core.ArtistStat
import dev.follow.music.core.PlayRecord
import dev.follow.music.core.Playlist
import dev.follow.music.core.SyncedTrackStats
import dev.follow.music.core.SyncPayload
import dev.follow.music.core.Track
import dev.follow.music.core.mergePayloads
import dev.follow.music.core.mergeSyncPayload
import dev.follow.music.core.requireSupportedVersion
import dev.follow.music.core.syncPayloadOf
import dev.follow.music.data.WebDavConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 同步载荷合并规则的测试：统计取较大值、歌单取并集、记录去重。 */
class SyncMergeTest {

    private fun track(
        id: String,
        playCount: Int = 0,
        listenedMs: Long = 0L,
        firstPlayedAtMs: Long = 0L,
        lastPlayedAtMs: Long = 0L,
        lyricOffsetMs: Long = 0L,
    ): Track = Track(
        id = id,
        bvid = null,
        pageUrl = "https://www.bilibili.com/video/$id",
        title = "曲目 $id",
        artist = "艺人",
        playCount = playCount,
        listenedMs = listenedMs,
        firstPlayedAtMs = firstPlayedAtMs,
        lastPlayedAtMs = lastPlayedAtMs,
        lyricOffsetMs = lyricOffsetMs,
    )

    @Test
    fun artistStatsMergeTakesLargerTotalsAndEarlierFirstListen() {
        val local = listOf(ArtistStat(name = "周杰伦", listenedMs = 60_000L, playCount = 2, firstListenedAtMs = 500L, lastListenedAtMs = 800L))
        val remote = SyncPayload(
            artists = listOf(
                ArtistStat(name = "周杰伦", listenedMs = 90_000L, playCount = 3, firstListenedAtMs = 300L, lastListenedAtMs = 600L),
                ArtistStat(name = "温岚", listenedMs = 10_000L, playCount = 1, firstListenedAtMs = 400L),
            ),
        )

        val merged = mergeSyncPayload(emptyList(), emptyList(), emptyList(), remote, historyLimit = 300, localArtists = local)
        val jay = merged.artists.first { it.name == "周杰伦" }

        assertEquals(90_000L, jay.listenedMs)
        assertEquals(3, jay.playCount)
        assertEquals(300L, jay.firstListenedAtMs)
        assertEquals(800L, jay.lastListenedAtMs)
        assertEquals(setOf("周杰伦", "温岚"), merged.artists.map { it.name }.toSet())
    }

    @Test
    fun payloadCarriesArtistStats() {
        val payload = syncPayloadOf(
            tracks = emptyList(),
            playlists = emptyList(),
            history = emptyList(),
            nowMs = 1L,
            artistStats = listOf(ArtistStat(name = "周杰伦", listenedMs = 1000L)),
        )

        assertEquals(1, payload.artists.size)
        assertEquals(1000L, payload.artists.single().listenedMs)
        assertEquals(SyncPayload.SYNC_VERSION, payload.version)
    }

    @Test
    fun statsTakeLargerValueInsteadOfSumming() {
        val local = listOf(track("a", playCount = 5, listenedMs = 60_000L, firstPlayedAtMs = 200L, lastPlayedAtMs = 900L))
        val remote = SyncPayload(
            tracks = listOf(
                SyncedTrackStats(id = "a", playCount = 8, listenedMs = 90_000L, firstPlayedAtMs = 100L, lastPlayedAtMs = 500L),
            ),
        )

        val merged = mergeSyncPayload(local, emptyList(), emptyList(), remote, historyLimit = 300).tracks.single()

        assertEquals(8, merged.playCount)
        assertEquals(90_000L, merged.listenedMs)
        assertEquals(100L, merged.firstPlayedAtMs, "首次收听取更早的一侧")
        assertEquals(900L, merged.lastPlayedAtMs, "最近播放取更晚的一侧")
    }

    @Test
    fun localLyricOffsetWinsWhenPresent() {
        val local = listOf(track("a", lyricOffsetMs = -200L))
        val remote = SyncPayload(tracks = listOf(SyncedTrackStats(id = "a", lyricOffsetMs = 800L)))

        val merged = mergeSyncPayload(local, emptyList(), emptyList(), remote, historyLimit = 300).tracks.single()

        assertEquals(-200L, merged.lyricOffsetMs)
    }

    @Test
    fun remoteLyricOffsetFillsEmptyLocal() {
        val local = listOf(track("a"))
        val remote = SyncPayload(tracks = listOf(SyncedTrackStats(id = "a", lyricOffsetMs = 800L)))

        val merged = mergeSyncPayload(local, emptyList(), emptyList(), remote, historyLimit = 300).tracks.single()

        assertEquals(800L, merged.lyricOffsetMs)
    }

    @Test
    fun unknownRemoteTrackIsIgnored() {
        val local = listOf(track("a"))
        val remote = SyncPayload(tracks = listOf(SyncedTrackStats(id = "gone", playCount = 3)))

        val merged = mergeSyncPayload(local, emptyList(), emptyList(), remote, historyLimit = 300)

        assertEquals(1, merged.tracks.size)
        assertEquals(0, merged.tracks.single().playCount)
    }

    @Test
    fun playlistsMergeTrackIdsAndKeepLocalName() {
        val local = listOf(Playlist(id = "p1", name = "本地名字", trackIds = listOf("a", "b"), createdAtMs = 10L))
        val remote = SyncPayload(
            playlists = listOf(
                Playlist(id = "p1", name = "远端名字", trackIds = listOf("b", "c"), createdAtMs = 10L),
                Playlist(id = "p2", name = "远端独有", trackIds = listOf("d"), createdAtMs = 20L),
            ),
        )

        val merged = mergeSyncPayload(emptyList(), local, emptyList(), remote, historyLimit = 300)

        assertEquals(2, merged.playlists.size)
        val first = merged.playlists.first { it.id == "p1" }
        assertEquals("本地名字", first.name)
        assertEquals(listOf("a", "b", "c"), first.trackIds)
    }

    @Test
    fun playlistDescriptionAndCoverKeepLocalWhenPresent() {
        val local = listOf(
            Playlist(
                id = "p1",
                name = "本地",
                createdAtMs = 10L,
                description = "手写简介",
                coverUrl = "https://local/cover.jpg",
                listenedMs = 5_000L,
            ),
            Playlist(id = "p2", name = "空简介", createdAtMs = 20L),
        )
        val remote = SyncPayload(
            playlists = listOf(
                Playlist(
                    id = "p1",
                    name = "远端",
                    createdAtMs = 10L,
                    description = "远端简介",
                    coverUrl = "https://remote/cover.jpg",
                    listenedMs = 9_000L,
                ),
                Playlist(
                    id = "p2",
                    name = "空简介",
                    createdAtMs = 20L,
                    description = "远端补的简介",
                    coverUrl = "https://remote/p2.jpg",
                    listenedMs = 400L,
                ),
            ),
        )

        val merged = mergeSyncPayload(emptyList(), local, emptyList(), remote, historyLimit = 300)

        val first = merged.playlists.first { it.id == "p1" }
        assertEquals("手写简介", first.description, "本机有简介时不被远端冲掉")
        assertEquals("https://local/cover.jpg", first.coverUrl)
        assertEquals(9_000L, first.listenedMs, "歌单时长取较大值而不是相加")

        val second = merged.playlists.first { it.id == "p2" }
        assertEquals("远端补的简介", second.description)
        assertEquals("https://remote/p2.jpg", second.coverUrl)
        assertEquals(400L, second.listenedMs)
    }

    @Test
    fun duplicatedHistoryKeepsLongerListenedTime() {
        val local = listOf(PlayRecord("a", 100L, listenedMs = 30_000L))
        val remote = SyncPayload(history = listOf(PlayRecord("a", 100L, listenedMs = 45_000L)))

        val merged = mergeSyncPayload(emptyList(), emptyList(), local, remote, historyLimit = 300)

        assertEquals(45_000L, merged.history.single().listenedMs)
    }

    @Test
    fun historyDeduplicatesAndTrims() {
        val local = listOf(PlayRecord("a", 100L), PlayRecord("a", 200L))
        val remote = SyncPayload(
            history = listOf(
                PlayRecord("a", 100L),
                PlayRecord("b", 150L),
                PlayRecord("c", 500L),
            ),
        )

        val merged = mergeSyncPayload(emptyList(), emptyList(), local, remote, historyLimit = 3)

        // 去重后共有四条记录，按时间只保留最近三条。
        assertEquals(3, merged.history.size)
        assertEquals(listOf(150L, 200L, 500L), merged.history.map { it.startedAtMs })
    }

    @Test
    fun payloadRoundTripKeepsStatistics() {
        val tracks = listOf(track("a", playCount = 2, listenedMs = 1_000L, firstPlayedAtMs = 5L, lyricOffsetMs = 30L))

        val payload = syncPayloadOf(tracks, emptyList(), emptyList(), nowMs = 999L)

        assertEquals(999L, payload.updatedAtMs)
        assertEquals(2, payload.tracks.single().playCount)
        assertEquals(30L, payload.tracks.single().lyricOffsetMs)
    }

    @Test
    fun uploadMergeKeepsRemoteOnlyTrackStats() {
        val local = SyncPayload(
            updatedAtMs = 500L,
            tracks = listOf(SyncedTrackStats(id = "a", playCount = 5, listenedMs = 60_000L)),
            playlists = listOf(Playlist(id = "p1", name = "本地", trackIds = listOf("a"), createdAtMs = 10L)),
            history = listOf(PlayRecord("a", 100L)),
            artists = listOf(ArtistStat(name = "周杰伦", listenedMs = 60_000L, playCount = 2)),
        )
        val remote = SyncPayload(
            updatedAtMs = 100L,
            tracks = listOf(
                SyncedTrackStats(id = "a", playCount = 8, listenedMs = 30_000L, firstPlayedAtMs = 20L),
                SyncedTrackStats(id = "gone", playCount = 3, listenedMs = 9_000L),
            ),
            playlists = listOf(
                Playlist(id = "p1", name = "远端", trackIds = listOf("a", "gone"), createdAtMs = 10L),
            ),
            history = listOf(PlayRecord("a", 100L), PlayRecord("b", 300L)),
            artists = listOf(ArtistStat(name = "温岚", listenedMs = 5_000L)),
        )

        val merged = mergePayloads(local, remote, historyLimit = 300)

        assertEquals(500L, merged.updatedAtMs)
        val a = merged.tracks.first { it.id == "a" }
        assertEquals(8, a.playCount)
        assertEquals(60_000L, a.listenedMs)
        assertEquals(20L, a.firstPlayedAtMs)
        assertEquals(3, merged.tracks.first { it.id == "gone" }.playCount)
        assertEquals("本地", merged.playlists.single().name)
        assertEquals(listOf("a", "gone"), merged.playlists.single().trackIds)
        assertEquals(setOf("周杰伦", "温岚"), merged.artists.map { it.name }.toSet())
        assertEquals(listOf(100L, 300L), merged.history.map { it.startedAtMs })
    }

    @Test
    fun newerRemoteVersionIsRejected() {
        assertFailsWith<IllegalStateException> {
            requireSupportedVersion(SyncPayload(version = SyncPayload.SYNC_VERSION + 1))
        }
    }

    @Test
    fun webDavAddressGetsSchemeAndTrimmedSlash() {
        assertEquals(
            "https://dav.example.com/dav",
            WebDavConfig(baseUrl = " dav.example.com/dav/ ").normalizedUrl,
        )
        assertEquals(
            "http://192.168.1.5:5005/dav",
            WebDavConfig(baseUrl = "http://192.168.1.5:5005/dav/").normalizedUrl,
        )
    }
}
