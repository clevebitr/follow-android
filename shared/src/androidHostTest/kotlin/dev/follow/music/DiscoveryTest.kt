package dev.follow.music

import dev.follow.music.core.ArtistStat
import dev.follow.music.core.DiscoveryEntry
import dev.follow.music.core.Track
import dev.follow.music.core.discoveryQueries
import dev.follow.music.core.selectDiscoveryEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 发现新歌的查询生成与候选筛选。 */
class DiscoveryTest {

    private fun track(
        id: String,
        title: String = id,
        genres: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        playCount: Int = 0,
        listenedMs: Long = 0L,
    ): Track = Track(
        id = id,
        bvid = id,
        pageUrl = "https://www.bilibili.com/video/$id",
        title = title,
        artist = "歌手",
        durationMs = 180_000L,
        genres = genres,
        tags = tags,
        playCount = playCount,
        listenedMs = listenedMs,
    )

    @Test
    fun 查询优先使用常听艺人与高权重标签() {
        val tracks = listOf(
            track("a", tags = listOf("治愈"), genres = listOf("流行-华语流行"), playCount = 10, listenedMs = 1_800_000L),
            track("b", tags = listOf("燃"), genres = listOf("摇滚"), playCount = 2, listenedMs = 360_000L),
        )
        val stats = listOf(
            ArtistStat(name = "常听歌手", listenedMs = 3_600_000L, playCount = 30),
            ArtistStat(name = "次要歌手", listenedMs = 600_000L, playCount = 5),
        )
        val queries = discoveryQueries(tracks, stats)
        assertEquals("常听歌手", queries.first().term)
        assertTrue(queries.any { it.term == "治愈" })
        assertFalse(queries.any { it.term == "燃" })
        assertTrue(queries.all { it.reason.isNotBlank() })
    }

    @Test
    fun 曲库为空时回退到常见曲风() {
        val queries = discoveryQueries(emptyList(), emptyList())
        assertEquals(1, queries.size)
        assertEquals("华语流行", queries.first().term)
    }

    @Test
    fun 候选过滤本地已有曲目并去重并限制数量() {
        val local = listOf(track("local", title = "已知歌曲"))
        val candidates = listOf(
            DiscoveryEntry(title = "已知歌曲", artist = "歌手"),
            DiscoveryEntry(title = "新歌一", artist = "歌手甲"),
            DiscoveryEntry(title = "新歌一（Live）", artist = "歌手甲"),
            DiscoveryEntry(title = "新歌二", artist = "歌手乙"),
            DiscoveryEntry(title = "新歌三", artist = "歌手丙"),
        )
        val selected = selectDiscoveryEntries(local, candidates, limit = 2)
        assertEquals(listOf("新歌一", "新歌二"), selected.map { it.title })
    }
}
