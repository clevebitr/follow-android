package dev.follow.music.data

import dev.follow.music.core.AlbumDetail
import dev.follow.music.core.ArtistAlbum
import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.RemoteSong
import dev.follow.music.net.FollowJson
import kotlinx.serialization.Serializable
import kotlin.time.Clock

// 目录缓存按 id 保存到文件、七天过期
// agents see: .agents/memories/codes/data-RemoteCatalogStore.md#缓存布局与过期
/**
 * 远端目录（歌手、专辑、歌曲列表）的磁盘缓存。
 *
 * 文件统一放在 `follow/remote/` 下，按网易云 id 命名；名字到 id 的解析结果单独
 * 放在 `artist-names/` 与 `album-names/`，键的归一化文本写在记录里，读出时校验，
 * 避免哈希碰撞拿到别人的条目。
 * 过期只代表「该刷新」，旧数据仍可用：界面上先展示旧数据，网络失败也不清空。
 */
object RemoteCatalogStore {

    /** 目录缓存的有效期：七天内的数据直接使用，不发请求。 */
    const val TTL_MS = 7L * 24 * 60 * 60 * 1000

    @Serializable
    data class CachedArtistProfile(val profile: ArtistProfile, val fetchedAtMs: Long)

    @Serializable
    data class CachedArtistAlbums(
        val artistId: Long,
        val albums: List<ArtistAlbum>,
        val hasMore: Boolean,
        val fetchedAtMs: Long,
    )

    @Serializable
    data class CachedArtistSongs(
        val artistId: Long,
        val songs: List<RemoteSong>,
        val total: Int,
        val hasMore: Boolean,
        val fetchedAtMs: Long,
    )

    @Serializable
    data class CachedAlbumDetail(val album: AlbumDetail, val fetchedAtMs: Long)

    @Serializable
    data class CachedNameId(val key: String, val id: Long, val fetchedAtMs: Long)

    /** 当前时刻是否仍在有效期内；写入时间比现在还晚按有效处理，容忍系统调时。 */
    fun isFresh(fetchedAtMs: Long, nowMs: Long = now()): Boolean =
        fetchedAtMs > 0L && nowMs - fetchedAtMs <= TTL_MS

    fun loadArtistProfile(artistId: Long): CachedArtistProfile? =
        read(CachedArtistProfile.serializer(), "remote/artists/$artistId.json")

    fun saveArtistProfile(profile: ArtistProfile, nowMs: Long = now()) {
        val id = profile.artistId ?: return
        write(
            CachedArtistProfile.serializer(),
            "remote/artists/$id.json",
            CachedArtistProfile(profile, nowMs),
        )
    }

    fun loadArtistProfileByName(name: String): CachedArtistProfile? {
        val key = nameKey(name)
        val record = read(CachedArtistProfile.serializer(), "remote/artist-names/${key.hashCode()}.json")
        return record?.takeIf { nameKey(it.profile.name) == key }
    }

    fun saveArtistProfileByName(profile: ArtistProfile, nowMs: Long = now()) {
        val key = nameKey(profile.name)
        if (key.isEmpty()) return
        write(
            CachedArtistProfile.serializer(),
            "remote/artist-names/${key.hashCode()}.json",
            CachedArtistProfile(profile, nowMs),
        )
    }

    fun loadArtistAlbums(artistId: Long): CachedArtistAlbums? =
        read(CachedArtistAlbums.serializer(), "remote/artist-albums/$artistId.json")

    fun saveArtistAlbums(artistId: Long, albums: List<ArtistAlbum>, hasMore: Boolean, nowMs: Long = now()) {
        write(
            CachedArtistAlbums.serializer(),
            "remote/artist-albums/$artistId.json",
            CachedArtistAlbums(artistId, albums, hasMore, nowMs),
        )
    }

    fun loadArtistSongs(artistId: Long): CachedArtistSongs? =
        read(CachedArtistSongs.serializer(), "remote/artist-songs/$artistId.json")

    fun saveArtistSongs(
        artistId: Long,
        songs: List<RemoteSong>,
        total: Int,
        hasMore: Boolean,
        nowMs: Long = now(),
    ) {
        write(
            CachedArtistSongs.serializer(),
            "remote/artist-songs/$artistId.json",
            CachedArtistSongs(artistId, songs, total, hasMore, nowMs),
        )
    }

    fun loadAlbum(albumId: Long): CachedAlbumDetail? =
        read(CachedAlbumDetail.serializer(), "remote/albums/$albumId.json")

    fun saveAlbum(album: AlbumDetail, nowMs: Long = now()) {
        write(
            CachedAlbumDetail.serializer(),
            "remote/albums/${album.id}.json",
            CachedAlbumDetail(album, nowMs),
        )
    }

    /** 专辑名解析出的 id，键是「艺人 + 专辑名」的归一化文本。 */
    fun loadAlbumId(artistName: String, albumName: String): CachedNameId? {
        val key = albumKey(artistName, albumName)
        val record = read(CachedNameId.serializer(), "remote/album-names/${key.hashCode()}.json")
        return record?.takeIf { it.key == key }
    }

    fun saveAlbumId(artistName: String, albumName: String, albumId: Long, nowMs: Long = now()) {
        val key = albumKey(artistName, albumName)
        if (key.isEmpty()) return
        write(
            CachedNameId.serializer(),
            "remote/album-names/${key.hashCode()}.json",
            CachedNameId(key, albumId, nowMs),
        )
    }

    private fun <T> read(serializer: kotlinx.serialization.KSerializer<T>, name: String): T? {
        val text = LocalFiles.read(name) ?: return null
        return runCatching { FollowJson.decodeFromString(serializer, text) }.getOrNull()
    }

    private fun <T> write(serializer: kotlinx.serialization.KSerializer<T>, name: String, value: T) {
        LocalFiles.writeAtomic(name, FollowJson.encodeToString(serializer, value))
    }

    private fun nameKey(name: String): String = normalize(name)

    private fun albumKey(artistName: String, albumName: String): String {
        val artist = normalize(artistName)
        val album = normalize(albumName)
        return if (album.isEmpty()) "" else "$artist|$album"
    }

    private fun normalize(text: String): String =
        text.lowercase().replace(WHITESPACE_AND_PUNCTUATION, "")

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()
}

private val WHITESPACE_AND_PUNCTUATION = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")
