package dev.follow.music

import dev.follow.music.core.ArtistRef
import dev.follow.music.core.ArtistStat
import dev.follow.music.core.ChartEntry
import dev.follow.music.core.IMAGE_CACHE_TTL_MS
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.Track
import dev.follow.music.core.artistKey
import dev.follow.music.core.imageUrlFor
import dev.follow.music.core.matchLocalTrack
import dev.follow.music.core.statFor
import dev.follow.music.core.topListenTrackForArtist
import dev.follow.music.data.RemoteCatalogStore
import dev.follow.music.lyrics.LYRIC_CACHE_TTL_MS
import dev.follow.music.lyrics.isLyricCacheFresh
import dev.follow.music.net.NeteaseCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArtistCatalogTest {

    @Test
    fun albumIdPrefersExactNameAndMatchingArtist() {
        val candidates = listOf(
            Triple(1L, "范特西 - 翻唱合集", listOf("某翻唱歌手")),
            Triple(2L, "范特西", listOf("周杰伦")),
            Triple(3L, "范特西", listOf("其他歌手")),
        )

        assertEquals(2L, NeteaseCatalog.pickAlbumId(candidates, "周杰伦", "范特西"))
    }

    @Test
    fun albumIdRejectsPartialNameWithoutMatchingArtist() {
        val candidates = listOf(
            Triple(1L, "范特西 - 流行Pop x 周杰伦 Type Beat", listOf("YKFireVibes")),
        )

        assertNull(NeteaseCatalog.pickAlbumId(candidates, "周杰伦", "范特西"))
    }

    @Test
    fun albumIdMatchesArtistInsideLongerName() {
        val candidates = listOf(
            Triple(7L, "范特西", listOf("周杰伦 / 方文山")),
        )

        assertEquals(7L, NeteaseCatalog.pickAlbumId(candidates, "方文山", "范特西"))
    }

    @Test
    fun remoteSongMatchesLocalTrackByTitleAndArtist() {
        val tracks = listOf(
            Track(
                id = "t1",
                bvid = "BV1",
                pageUrl = "https://www.bilibili.com/video/BV1",
                title = "夜に駆ける",
                artist = "YOASOBI",
            ),
        )
        val song = RemoteSong(
            id = 100L,
            title = "夜に駆ける",
            artists = listOf(ArtistRef(1L, "YOASOBI")),
        )
        val other = song.copy(id = 101L, title = "完全不同的歌名")

        assertEquals(tracks[0], matchLocalTrack(tracks, song))
        // 标题不一致时不匹配；艺人字段只作为优先匹配项，不是必需条件，与榜单匹配规则相同。
        assertNull(matchLocalTrack(tracks, other))
    }

    @Test
    fun chartEntrySplitsArtistStringWhenApiHasNoArtistList() {
        val entry = ChartEntry(rank = 1, title = "歌", artist = "周杰伦/温岚")

        assertEquals(listOf("周杰伦", "温岚"), entry.artistRefs.map { it.name })
    }

    @Test
    fun catalogCacheFreshnessFollowsTtl() {
        val now = 1_000_000_000L
        assertFalse(RemoteCatalogStore.isFresh(0L, now))
        assertTrue(RemoteCatalogStore.isFresh(now - 1L, now))
        assertTrue(RemoteCatalogStore.isFresh(now, now))
        assertTrue(RemoteCatalogStore.isFresh(now - RemoteCatalogStore.TTL_MS, now))
        assertFalse(RemoteCatalogStore.isFresh(now - RemoteCatalogStore.TTL_MS - 1L, now))
        // 写入时间晚于当前时间（系统时钟被调慢）时仍视为有效。
        assertTrue(RemoteCatalogStore.isFresh(now + 60_000L, now))
    }

    @Test
    fun artistKeyIgnoresCaseAndWhitespace() {
        assertEquals("jay chou", artistKey("  Jay   Chou "))
        assertEquals(artistKey("周杰伦"), artistKey(" 周杰伦 "))
    }

    @Test
    fun artistStatLookupMatchesByKey() {
        val stats = listOf(ArtistStat(name = "Jay Chou", listenedMs = 9000L))

        assertEquals(9000L, stats.statFor(" jay  chou ")?.listenedMs)
        assertNull(stats.statFor("别人"))
    }

    @Test
    fun topListenTrackPicksMostListenedOfArtist() {
        fun track(id: String, artist: String, listenedMs: Long, playCount: Int) = Track(
            id = id,
            bvid = null,
            pageUrl = "https://www.bilibili.com/video/$id",
            title = "歌 $id",
            artist = artist,
            listenedMs = listenedMs,
            playCount = playCount,
        )

        val tracks = listOf(
            track("a", "周杰伦/温岚", listenedMs = 60_000L, playCount = 2),
            track("b", "周杰伦", listenedMs = 30_000L, playCount = 9),
            track("c", "别人", listenedMs = 999_000L, playCount = 99),
            track("d", "温岚", listenedMs = 0L, playCount = 0),
        )

        assertEquals("a", topListenTrackForArtist(tracks, "周杰伦")?.id)
        assertEquals("a", topListenTrackForArtist(tracks, "温岚")?.id)
        assertNull(topListenTrackForArtist(tracks, "不存在的人"))
    }

    @Test
    fun lyricCacheFreshnessFollowsTtl() {
        val now = 5_000_000_000L
        assertFalse(isLyricCacheFresh(0L, now), "旧缓存没有写入时间，按已过期处理")
        assertTrue(isLyricCacheFresh(now - LYRIC_CACHE_TTL_MS, now))
        assertFalse(isLyricCacheFresh(now - LYRIC_CACHE_TTL_MS - 1L, now))
    }

    @Test
    fun imageUrlResizesNeteaseAndCarriesWeeklyVersion() {
        val now = 3 * IMAGE_CACHE_TTL_MS + 10L

        assertEquals(
            "https://p1.music.126.net/a.jpg?param=160y160&ttl=3",
            imageUrlFor("http://p1.music.126.net/a.jpg", 160, nowMs = now),
        )
        assertEquals(
            "https://p1.music.126.net/a.jpg?ttl=3",
            imageUrlFor("http://p1.music.126.net/a.jpg", null, nowMs = now),
        )
        assertEquals(
            "https://i0.hdslb.com/a.jpg?ttl=3",
            imageUrlFor("https://i0.hdslb.com/a.jpg", 160, nowMs = now),
        )
        assertEquals(
            "https://p1.music.126.net/a.jpg?param=640y640&ttl=3",
            imageUrlFor("https://p1.music.126.net/a.jpg?param=640y640", 160, nowMs = now),
        )
        assertNull(imageUrlFor("  "))
    }
}
