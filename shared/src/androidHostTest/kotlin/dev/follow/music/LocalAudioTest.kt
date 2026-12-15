package dev.follow.music

import dev.follow.music.core.Track
import dev.follow.music.core.localTrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LocalAudioTest {

    @Test
    fun localTrackIdIsStableAndDistinctByUri() {
        val first = localTrackId("content://media/external/audio/media/1")
        val again = localTrackId("content://media/external/audio/media/1")
        val second = localTrackId("content://media/external/audio/media/2")

        assertEquals(first, again)
        assertNotEquals(first, second)
        assertTrue(first.startsWith("local-"))
    }

    @Test
    fun trackDetectsLocalAudioSource() {
        val local = Track(
            id = localTrackId("content://media/external/audio/media/1"),
            bvid = null,
            pageUrl = "",
            localAudioUri = "content://media/external/audio/media/1",
            title = "本地歌曲",
            artist = "艺人",
        )
        val remote = local.copy(localAudioUri = null, pageUrl = "https://www.bilibili.com/video/BV1")

        assertTrue(local.isLocal)
        assertFalse(remote.isLocal)
    }
}
