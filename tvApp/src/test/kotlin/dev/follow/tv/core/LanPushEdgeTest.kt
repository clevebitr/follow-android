package dev.follow.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanPushEdgeTest {

    @Test
    fun playlistPayloadIgnoresTopLevelTracks() {
        val topTrack = LanPushTrack(title = "顶层曲目", artist = "甲")
        val listTrack = LanPushTrack(
            title = "歌单曲目",
            artist = "乙",
            pageUrl = "https://www.bilibili.com/video/BVlist",
            bvid = "BVlist",
        )
        val payload = LanPushPayload(
            senderName = "手机",
            tracks = listOf(topTrack),
            playlist = LanPushPlaylist(name = "通勤", tracks = listOf(listTrack)),
        )
        val decoded = decodeLanPushPayload(encodeLanPushPayload(payload))
        assertNotNull(decoded)
        assertEquals(listOf(listTrack), decoded!!.items)
        val result = applyLanPushToLibrary(decoded, emptyList(), emptyList(), 1_000L, "seed")
        assertEquals(listOf("歌单曲目"), result.newTracks.map { it.title })
        assertEquals(listOf("BVlist"), result.newPlaylists.single().trackIds)
    }

    @Test
    fun playlistWithEmptyTracksIsRejectedEvenWithTopLevelTracks() {
        val payload = LanPushPayload(
            senderName = "手机",
            tracks = listOf(LanPushTrack(title = "顶层曲目")),
            playlist = LanPushPlaylist(name = "空歌单", tracks = emptyList()),
        )
        assertNull(decodeLanPushPayload(encodeLanPushPayload(payload)))
    }

    @Test
    fun decodeRejectsOversizedFields() {
        val validTrack = LanPushTrack(title = "曲目")
        val maxTitle = LanPushTrack(title = "标".repeat(300))
        assertNotNull(decodeLanPushPayload(encodeLanPushPayload(LanPushPayload(tracks = listOf(maxTitle)))))

        val invalidPayloads = listOf(
            LanPushPayload(tracks = listOf(LanPushTrack(title = "标".repeat(301)))),
            LanPushPayload(tracks = listOf(LanPushTrack(title = "曲目", artist = "艺".repeat(301)))),
            LanPushPayload(tracks = listOf(LanPushTrack(title = "曲目", album = "专".repeat(301)))),
            LanPushPayload(tracks = listOf(LanPushTrack(title = "曲目", pageUrl = "u".repeat(2049)))),
            LanPushPayload(tracks = listOf(LanPushTrack(title = "曲目", bvid = "b".repeat(301)))),
            LanPushPayload(senderName = "名".repeat(301), tracks = listOf(validTrack)),
            LanPushPayload(
                playlist = LanPushPlaylist(
                    name = "名".repeat(121),
                    tracks = listOf(validTrack),
                ),
            ),
            LanPushPayload(
                playlist = LanPushPlaylist(
                    name = "歌单",
                    description = "描".repeat(1001),
                    tracks = listOf(validTrack),
                ),
            ),
        )
        for (payload in invalidPayloads) {
            assertNull(decodeLanPushPayload(encodeLanPushPayload(payload)))
        }
    }

    @Test
    fun decodeRejectsMoreThanFiveHundredTracks() {
        val maxTracks = (0 until 500).map { LanPushTrack(title = "曲目$it") }
        assertNotNull(decodeLanPushPayload(encodeLanPushPayload(LanPushPayload(tracks = maxTracks))))

        val tooMany = maxTracks + LanPushTrack(title = "额外曲目")
        assertNull(decodeLanPushPayload(encodeLanPushPayload(LanPushPayload(tracks = tooMany))))
        assertNull(
            decodeLanPushPayload(
                encodeLanPushPayload(
                    LanPushPayload(playlist = LanPushPlaylist(name = "超量", tracks = tooMany))
                )
            )
        )
    }

    @Test
    fun trackWithoutLinkBecomesPendingSource() {
        val payload = LanPushPayload(
            senderName = "手机",
            tracks = listOf(LanPushTrack(title = "无链接", artist = "歌手", album = "专辑")),
        )
        val result = applyLanPushToLibrary(payload, emptyList(), emptyList(), 1_234L, "seed")
        val track = result.newTracks.single()
        assertTrue(track.pendingSource)
        assertEquals("", track.pageUrl)
        assertNull(track.bvid)
        assertEquals("lan-seed", track.id)
        assertEquals(1_234L, track.addedAtMs)
        assertEquals(1, result.pendingTrackCount)
        assertEquals(0, result.reusedExistingCount)
        assertTrue(result.newPlaylists.isEmpty())
    }

    @Test
    fun playlistMergeDeduplicatesRepeatedTracks() {
        val listed = LanPushTrack(
            title = "晴天",
            artist = "周杰伦",
            pageUrl = "https://www.bilibili.com/video/BV1xx",
            bvid = "BV1xx",
        )
        val payload = LanPushPayload(
            senderName = "手机",
            playlist = LanPushPlaylist(
                name = "重复歌单",
                tracks = listOf(listed, listed.copy(album = "重复项")),
            ),
        )
        val result = applyLanPushToLibrary(payload, emptyList(), emptyList(), 2_000L, "seed")
        assertEquals(1, result.newTracks.size)
        assertEquals(1, result.reusedExistingCount)
        val playlist = result.newPlaylists.single()
        assertEquals(listOf("BV1xx"), playlist.trackIds)
    }

    @Test
    fun playlistMergeAddsSuffixForTrackAndPlaylistIdConflicts() {
        val existingTracks = listOf(
            TvTrack(
                id = "BVnew",
                bvid = "BVother",
                pageUrl = "https://www.bilibili.com/video/BVother",
                title = "旧曲一",
                artist = "甲",
            ),
            TvTrack(
                id = "BVnew-1",
                bvid = "BVother2",
                pageUrl = "https://www.bilibili.com/video/BVother2",
                title = "旧曲二",
                artist = "乙",
            ),
        )
        val existingPlaylists = listOf(
            TvPlaylist(id = "lan-pl-seed", name = "已有歌单", trackIds = emptyList()),
        )
        val payload = LanPushPayload(
            senderName = "手机",
            playlist = LanPushPlaylist(
                name = "新歌单",
                tracks = listOf(
                    LanPushTrack(
                        title = "新曲",
                        artist = "丙",
                        pageUrl = "https://www.bilibili.com/video/BVnew",
                        bvid = "BVnew",
                    ),
                ),
            ),
        )
        val result = applyLanPushToLibrary(payload, existingTracks, existingPlaylists, 3_000L, "seed")
        val added = result.newTracks.single()
        assertEquals("BVnew-2", added.id)
        assertEquals("BVnew", added.bvid)
        val playlist = result.newPlaylists.single()
        assertEquals("lan-pl-seed-1", playlist.id)
        assertEquals("新歌单", playlist.name)
        assertEquals(listOf("BVnew-2"), playlist.trackIds)
        assertEquals(3_000L, playlist.createdAtMs)
    }
}
