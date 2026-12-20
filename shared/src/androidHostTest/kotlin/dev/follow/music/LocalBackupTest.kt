package dev.follow.music

import dev.follow.music.core.QueueMode
import dev.follow.music.core.Track
import dev.follow.music.data.LibraryState
import dev.follow.music.data.LocalBackupPayload
import dev.follow.music.data.decodeLocalBackup
import dev.follow.music.data.encodeLocalBackup
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** 本地备份归档编解码测试：结构与封面往返一致，高版本备份被拒绝。 */
class LocalBackupTest {

    @Test
    fun backupRoundTripKeepsPayloadAndCovers() {
        val payload = LocalBackupPayload(
            createdAtMs = 1_700_000_000_000L,
            library = LibraryState(
                tracks = listOf(
                    Track(
                        id = "track-1",
                        bvid = null,
                        pageUrl = "",
                        title = "标题",
                        artist = "艺人",
                        playCount = 3,
                    ),
                ),
                currentTrackId = "track-1",
            ),
            queueMode = QueueMode.Smart,
            onboardingCompleted = true,
            logEnabled = true,
        )
        val covers = mapOf("local-1.jpg" to byteArrayOf(1, 2, 3, 4))

        val archive = encodeLocalBackup(payload, covers)
        val decoded = decodeLocalBackup(requireNotNull(archive))

        assertEquals(payload, decoded.payload)
        assertEquals(setOf("local-1.jpg"), decoded.covers.keys)
        assertContentEquals(byteArrayOf(1, 2, 3, 4), decoded.covers.getValue("local-1.jpg"))
    }

    @Test
    fun newerBackupVersionIsRejected() {
        val archive = encodeLocalBackup(LocalBackupPayload(version = 99), emptyMap())
        val error = assertFailsWith<IllegalStateException> {
            decodeLocalBackup(requireNotNull(archive))
        }
        assertEquals(true, error.message?.contains("更新版本") == true)
    }

    @Test
    fun invalidCoverNamePreventsArchive() {
        val archive = encodeLocalBackup(
            LocalBackupPayload(),
            mapOf("../escape.jpg" to byteArrayOf(1)),
        )
        assertNull(archive)
    }
}
