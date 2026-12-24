package dev.follow.music

import dev.follow.music.core.LAN_PUSH_MAX_TRACKS
import dev.follow.music.core.LanPushPayload
import dev.follow.music.core.LanPushPlaylist
import dev.follow.music.core.LanPushTrack
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.applyLanPushToLibrary
import dev.follow.music.core.decodeLanPushPayload
import dev.follow.music.core.encodeLanPushPayload
import dev.follow.music.core.lanPushPayloadOf
import dev.follow.music.core.lanPushPayloadOfPlaylist
import dev.follow.music.core.withParsedArtists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LanPushTest {

    @Test
    fun encodeAndDecodeRoundTrip() {
        val payload = LanPushPayload(
            senderName = "手机",
            tracks = listOf(
                LanPushTrack(title = "晴天", artist = "周杰伦", album = "叶惠美", pageUrl = "https://www.bilibili.com/video/BV1xx", bvid = "BV1xx"),
            ),
        )
        val encoded = encodeLanPushPayload(payload)
        assertTrue(encoded.contains("\"version\":1"))
        val decoded = decodeLanPushPayload(encoded)
        assertEquals(payload, decoded)
    }

    @Test
    fun decodeRejectsFutureVersionAndEmptyPayload() {
        assertNull(decodeLanPushPayload("""{"version":99,"tracks":[{"title":"a"}]}"""))
        assertNull(decodeLanPushPayload("""{"version":1,"tracks":[]}"""))
        assertNull(decodeLanPushPayload("""{"version":1,"playlist":{"name":"x","tracks":[]}}"""))
        assertNull(decodeLanPushPayload("not json"))
    }

    @Test
    fun decodeRejectsTooManyTracks() {
        val tracks = List(LAN_PUSH_MAX_TRACKS + 1) { LanPushTrack(title = "曲目$it") }
        val json = encodeLanPushPayload(LanPushPayload(tracks = tracks))
        assertNull(decodeLanPushPayload(json))
    }

    @Test
    fun payloadBuildersKeepSourceLinksOnly() {
        val track = Track(
            id = "BV1xx",
            bvid = "BV1xx",
            pageUrl = "https://www.bilibili.com/video/BV1xx",
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            localAudioUri = "file:///music/a.mp3",
        ).withParsedArtists()
        val payload = lanPushPayloadOf(listOf(track), "我的手机")
        val item = payload.tracks.single()
        assertEquals("BV1xx", item.bvid)
        assertEquals(track.pageUrl, item.pageUrl)
        assertEquals("周杰伦", item.artist)
        assertEquals("我的手机", payload.senderName)

        val playlist = Playlist(id = "pl-1", name = "通勤", description = "早上", trackIds = listOf(track.id))
        val playlistPayload = lanPushPayloadOfPlaylist(playlist, mapOf(track.id to track), "我的手机")
        assertEquals("通勤", playlistPayload.playlist?.name)
        assertEquals("早上", playlistPayload.playlist?.description)
        assertEquals(1, playlistPayload.items.size)
    }

    @Test
    fun applyTracksAddsNewAndReusesExisting() {
        val existing = Track(
            id = "BV1xx",
            bvid = "BV1xx",
            pageUrl = "https://www.bilibili.com/video/BV1xx",
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
        ).withParsedArtists()
        val payload = LanPushPayload(
            tracks = listOf(
                LanPushTrack(title = "晴天", artist = "周杰伦", pageUrl = existing.pageUrl, bvid = "BV1xx"),
                LanPushTrack(title = "七里香", artist = "周杰伦", pageUrl = "https://www.bilibili.com/video/BV2yy", bvid = "BV2yy"),
            ),
        )
        val result = applyLanPushToLibrary(payload, listOf(existing), emptyList(), nowMs = 1000L, idSeed = "seed")
        assertEquals(1, result.newTracks.size)
        assertEquals("七里香", result.newTracks.single().title)
        assertEquals("BV2yy", result.newTracks.single().id)
        assertEquals("https://www.bilibili.com/video/BV2yy", result.newTracks.single().pageUrl)
        assertEquals(1, result.reusedExistingCount)
        assertTrue(result.newPlaylists.isEmpty())
    }

    @Test
    fun applyPlaylistCreatesPlaylistInOrderAndReusesExistingTracks() {
        val existing = Track(
            id = "existing-1",
            bvid = "BVold",
            pageUrl = "https://www.bilibili.com/video/BVold",
            title = "稻香",
            artist = "周杰伦",
        ).withParsedArtists()
        val payload = LanPushPayload(
            senderName = "电脑",
            playlist = LanPushPlaylist(
                name = "旅行",
                description = "路上听",
                tracks = listOf(
                    LanPushTrack(title = "稻香", artist = "周杰伦", pageUrl = "https://www.bilibili.com/video/BVold", bvid = "BVold"),
                    LanPushTrack(title = "夜曲", artist = "周杰伦", pageUrl = "https://www.bilibili.com/video/BVnew", bvid = "BVnew"),
                    LanPushTrack(title = "没有链接的歌", artist = "某人"),
                ),
            ),
        )
        val result = applyLanPushToLibrary(
            payload = payload,
            existingTracks = listOf(existing),
            existingPlaylists = emptyList(),
            nowMs = 2000L,
            idSeed = "seed",
        )
        val playlist = result.newPlaylists.single()
        assertEquals("旅行", playlist.name)
        assertEquals("路上听", playlist.description)
        assertEquals(listOf("existing-1", "BVnew", "lan-seed"), playlist.trackIds)
        assertEquals(listOf("BVnew", "lan-seed"), result.newTracks.map { it.id })
        assertEquals(1, result.reusedExistingCount)
        assertEquals(1, result.pendingTrackCount)
        assertTrue(result.newTracks.last().pendingSource)
        assertEquals("https://www.bilibili.com/video/BVnew", result.newTracks.first().pageUrl)
        assertNotNull(decodeLanPushPayload(encodeLanPushPayload(payload)))
    }

    @Test
    fun trackWithoutSourceBecomesPendingPlaceholder() {
        val payload = LanPushPayload(tracks = listOf(LanPushTrack(title = "本地歌", artist = "我")))
        val result = applyLanPushToLibrary(payload, emptyList(), emptyList(), nowMs = 1L, idSeed = "s")
        val track = result.newTracks.single()
        assertTrue(track.pendingSource)
        assertEquals("", track.pageUrl)
        assertNull(track.bvid)
    }
}
