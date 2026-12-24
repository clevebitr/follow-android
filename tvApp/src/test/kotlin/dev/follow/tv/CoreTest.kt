package dev.follow.tv

import dev.follow.tv.core.LanPushPayload
import dev.follow.tv.core.LanPushPlaylist
import dev.follow.tv.core.LanPushTrack
import dev.follow.tv.core.LrcParser
import dev.follow.tv.core.TvJsonCodec
import dev.follow.tv.core.TvLibrary
import dev.follow.tv.core.TvPlaylist
import dev.follow.tv.core.TvTrack
import dev.follow.tv.core.applyLanPushToLibrary
import dev.follow.tv.core.decodeLanPushPayload
import dev.follow.tv.core.encodeLanPushPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {

    @Test
    fun payloadRoundTrip() {
        val payload = LanPushPayload(
            senderName = "手机",
            tracks = listOf(
                LanPushTrack(
                    title = "晴天",
                    artist = "周杰伦",
                    album = "叶惠美",
                    pageUrl = "https://www.bilibili.com/video/BV1xx",
                    bvid = "BV1xx",
                ),
            ),
        )
        val decoded = decodeLanPushPayload(encodeLanPushPayload(payload))
        assertEquals(payload, decoded)
    }

    @Test
    fun payloadWithoutVersionDefaultsToCurrent() {
        val decoded = decodeLanPushPayload(
            """{"senderName":"手机","tracks":[{"title":"晴天","artist":"周杰伦"}]}""",
        )
        assertNotNull(decoded)
        assertEquals(1, decoded!!.version)
        assertEquals("晴天", decoded.items.single().title)
    }

    @Test
    fun payloadValidation() {
        assertNull(decodeLanPushPayload("""{"version":99,"tracks":[{"title":"a"}]}"""))
        assertNull(decodeLanPushPayload("""{"version":1,"tracks":[]}"""))
        assertNull(decodeLanPushPayload("""{"version":1,"playlist":{"name":"x","tracks":[]}}"""))
        assertNull(decodeLanPushPayload("not json"))
    }

    @Test
    fun applyPlaylistReusesExistingTracks() {
        val existing = TvTrack(
            id = "existing-1",
            bvid = "BVold",
            pageUrl = "https://www.bilibili.com/video/BVold",
            title = "稻香",
            artist = "周杰伦",
        )
        val payload = LanPushPayload(
            senderName = "电脑",
            playlist = LanPushPlaylist(
                name = "旅行",
                description = "路上听",
                tracks = listOf(
                    LanPushTrack("稻香", "周杰伦", pageUrl = existing.pageUrl, bvid = "BVold"),
                    LanPushTrack("夜曲", "周杰伦", pageUrl = "https://www.bilibili.com/video/BVnew", bvid = "BVnew"),
                    LanPushTrack("没有链接的歌", "某人"),
                ),
            ),
        )
        val result = applyLanPushToLibrary(payload, listOf(existing), emptyList(), 2000L, "seed")
        val playlist = result.newPlaylists.single()
        assertEquals("旅行", playlist.name)
        assertEquals(listOf("existing-1", "BVnew", "lan-seed"), playlist.trackIds)
        assertEquals(1, result.reusedExistingCount)
        assertEquals(1, result.pendingTrackCount)
        assertTrue(result.newTracks.last().pendingSource)
    }

    @Test
    fun libraryJsonRoundTrip() {
        val library = TvLibrary(
            tracks = listOf(
                TvTrack(
                    id = "BV1xx",
                    bvid = "BV1xx",
                    pageUrl = "https://www.bilibili.com/video/BV1xx",
                    title = "晴天",
                    artist = "周杰伦",
                    album = "叶惠美",
                    coverUrl = "https://example.com/a.jpg",
                    durationMs = 123000L,
                    addedAtMs = 1000L,
                    lyricOffsetMs = -250L,
                    genres = listOf("流行"),
                    tags = listOf("治愈"),
                    bpm = 96,
                    language = "国语",
                    musicMetadataFetched = true,
                ),
            ),
            playlists = listOf(TvPlaylist(id = "pl-1", name = "通勤", trackIds = listOf("BV1xx"))),
        )
        val decoded = TvJsonCodec.decodeLibrary(TvJsonCodec.encodeLibrary(library))
        assertEquals(library, decoded)
    }

    @Test
    fun legacyTrackJsonDefaultsNewFields() {
        val legacy = """
            {"tracks":[{"id":"old","pageUrl":"https://example.com","title":"旧曲","artist":"某人"}],"playlists":[]}
        """.trimIndent()
        val track = TvJsonCodec.decodeLibrary(legacy).tracks.single()
        assertEquals(0L, track.lyricOffsetMs)
        assertEquals(emptyList<String>(), track.genres)
        assertEquals(0, track.bpm)
        assertEquals(false, track.musicMetadataFetched)
    }

    @Test
    fun lrcParserAndTranslation() {
        val raw = "[00:01.00]第一行\n[00:05.20]第二行\n[00:09.50]第三行\n[00:13.00]第四行"
        val document = LrcParser.parse(raw, "测试")
        assertEquals(4, document.lines.size)
        assertEquals(1000L, document.lines.first().startMs)
        assertEquals(5200L, document.lines[1].startMs)
        val translation = LrcParser.parseTranslation("[00:01.00]line one\n[00:05.20]line two")
        val merged = LrcParser.attachTranslation(document.lines, translation)
        assertEquals("line one", merged[0].translation)
        assertEquals("line two", merged[1].translation)
        assertNotNull(merged[2].startMs)
    }
}
