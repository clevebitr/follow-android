package dev.follow.music.data

import dev.follow.music.core.AlbumDetail
import dev.follow.music.core.ArtistAlbum
import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.RemoteSong
import dev.follow.music.net.FollowJson
import kotlinx.serialization.Serializable
import kotlin.time.Clock

// 目录缓存按 id 存文件，七天过期
// agents see: .agents/memories/codes/data-RemoteCatalogStore.md#缓存布局与过期
/**
 * 远端目录（歌手、专辑、歌曲列表）的本地文件缓存。
 *
 * 文件统一放在 `follow/remote/` 下，按网易云 id 命名。`artist-names/` 与
 * `album-names/` 子目录保存按名字查找的结果，文件名取归一化文本的哈希值，
 * 读出时校验归一化文本，避免哈希冲突时返回其他条目。
 * 缓存过期只表示需要刷新，旧数据仍可展示，网络请求失败时也不清空。
 */
object RemoteCatalogStore {

    /** 目录缓存的有效期；有效期内直接使用缓存，不发起网络请求。 */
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

    /** 判断给定时间是否仍在有效期内；写入时间晚于当前时间也视为有效，以容忍系统时间调整。 */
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

    /** 专辑名解析出的 id；键由艺人名与专辑名的归一化文本拼接而成。 */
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
