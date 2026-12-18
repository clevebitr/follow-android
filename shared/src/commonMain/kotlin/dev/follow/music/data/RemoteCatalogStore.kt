package dev.follow.music.data

import dev.follow.music.core.AlbumDetail
import dev.follow.music.core.ArtistAlbum
import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.SEVEN_DAYS_MS
import dev.follow.music.core.isWithinTtl
import dev.follow.music.core.normalizePunctuationText
import dev.follow.music.net.FollowJson
import kotlin.time.Clock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

// 目录缓存存在 remote_cache 表，按类型与主键寻址
// agents see: .agents/memories/codes/data-FollowDatabase.md#远端目录缓存
/**
 * 远端目录（歌手、专辑、歌曲列表）的本地缓存。
 *
 * 数据存放在数据库的 `remote_cache` 表中，按类型（kind）与主键（key）寻址：
 * 歌手与专辑按网易云 id，按名字查找的结果直接使用归一化文本作为主键，
 * 不再需要哈希，也就不会出现哈希冲突时返回其他条目的问题。
 * 缓存过期只表示需要刷新，旧数据仍可展示，网络请求失败时也不清空。
 */
object RemoteCatalogStore {

    /** 目录缓存的有效期；有效期内直接使用缓存，不发起网络请求。 */
    const val TTL_MS = SEVEN_DAYS_MS

    private const val KIND_ARTIST = "artist"
    private const val KIND_ARTIST_NAME = "artist-name"
    private const val KIND_ARTIST_ALBUMS = "artist-albums"
    private const val KIND_ARTIST_SONGS = "artist-songs"
    private const val KIND_ALBUM = "album"
    private const val KIND_ALBUM_NAME = "album-name"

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
        isWithinTtl(fetchedAtMs, nowMs, TTL_MS)

    fun loadArtistProfile(artistId: Long): CachedArtistProfile? =
        read(KIND_ARTIST, artistId.toString(), CachedArtistProfile.serializer())

    fun saveArtistProfile(profile: ArtistProfile, nowMs: Long = now()) {
        val id = profile.artistId ?: return
        write(KIND_ARTIST, id.toString(), CachedArtistProfile.serializer(), CachedArtistProfile(profile, nowMs), nowMs)
    }

    fun loadArtistProfileByName(name: String): CachedArtistProfile? {
        val key = nameKey(name)
        if (key.isEmpty()) return null
        return read(KIND_ARTIST_NAME, key, CachedArtistProfile.serializer())
    }

    fun saveArtistProfileByName(profile: ArtistProfile, nowMs: Long = now()) {
        val key = nameKey(profile.name)
        if (key.isEmpty()) return
        write(
            KIND_ARTIST_NAME,
            key,
            CachedArtistProfile.serializer(),
            CachedArtistProfile(profile, nowMs),
            nowMs,
        )
    }

    fun loadArtistAlbums(artistId: Long): CachedArtistAlbums? =
        read(KIND_ARTIST_ALBUMS, artistId.toString(), CachedArtistAlbums.serializer())

    fun saveArtistAlbums(artistId: Long, albums: List<ArtistAlbum>, hasMore: Boolean, nowMs: Long = now()) {
        write(
            KIND_ARTIST_ALBUMS,
            artistId.toString(),
            CachedArtistAlbums.serializer(),
            CachedArtistAlbums(artistId, albums, hasMore, nowMs),
            nowMs,
        )
    }

    fun loadArtistSongs(artistId: Long): CachedArtistSongs? =
        read(KIND_ARTIST_SONGS, artistId.toString(), CachedArtistSongs.serializer())

    fun saveArtistSongs(
        artistId: Long,
        songs: List<RemoteSong>,
        total: Int,
        hasMore: Boolean,
        nowMs: Long = now(),
    ) {
        write(
            KIND_ARTIST_SONGS,
            artistId.toString(),
            CachedArtistSongs.serializer(),
            CachedArtistSongs(artistId, songs, total, hasMore, nowMs),
            nowMs,
        )
    }

    fun loadAlbum(albumId: Long): CachedAlbumDetail? =
        read(KIND_ALBUM, albumId.toString(), CachedAlbumDetail.serializer())

    fun saveAlbum(album: AlbumDetail, nowMs: Long = now()) {
        write(
            KIND_ALBUM,
            album.id.toString(),
            CachedAlbumDetail.serializer(),
            CachedAlbumDetail(album, nowMs),
            nowMs,
        )
    }

    /** 专辑名解析出的 id；键由艺人名与专辑名的归一化文本拼接而成。 */
    fun loadAlbumId(artistName: String, albumName: String): CachedNameId? {
        val key = albumKey(artistName, albumName)
        if (key.isEmpty()) return null
        return read(KIND_ALBUM_NAME, key, CachedNameId.serializer())
    }

    fun saveAlbumId(artistName: String, albumName: String, albumId: Long, nowMs: Long = now()) {
        val key = albumKey(artistName, albumName)
        if (key.isEmpty()) return
        write(KIND_ALBUM_NAME, key, CachedNameId.serializer(), CachedNameId(key, albumId, nowMs), nowMs)
    }

    /** 清理全部目录缓存，供存储管理里的「清理缓存」调用。 */
    fun clear() {
        FollowDatabase.exec("DELETE FROM remote_cache")
    }

    /** 旧版把缓存写成 `remote/` 下的 JSON 文件，首次读取时整体导入数据库。 */
    internal fun importLegacyFiles() {
        importKind("remote/artists/", KIND_ARTIST, CachedArtistProfile.serializer()) { row ->
            row.profile.artistId?.toString().orEmpty().takeIf { it.isNotEmpty() }
        }
        importKind("remote/artist-names/", KIND_ARTIST_NAME, CachedArtistProfile.serializer()) { row ->
            nameKey(row.profile.name).takeIf { it.isNotEmpty() }
        }
        importKind("remote/artist-albums/", KIND_ARTIST_ALBUMS, CachedArtistAlbums.serializer()) { row ->
            row.artistId.toString()
        }
        importKind("remote/artist-songs/", KIND_ARTIST_SONGS, CachedArtistSongs.serializer()) { row ->
            row.artistId.toString()
        }
        importKind("remote/albums/", KIND_ALBUM, CachedAlbumDetail.serializer()) { row -> row.album.id.toString() }
        importKind("remote/album-names/", KIND_ALBUM_NAME, CachedNameId.serializer()) { row ->
            row.key.takeIf { it.isNotEmpty() }
        }
    }

    private fun <T> importKind(
        directory: String,
        kind: String,
        serializer: KSerializer<T>,
        keyOf: (T) -> String?,
    ) {
        val files = LocalFiles.list(directory)
        if (files.isEmpty()) return
        FollowDatabase.transaction {
            for (file in files) {
                val text = LocalFiles.read(directory + file) ?: continue
                val value = runCatching { FollowJson.decodeFromString(serializer, text) }.getOrNull() ?: continue
                val key = keyOf(value) ?: continue
                FollowDatabase.exec(
                    "INSERT OR REPLACE INTO remote_cache (kind, key, fetched_at, payload) VALUES (?, ?, ?, ?)",
                    listOf(kind, key, fetchedAtOf(value), FollowJson.encodeToString(serializer, value)),
                )
                LocalFiles.remove(directory + file)
            }
        }
    }

    /** 各缓存对象的时间字段名统一是 `fetchedAtMs`，导入时按反射取值会失去可读性，改为逐类型提取。 */
    private fun fetchedAtOf(value: Any): String = when (value) {
        is CachedArtistProfile -> value.fetchedAtMs
        is CachedArtistAlbums -> value.fetchedAtMs
        is CachedArtistSongs -> value.fetchedAtMs
        is CachedAlbumDetail -> value.fetchedAtMs
        is CachedNameId -> value.fetchedAtMs
        else -> 0L
    }.toString()

    private fun <T> read(kind: String, key: String, serializer: KSerializer<T>): T? {
        val text = FollowDatabase.query(
            "SELECT payload FROM remote_cache WHERE kind = ? AND key = ?",
            listOf(kind, key),
        ).firstOrNull()?.stringOrNull("payload") ?: return null
        return runCatching { FollowJson.decodeFromString(serializer, text) }.getOrNull()
    }

    private fun <T> write(kind: String, key: String, serializer: KSerializer<T>, value: T, fetchedAtMs: Long) {
        FollowDatabase.exec(
            "INSERT OR REPLACE INTO remote_cache (kind, key, fetched_at, payload) VALUES (?, ?, ?, ?)",
            listOf(kind, key, fetchedAtMs.toString(), FollowJson.encodeToString(serializer, value)),
        )
    }

    private fun nameKey(name: String): String = normalizePunctuationText(name)

    private fun albumKey(artistName: String, albumName: String): String {
        val artist = normalizePunctuationText(artistName)
        val album = normalizePunctuationText(albumName)
        return if (album.isEmpty()) "" else "$artist|$album"
    }

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()
}
