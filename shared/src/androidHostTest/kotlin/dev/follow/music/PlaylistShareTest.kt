package dev.follow.music

import dev.follow.music.core.Playlist
import dev.follow.music.core.SharedPlaylist
import dev.follow.music.core.SharedPlaylistFile
import dev.follow.music.core.SharedPlaylistTrack
import dev.follow.music.core.Track
import dev.follow.music.core.decodeSharedPlaylistFile
import dev.follow.music.core.encodeSharedPlaylistFile
import dev.follow.music.core.findLibraryMatchFor
import dev.follow.music.core.findPlaceholderToClaim
import dev.follow.music.core.importedSharedPlaylistOf
import dev.follow.music.core.playlistCoverOf
import dev.follow.music.core.replacePlaylistTrackId
import dev.follow.music.core.sharedPlaylistFileOf
import dev.follow.music.core.withParsedArtists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 歌单分享测试：导出文件只包含元数据，导入时先创建占位曲目，匹配与认领按标题和作者判断。 */
class PlaylistShareTest {

    private fun realTrack(
        id: String,
        title: String = "曲目 $id",
        artist: String = "艺人",
        album: String = "专辑",
    ): Track = Track(
        id = id,
        bvid = "BV$id",
        pageUrl = "https://www.bilibili.com/video/BV$id",
        title = title,
        artist = artist,
        album = album,
    ).withParsedArtists()

    @Test
    fun 导出文件只包含歌单名与标题作者专辑() {
        val track = realTrack("a", title = "夜に駆ける", artist = "YOASOBI", album = "THE BOOK")
        val playlists = listOf(
            Playlist(id = "pl-1", name = "晚上听", trackIds = listOf("a", "missing"), description = "睡前循环"),
        )

        val text = encodeSharedPlaylistFile(
            sharedPlaylistFileOf(playlists, mapOf("a" to track)),
        )

        assertTrue(text.contains("晚上听"))
        assertTrue(text.contains("睡前循环"))
        assertTrue(text.contains("夜に駆ける"))
        assertTrue(text.contains("YOASOBI"))
        assertTrue(text.contains("THE BOOK"))
        // 分享文件中不应包含播放地址、曲目 id 与来源页。
        assertFalse(text.contains("bilibili"))
        assertFalse(text.contains("BV"))
        assertFalse(text.contains("pageUrl"))
        assertFalse(text.contains("bvid"))
    }

    @Test
    fun 分享文件编码后可以原样读回() {
        val original = SharedPlaylistFile(
            playlists = listOf(
                SharedPlaylist(
                    name = "通勤",
                    description = "地铁上听",
                    tracks = listOf(SharedPlaylistTrack(title = "曲目甲", artist = "甲", album = "甲专辑")),
                ),
            ),
        )

        val restored = decodeSharedPlaylistFile(encodeSharedPlaylistFile(original))

        assertEquals(original, restored)
    }

    @Test
    fun 不是分享文件或版本更高时解析返回空() {
        assertNull(decodeSharedPlaylistFile("not json"))
        assertNull(decodeSharedPlaylistFile("""{"version":1,"playlists":[]}"""))
        assertNull(decodeSharedPlaylistFile("""{"version":99,"playlists":[{"name":"a","tracks":[]}]}"""))
        assertNotNull(decodeSharedPlaylistFile("""{"version":1,"playlists":[{"name":"a","tracks":[]}]}"""))
    }

    @Test
    fun 导入后是预处理歌单且条目都是占位曲目() {
        val shared = SharedPlaylist(
            name = "  分享来的  ",
            description = "  一段简介  ",
            tracks = listOf(
                SharedPlaylistTrack(title = "第一首", artist = "甲", album = "专辑一"),
                SharedPlaylistTrack(title = "   "),
                SharedPlaylistTrack(title = "第二首", artist = "乙/丙"),
            ),
        )

        val imported = importedSharedPlaylistOf(shared, idPrefix = "pl-1", createdAtMs = 1000L)

        assertNotNull(imported)
        assertTrue(imported.playlist.pendingMetadata)
        assertEquals("分享来的", imported.playlist.name)
        assertEquals("一段简介", imported.playlist.description)
        assertEquals(listOf("pl-1-0", "pl-1-1"), imported.playlist.trackIds)
        assertEquals(2, imported.placeholders.size)
        assertTrue(imported.placeholders.all { it.pendingSource })
        assertTrue(imported.placeholders.all { it.pageUrl.isEmpty() && it.bvid == null })
        assertEquals(listOf("乙", "丙"), imported.placeholders[1].artists)
    }

    @Test
    fun 只有空白条目的分享歌单导入返回空() {
        val shared = SharedPlaylist(name = "空", tracks = listOf(SharedPlaylistTrack(title = " ")))
        assertNull(importedSharedPlaylistOf(shared, idPrefix = "pl-1", createdAtMs = 1L))
    }

    @Test
    fun 获取元数据时按标题与作者对上曲库里的正式曲目() {
        val real = realTrack("a", title = "YOASOBI - 夜に駆ける（Live）", artist = "YOASOBI")
        val placeholder = realTrack("p", title = "夜に駆ける", artist = "YOASOBI").copy(
            pendingSource = true,
            pageUrl = "",
            bvid = null,
        )

        val matched = findLibraryMatchFor(
            SharedPlaylistTrack(title = "夜に駆ける", artist = "YOASOBI"),
            listOf(placeholder, real),
        )

        assertEquals("a", matched?.id)
        // 曲库中只有占位曲目时不算匹配，避免占位曲目之间相互匹配。
        assertNull(findLibraryMatchFor(SharedPlaylistTrack(title = "夜に駆ける", artist = "YOASOBI"), listOf(placeholder)))
    }

    @Test
    fun 导入链接时优先认领标题与作者都对得上的占位曲目() {
        val byArtist = realTrack("p1", title = "曲目甲", artist = "A / B").copy(pendingSource = true)
        val byTitle = realTrack("p2", title = "曲目乙", artist = "C").copy(pendingSource = true)
        val real = realTrack("r", title = "曲目甲", artist = "A / B")

        assertEquals("p1", findPlaceholderToClaim(listOf(real, byArtist, byTitle), "曲目甲", "A")?.id)
        // 哔哩哔哩返回的作者为 UP 主名，不一致时改为只比较标题，与趋势页规则相同。
        assertEquals("p2", findPlaceholderToClaim(listOf(byArtist, byTitle), "曲目乙", "某 UP 主")?.id)
        assertNull(findPlaceholderToClaim(listOf(byArtist), "另一首", "A"))
    }

    @Test
    fun 歌单封面默认取第一首带封面的曲目() {
        val first = realTrack("a", title = "无封面").copy(coverUrl = null)
        val second = realTrack("b", title = "有封面").copy(coverUrl = "https://cover/b.jpg")
        val tracksById = mapOf("a" to first, "b" to second)

        val auto = Playlist(id = "p", name = "甲", trackIds = listOf("a", "b"))
        assertEquals("https://cover/b.jpg", playlistCoverOf(auto, tracksById))

        val custom = auto.copy(coverUrl = "https://cover/custom.jpg")
        assertEquals("https://cover/custom.jpg", playlistCoverOf(custom, tracksById))
        assertNull(playlistCoverOf(auto.copy(trackIds = listOf("a")), tracksById))
    }

    @Test
    fun 替换曲目id后歌单内不出现重复条目() {
        val playlists = listOf(
            Playlist(id = "pl-1", name = "甲", trackIds = listOf("p", "a")),
            Playlist(id = "pl-2", name = "乙", trackIds = listOf("b")),
        )

        val updated = replacePlaylistTrackId(playlists, fromId = "p", toId = "a")

        assertEquals(listOf("a"), updated[0].trackIds)
        assertEquals(listOf("b"), updated[1].trackIds)
    }
}
