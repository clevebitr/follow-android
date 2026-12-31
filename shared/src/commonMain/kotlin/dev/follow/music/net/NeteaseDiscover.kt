package dev.follow.music.net

import dev.follow.music.core.AppLog
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.DiscoveryEntry
import dev.follow.music.core.DiscoveryQuery
import dev.follow.music.core.secureImageUrl
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * 发现新歌的网易云搜索。
 *
 * 只取展示用元数据，不提供音频地址；多个关键词依次搜索并交错合并结果，
 * 单个关键词失败时记录日志并继续，全部失败才抛出最后一个错误。
 */
object NeteaseDiscover {

    private const val PER_QUERY_LIMIT = 8

    @Serializable
    private data class SearchResult(
        val songs: List<SearchSong> = emptyList(),
    )

    @Serializable
    private data class SearchSong(
        val id: Long = 0,
        val name: String = "",
        val ar: List<SearchArtist> = emptyList(),
        val artists: List<SearchArtist> = emptyList(),
        val al: SearchAlbum? = null,
        val album: SearchAlbum? = null,
        val dt: Long = 0,
        val duration: Long = 0,
    )

    @Serializable
    private data class SearchArtist(
        val id: Long = 0,
        val name: String = "",
    )

    @Serializable
    private data class SearchAlbum(
        val id: Long = 0,
        val name: String = "",
        val picUrl: String = "",
    )

    suspend fun fetch(
        queries: List<DiscoveryQuery>,
        limitPerQuery: Int = PER_QUERY_LIMIT,
    ): List<DiscoveryEntry> {
        if (queries.isEmpty()) return emptyList()
        val batches = mutableListOf<List<DiscoveryEntry>>()
        var lastError: Throwable? = null
        for (query in queries) {
            val fetched = runCatching {
                val result = NeteaseSearch.search(query.term, NeteaseSearch.TYPE_SONG, limitPerQuery)
                parse(result, query.reason)
            }
            fetched.onSuccess { entries ->
                if (entries.isNotEmpty()) batches += entries
            }.onFailure { error ->
                lastError = error
                AppLog.warn("discover", "发现新歌搜索失败：${query.term} / ${error.message}")
            }
        }
        if (batches.isEmpty()) {
            lastError?.let { throw it }
            return emptyList()
        }
        // 按各关键词的结果顺序交错排列，避免第一批结果占满整个列表。
        val merged = ArrayList<DiscoveryEntry>()
        val longest = batches.maxOfOrNull { it.size } ?: 0
        for (index in 0 until longest) {
            for (batch in batches) {
                batch.getOrNull(index)?.let { merged += it }
            }
        }
        return merged
    }

    private fun parse(result: JsonObject, reason: String): List<DiscoveryEntry> {
        val parsed = runCatching { FollowJson.decodeFromJsonElement<SearchResult>(result) }.getOrNull()
            ?: return emptyList()
        return parsed.songs.mapNotNull { song ->
            val title = song.name.trim()
            if (title.isEmpty()) return@mapNotNull null
            val artists = song.ar.ifEmpty { song.artists }.filter { it.name.isNotBlank() }
            val album = song.al ?: song.album
            DiscoveryEntry(
                title = title,
                artist = artists.joinToString("/") { it.name.trim() },
                album = album?.name.orEmpty(),
                coverUrl = secureImageUrl(album?.picUrl),
                durationMs = if (song.dt > 0) song.dt else song.duration,
                artists = artists.map { ArtistRef(it.id.takeIf { id -> id > 0L }, it.name.trim()) },
                albumId = album?.id?.takeIf { it > 0L },
                reason = reason,
            )
        }
    }
}
