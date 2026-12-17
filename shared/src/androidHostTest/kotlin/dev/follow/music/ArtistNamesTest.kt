package dev.follow.music

import dev.follow.music.core.ArtistNames
import dev.follow.music.core.Track
import dev.follow.music.core.listeningStats
import dev.follow.music.core.withParsedArtists
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 多位艺人的识别与拆分测试：分隔符、乐队名保护、展示文本与统计规则。 */
class ArtistNamesTest {

    @Test
    fun 常见分隔符都能切开() {
        assertEquals(listOf("周杰伦", "费玉清"), ArtistNames.parse("周杰伦/费玉清"))
        assertEquals(listOf("A", "B", "C"), ArtistNames.parse("A、B、C"))
        assertEquals(listOf("A", "B"), ArtistNames.parse("A feat. B"))
        assertEquals(listOf("A", "B"), ArtistNames.parse("A ft. B"))
        assertEquals(listOf("A", "B"), ArtistNames.parse("A & B"))
        assertEquals(listOf("A", "B", "C"), ArtistNames.parse("A; B, C"))
        assertEquals(listOf("A", "B"), ArtistNames.parse("A × B"))
        assertEquals(listOf("A", "B"), ArtistNames.parse("A with B"))
    }

    @Test
    fun 纯英文无空格的斜杠串当乐队名保留() {
        assertEquals(listOf("AC/DC"), ArtistNames.parse("AC/DC"))
        // 斜杠两侧带空格时按并列写法处理，正常拆分。
        assertEquals(listOf("Dua Lipa", "Angèle"), ArtistNames.parse("Dua Lipa/Angèle"))
    }

    @Test
    fun 空白与包裹标点会被清掉() {
        assertEquals(listOf("A", "B"), ArtistNames.parse("  「A」/ (B)  "))
        assertTrue(ArtistNames.parse("   ").isEmpty())
    }

    @Test
    fun 展示与首位作者() {
        assertEquals("周杰伦 / 费玉清", ArtistNames.display("周杰伦/费玉清"))
        assertEquals("AC/DC", ArtistNames.display("AC/DC"))
        assertEquals("周杰伦", ArtistNames.primary("周杰伦/费玉清"))
        assertEquals("", ArtistNames.primary(" "))
    }

    @Test
    fun 曲目按拆分结果展示且不重复解析整串() {
        val track = Track(
            id = "t1",
            bvid = null,
            pageUrl = "https://www.bilibili.com/video/t1",
            title = "千里之外",
            artist = "周杰伦/费玉清",
        ).withParsedArtists()

        assertEquals(listOf("周杰伦", "费玉清"), track.artistNames)
        assertEquals("周杰伦 / 费玉清", track.displayArtist)
        assertEquals("周杰伦 / 费玉清 · 千里之外", track.displayName)
        // 原始艺人串保留在 `artist` 中，用户改回整串时不会丢失信息。
        assertEquals("周杰伦/费玉清", track.artist)
    }

    @Test
    fun 常听艺人按每位作者分别计数() {
        val tracks = listOf(
            Track(
                id = "t1",
                bvid = null,
                pageUrl = "https://www.bilibili.com/video/t1",
                title = "千里之外",
                artist = "周杰伦/费玉清",
                listenedMs = 120_000L,
                playCount = 2,
            ).withParsedArtists(),
            Track(
                id = "t2",
                bvid = null,
                pageUrl = "https://www.bilibili.com/video/t2",
                title = "青花瓷",
                artist = "周杰伦",
                listenedMs = 60_000L,
                playCount = 1,
            ).withParsedArtists(),
        )

        val stats = listeningStats(tracks, emptyList(), 0L, TimeZone.of("Asia/Shanghai"))
        val top = stats.topArtists.associate { it.artist to it.playCount }

        assertEquals(3, top["周杰伦"])
        assertEquals(2, top["费玉清"])
        // 拆分后整串不再作为单独艺人统计。
        assertTrue("周杰伦/费玉清" !in top)
    }
}
