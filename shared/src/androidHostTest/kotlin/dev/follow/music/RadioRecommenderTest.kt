package dev.follow.music

import dev.follow.music.core.ArtistStat
import dev.follow.music.core.PlayRecord
import dev.follow.music.core.Playlist
import dev.follow.music.core.PlaySource
import dev.follow.music.core.RadioMode
import dev.follow.music.core.RadioRecommendationInput
import dev.follow.music.core.RadioRecommender
import dev.follow.music.core.Track
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 离线电台推荐画像、排除与多样性。 */
class RadioRecommenderTest {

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
        pending: Boolean = false,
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
        pendingSource = pending,
    )

    private fun input(
        mode: RadioMode,
        tracks: List<Track>,
        history: List<PlayRecord> = emptyList(),
        stats: List<ArtistStat> = emptyList(),
        playlists: List<Playlist> = emptyList(),
        disliked: Set<String> = emptySet(),
        seeds: List<String> = emptyList(),
        exclude: Set<String> = emptySet(),
        limit: Int = 1,
    ) = RadioRecommendationInput(
        mode = mode,
        tracks = tracks,
        history = history,
        artistStats = stats,
        playlists = playlists,
        dislikedIds = disliked,
        seedTrackIds = seeds,
        excludeIds = exclude,
        nowMs = NOW_MS,
        limit = limit,
    )

    @Test
    fun 曲目电台优先同作者同曲风并排除种子屏蔽与占位曲目() {
        val tracks = listOf(
            track("seed", "歌手A", genres = listOf("流行-华语流行"), bpm = 120, language = "国语"),
            track("sameArtist", "歌手A", genres = listOf("流行-华语流行"), bpm = 118, language = "国语"),
            track("other", "歌手B", genres = listOf("摇滚"), bpm = 170, language = "英语"),
            track("disliked", "歌手A", genres = listOf("流行-华语流行")),
            track("pending", "歌手A", genres = listOf("流行-华语流行"), pending = true),
            track("excluded", "歌手A", genres = listOf("流行-华语流行")),
        )
        val result = RadioRecommender.recommend(
            input(
                mode = RadioMode.Track,
                tracks = tracks,
                seeds = listOf("seed"),
                disliked = setOf("disliked"),
                exclude = setOf("excluded"),
                limit = 4,
            ),
            FixedRandom,
        )
        assertEquals("sameArtist", result.first())
        assertFalse("seed" in result)
        assertFalse("disliked" in result)
        assertFalse("pending" in result)
        assertFalse("excluded" in result)
        assertTrue("other" in result)
    }

    @Test
    fun 口味画像偏好完整收听的艺人与标签并抑制常跳过的曲目() {
        val tracks = listOf(
            track("seed", "常听歌手", genres = listOf("City Pop"), tags = listOf("治愈")),
            track("fav", "常听歌手", genres = listOf("City Pop"), tags = listOf("治愈")),
            track("sameTag", "陌生歌手", genres = listOf("City Pop"), tags = listOf("治愈")),
            track("skipped", "跳过歌手", genres = listOf("金属"), tags = listOf("愤怒")),
            track("unrelated", "无关歌手", genres = listOf("电子"), tags = listOf("运动")),
        )
        val history = listOf(
            PlayRecord(
                trackId = "seed",
                startedAtMs = NOW_MS - 3_600_000L,
                listenedMs = 180_000L,
                source = PlaySource.Library,
                completed = true,
            ),
            PlayRecord(
                trackId = "skipped",
                startedAtMs = NOW_MS - 7_200_000L,
                listenedMs = 3_000L,
                source = PlaySource.Radio,
                completed = false,
            ),
        )
        val result = RadioRecommender.recommend(
            input(
                mode = RadioMode.Taste,
                tracks = tracks,
                history = history,
                seeds = listOf("seed"),
                limit = 1,
            ),
            FixedRandom,
        )
        assertEquals("fav", result.first())
    }

    @Test
    fun 同歌单共现提升候选排序() {
        val tracks = listOf(
            track("seed", "歌手A", genres = listOf("民谣")),
            track("coListed", "歌手B", genres = listOf("爵士")),
            track("cold", "歌手C", genres = listOf("电子")),
        )
        val history = listOf(
            PlayRecord(
                trackId = "seed",
                startedAtMs = NOW_MS - 1_000L,
                listenedMs = 180_000L,
                completed = true,
            ),
        )
        val playlists = listOf(Playlist(id = "p1", name = "歌单", trackIds = listOf("seed", "coListed")))
        val result = RadioRecommender.recommend(
            input(
                mode = RadioMode.Taste,
                tracks = tracks,
                history = history,
                playlists = playlists,
                seeds = listOf("seed"),
                limit = 1,
            ),
            FixedRandom,
        )
        assertEquals("coListed", result.first())
    }

    @Test
    fun 每日推荐相同随机种子结果稳定并限制数量() {
        val tracks = (1..12).map { index ->
            track(
                id = "t$index",
                artist = "歌手${index % 4}",
                genres = listOf("曲风${index % 3}"),
                playCount = index % 3,
            )
        }
        val request = input(mode = RadioMode.Daily, tracks = tracks, limit = 6)
        val first = RadioRecommender.recommend(request, Random(42))
        val second = RadioRecommender.recommend(request, Random(42))
        assertEquals(first, second)
        assertEquals(6, first.size)
        assertEquals(first.size, first.distinct().size)
    }

    @Test
    fun 多样性惩罚避免同作者连续占满推荐列表() {
        val tracks = listOf(
            track("seed", "种子", genres = listOf("流行")),
            track("a1", "同歌手", genres = listOf("流行")),
            track("b1", "歌手B", genres = listOf("流行")),
            track("a2", "同歌手", genres = listOf("流行")),
            track("a3", "同歌手", genres = listOf("流行")),
        )
        val history = listOf(
            PlayRecord(
                trackId = "a1",
                startedAtMs = NOW_MS - 1_000L,
                listenedMs = 180_000L,
                completed = true,
            ),
        )
        val result = RadioRecommender.recommend(
            input(
                mode = RadioMode.Taste,
                tracks = tracks,
                history = history,
                seeds = listOf("seed"),
                limit = 3,
            ),
            FixedRandom,
        )
        assertTrue(result.size == 3)
        val sameArtistCount = result.count { it.startsWith("a") }
        assertTrue(sameArtistCount <= 2, "同作者曲目不应占满整批推荐：$result")
    }
}

private const val NOW_MS = 1_700_000_000_000L
