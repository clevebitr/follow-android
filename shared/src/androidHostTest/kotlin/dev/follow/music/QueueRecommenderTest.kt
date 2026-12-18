package dev.follow.music

import dev.follow.music.core.ArtistStat
import dev.follow.music.core.PlayRecord
import dev.follow.music.core.QueueMode
import dev.follow.music.core.QueueRecommendationInput
import dev.follow.music.core.QueueRecommender
import dev.follow.music.core.Track
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 离线队列推荐打分。 */
class QueueRecommenderTest {

    private object FixedRandom : Random() {
        override fun nextBits(bitCount: Int): Int = 0
        override fun nextDouble(): Double = 0.5
    }

    private fun track(
        id: String,
        artist: String,
        genres: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        bpm: Int = 0,
        language: String = "",
        album: String = "",
        playCount: Int = 0,
        listenedMs: Long = 0L,
        lastPlayedAtMs: Long = 0L,
    ): Track = Track(
        id = id,
        bvid = id,
        pageUrl = "https://www.bilibili.com/video/$id",
        title = id,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        genres = genres,
        tags = tags,
        bpm = bpm,
        language = language,
        playCount = playCount,
        listenedMs = listenedMs,
        lastPlayedAtMs = lastPlayedAtMs,
    )

    private fun input(
        mode: QueueMode,
        tracks: List<Track>,
        current: String?,
        queued: List<String> = emptyList(),
        hidden: Set<String> = emptySet(),
        history: List<PlayRecord> = emptyList(),
        stats: List<ArtistStat> = emptyList(),
        limit: Int = 1,
    ) = QueueRecommendationInput(
        mode = mode,
        tracks = tracks,
        artistStats = stats,
        history = history,
        currentTrackId = current,
        queuedIds = queued,
        hiddenIds = hidden,
        nowMs = NOW_MS,
        limit = limit,
    )

    @Test
    fun 常规模式不生成推荐() {
        val tracks = listOf(track("seed", "甲"), track("a", "乙"))
        val result = QueueRecommender.recommend(
            input(QueueMode.Normal, tracks, current = "seed"),
            FixedRandom,
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun 智能推荐偏好同作者同曲风并排除屏蔽与已排队曲目() {
        val tracks = listOf(
            track(
                id = "seed",
                artist = "歌手A",
                genres = listOf("流行-华语流行"),
                bpm = 120,
                language = "国语",
                album = "专辑一",
            ),
            track(
                id = "sameArtist",
                artist = "歌手A",
                genres = listOf("流行-华语流行"),
                bpm = 118,
                language = "国语",
                album = "专辑一",
            ),
            track(
                id = "otherStyle",
                artist = "歌手B",
                genres = listOf("摇滚"),
                bpm = 170,
                language = "英语",
            ),
            track(
                id = "queued",
                artist = "歌手A",
                genres = listOf("流行-华语流行"),
                bpm = 120,
            ),
            track(
                id = "hidden",
                artist = "歌手A",
                genres = listOf("流行-华语流行"),
                bpm = 120,
            ),
        )
        val history = listOf(PlayRecord(trackId = "otherStyle", startedAtMs = NOW_MS - 1000L))
        val result = QueueRecommender.recommend(
            input(
                mode = QueueMode.Smart,
                tracks = tracks,
                current = "seed",
                queued = listOf("queued"),
                hidden = setOf("hidden"),
                history = history,
            ),
            FixedRandom,
        )
        assertEquals(listOf("sameArtist"), result)
    }

    @Test
    fun 最近听过的曲目带惩罚且不作为首推() {
        val tracks = listOf(
            track(id = "seed", artist = "歌手A", genres = listOf("流行"), bpm = 110),
            track(
                id = "recent",
                artist = "歌手B",
                genres = listOf("流行"),
                bpm = 110,
                playCount = 4,
                listenedMs = 500_000L,
                lastPlayedAtMs = NOW_MS - 60_000L,
            ),
            track(id = "fresh", artist = "歌手C", genres = listOf("民谣"), bpm = 90),
        )
        val history = listOf(
            PlayRecord(trackId = "unused", startedAtMs = NOW_MS - 120_000L),
            PlayRecord(trackId = "recent", startedAtMs = NOW_MS - 60_000L),
        )
        val result = QueueRecommender.recommend(
            input(QueueMode.Smart, tracks, current = "seed", history = history),
            FixedRandom,
        )
        assertEquals(listOf("fresh"), result)
    }

    @Test
    fun 无限模式优先推荐从未播放的曲目() {
        val tracks = listOf(
            track(id = "seed", artist = "歌手W", genres = listOf("流行"), bpm = 120),
            track(
                id = "heavy",
                artist = "歌手Z",
                playCount = 10,
                listenedMs = 2_000_000L,
                lastPlayedAtMs = NOW_MS - 3_600_000L,
            ),
            track(
                id = "once",
                artist = "歌手Y",
                playCount = 1,
                listenedMs = 120_000L,
                lastPlayedAtMs = NOW_MS - 30L * 86_400_000L,
            ),
            track(id = "never", artist = "歌手X"),
        )
        val stats = listOf(
            ArtistStat(name = "歌手Z", listenedMs = 2_000_000L, playCount = 10),
            ArtistStat(name = "歌手Y", listenedMs = 120_000L, playCount = 1),
        )
        val result = QueueRecommender.recommend(
            input(QueueMode.Infinite, tracks, current = "seed", stats = stats),
            FixedRandom,
        )
        assertEquals(listOf("never"), result)
    }

    @Test
    fun 智能推荐按口味给常听艺人加分() {
        val tracks = listOf(
            track(id = "seed", artist = "歌手A", genres = listOf("流行"), bpm = 100),
            track(id = "favoriteArtist", artist = "常听歌手", genres = listOf("电子"), bpm = 160),
            track(id = "coldArtist", artist = "陌生歌手", genres = listOf("电子"), bpm = 160),
        )
        val stats = listOf(ArtistStat(name = "常听歌手", listenedMs = 3_600_000L, playCount = 30))
        val result = QueueRecommender.recommend(
            input(QueueMode.Smart, tracks, current = "seed", stats = stats),
            FixedRandom,
        )
        assertEquals(listOf("favoriteArtist"), result)
    }

    @Test
    fun 曲库很小时推荐仍会返回结果且保持艺人交替() {
        val tracks = listOf(
            track(id = "seed", artist = "歌手A", genres = listOf("流行")),
            track(id = "same1", artist = "歌手A"),
            track(id = "same2", artist = "歌手A"),
            track(id = "other", artist = "歌手B"),
        )
        val result = QueueRecommender.recommend(
            input(QueueMode.Infinite, tracks, current = "seed", limit = 3),
            FixedRandom,
        )
        assertTrue(result.isNotEmpty())
        assertFalse(result.all { it.startsWith("same") }, "连续同作者应被冷却打散")
        assertTrue("other" in result)
    }
}

private const val NOW_MS = 1_700_000_000_000L
