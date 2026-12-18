package dev.follow.music.data

import dev.follow.music.core.ArtistStat
import dev.follow.music.core.LibrarySort
import dev.follow.music.core.PlayRecord
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.artistKey
import dev.follow.music.core.earlierTimestamp
import dev.follow.music.core.withParsedArtists
import dev.follow.music.net.FollowJson
import kotlinx.serialization.Serializable

// 曲库按行存表，写回时只改变化过的行
// agents see: .agents/memories/codes/data-FollowDatabase.md#曲库分表与增量写回
/**
 * 曲库持久化数据。
 *
 * 只保存解析得到的元数据；音频直链会过期，重启后需要重新解析，
 * 因此不保存播放地址。
 */
@Serializable
data class LibraryState(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val currentTrackId: String? = null,
    /** 近期播放记录，按时间升序，仅保留有限条数供统计页使用。 */
    val history: List<PlayRecord> = emptyList(),
    /** 曲库页使用网格还是列表；随曲库一起保存到文件，进入播放页或重启后仍保持。 */
    val libraryGrid: Boolean = false,
    /** 曲库页的排序方式；与视图模式同样随曲库保存到文件，缺省按最近添加。 */
    val librarySort: LibrarySort = LibrarySort.Default,
    /** 按艺人聚合的收听统计；随曲库保存到文件并进入 WebDAV 同步。 */
    val artistStats: List<ArtistStat> = emptyList(),
)

/** 曲库里不占表的部分：当前曲目、视图模式与排序方式，整体作为一行键值保存。 */
@Serializable
private data class LibraryMeta(
    val currentTrackId: String? = null,
    val libraryGrid: Boolean = false,
    val librarySort: LibrarySort = LibrarySort.Default,
)

private const val LIBRARY_META_KEY = "library.meta"

/** 旧版曲库存放的文件名，首次读取时导入数据库后删除。 */
private const val LIBRARY_LEGACY_FILE = "library.json"

object LibraryStore {

    /** 上次写入数据库的快照，用于计算需要改动的行；进程内只保留一份。 */
    private var lastSaved: LibraryState? = null

    @Synchronized
    fun load(): LibraryState {
        val state = readFromDatabase() ?: importLegacyFile() ?: LibraryState()
        val normalized = state.withFirstPlayedBackfill().withParsedArtists().withArtistStatsBackfill()
        lastSaved = normalized
        return normalized
    }

    @Synchronized
    fun save(state: LibraryState) {
        val previous = lastSaved
        FollowDatabase.transaction {
            saveTracks(state.tracks, previous?.tracks.orEmpty())
            savePlaylists(state.playlists, previous?.playlists.orEmpty())
            if (previous == null || previous.history != state.history) saveHistory(state.history)
            if (previous == null || previous.artistStats != state.artistStats) {
                saveArtistStats(state.artistStats, previous?.artistStats.orEmpty())
            }
            writeDbJson(
                LIBRARY_META_KEY,
                LibraryMeta.serializer(),
                LibraryMeta(state.currentTrackId, state.libraryGrid, state.librarySort),
            )
        }
        lastSaved = state
    }

    private fun readFromDatabase(): LibraryState? {
        val tracks = FollowDatabase.query("SELECT payload FROM tracks ORDER BY position")
            .mapNotNull { decode(Track.serializer(), it.string("payload")) }
        val playlists = FollowDatabase.query("SELECT payload FROM playlists ORDER BY position")
            .mapNotNull { decode(Playlist.serializer(), it.string("payload")) }
        val history = FollowDatabase.query("SELECT payload FROM play_history ORDER BY position")
            .mapNotNull { decode(PlayRecord.serializer(), it.string("payload")) }
        val artistStats = FollowDatabase.query("SELECT payload FROM artist_stats")
            .mapNotNull { decode(ArtistStat.serializer(), it.string("payload")) }
        val metaText = FollowDatabase.readKey(LIBRARY_META_KEY)
        if (tracks.isEmpty() && playlists.isEmpty() && history.isEmpty() &&
            artistStats.isEmpty() && metaText == null
        ) {
            return null
        }
        val meta = metaText?.let { decode(LibraryMeta.serializer(), it) } ?: LibraryMeta()
        return LibraryState(
            tracks = tracks,
            playlists = playlists,
            currentTrackId = meta.currentTrackId,
            history = history,
            libraryGrid = meta.libraryGrid,
            librarySort = meta.librarySort,
            artistStats = artistStats,
        )
    }

    /** 旧版整库存在一个 JSON 文件里，首次启动时导入数据库并删除旧文件。 */
    private fun importLegacyFile(): LibraryState? {
        val text = LocalFiles.read(LIBRARY_LEGACY_FILE) ?: return null
        val legacy = decode(LibraryState.serializer(), text) ?: return null
        save(legacy)
        LocalFiles.remove(LIBRARY_LEGACY_FILE)
        return legacy
    }

    private fun saveTracks(tracks: List<Track>, previous: List<Track>) {
        val previousRows = previous.withIndex().associate { it.value.id to it }
        val keptIds = tracks.map { it.id }.toSet()
        tracks.forEachIndexed { index, track ->
            val old = previousRows[track.id]
            // 内容与位置都没变时跳过写入
            if (old != null && old.index == index && old.value == track) return@forEachIndexed
            FollowDatabase.exec(
                "INSERT OR REPLACE INTO tracks (id, position, payload) VALUES (?, ?, ?)",
                listOf(track.id, index.toString(), FollowJson.encodeToString(Track.serializer(), track)),
            )
        }
        previous.filter { it.id !in keptIds }.forEach { stale ->
            FollowDatabase.exec("DELETE FROM tracks WHERE id = ?", listOf(stale.id))
        }
    }

    private fun savePlaylists(playlists: List<Playlist>, previous: List<Playlist>) {
        val previousRows = previous.withIndex().associate { it.value.id to it }
        val keptIds = playlists.map { it.id }.toSet()
        playlists.forEachIndexed { index, playlist ->
            val old = previousRows[playlist.id]
            if (old != null && old.index == index && old.value == playlist) return@forEachIndexed
            FollowDatabase.exec(
                "INSERT OR REPLACE INTO playlists (id, position, payload) VALUES (?, ?, ?)",
                listOf(playlist.id, index.toString(), FollowJson.encodeToString(Playlist.serializer(), playlist)),
            )
        }
        previous.filter { it.id !in keptIds }.forEach { stale ->
            FollowDatabase.exec("DELETE FROM playlists WHERE id = ?", listOf(stale.id))
        }
    }

    private fun saveHistory(history: List<PlayRecord>) {
        FollowDatabase.exec("DELETE FROM play_history")
        history.forEachIndexed { index, record ->
            FollowDatabase.exec(
                "INSERT INTO play_history (position, started_at, payload) VALUES (?, ?, ?)",
                listOf(
                    index.toString(),
                    record.startedAtMs.toString(),
                    FollowJson.encodeToString(PlayRecord.serializer(), record),
                ),
            )
        }
    }

    private fun saveArtistStats(stats: List<ArtistStat>, previous: List<ArtistStat>) {
        val previousByKey = previous.associateBy { artistKey(it.name) }
        val keptKeys = stats.map { artistKey(it.name) }.toSet()
        stats.forEach { stat ->
            val key = artistKey(stat.name)
            if (previousByKey[key] == stat) return@forEach
            FollowDatabase.exec(
                "INSERT OR REPLACE INTO artist_stats (key, payload) VALUES (?, ?)",
                listOf(key, FollowJson.encodeToString(ArtistStat.serializer(), stat)),
            )
        }
        previous.map { artistKey(it.name) }.filter { it !in keptKeys }.forEach { stale ->
            FollowDatabase.exec("DELETE FROM artist_stats WHERE key = ?", listOf(stale))
        }
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, text: String): T? =
        runCatching { FollowJson.decodeFromString(serializer, text) }.getOrNull()

    /**
     * 补齐缺失的多作者拆分字段。
     *
     * 旧数据只保存整串艺人，读取时按统一规则拆分一次；新写入的曲目已包含拆分结果，
     * 因此只在字段为空时处理。
     */
    private fun LibraryState.withParsedArtists(): LibraryState {
        if (tracks.none { it.artistNames.isEmpty() && it.artist.isNotBlank() }) return this
        return copy(
            tracks = tracks.map { track ->
                if (track.artistNames.isEmpty()) track.withParsedArtists() else track
            },
        )
    }

    /**
     * 补齐缺失的艺人统计。
     *
     * 旧数据只有每首歌的统计，读取时根据曲库中的艺人与统计生成；
     * 已有艺人键不重新计算，后续增量由播放流程维护。
     */
    private fun LibraryState.withArtistStatsBackfill(): LibraryState {
        val existingKeys = artistStats.map { artistKey(it.name) }.toSet()
        val derived = mutableMapOf<String, ArtistStat>()

        for (track in tracks) {
            if (track.listenedMs <= 0L && track.playCount <= 0 && track.firstPlayedAtMs <= 0L) continue
            for (raw in track.artists) {
                val key = artistKey(raw)
                if (key.isEmpty() || key in existingKeys) continue
                val previous = derived[key]
                derived[key] = ArtistStat(
                    name = previous?.name ?: raw,
                    listenedMs = (previous?.listenedMs ?: 0L) + track.listenedMs,
                    playCount = (previous?.playCount ?: 0) + track.playCount,
                    firstListenedAtMs = earlierTimestamp(previous?.firstListenedAtMs ?: 0L, track.firstPlayedAtMs),
                    lastListenedAtMs = maxOf(previous?.lastListenedAtMs ?: 0L, track.lastPlayedAtMs),
                )
            }
        }

        return if (derived.isEmpty()) this else copy(artistStats = artistStats + derived.values)
    }

    /**
     * 补齐缺失的首次收听时间。
     *
     * 旧数据没有该字段时，使用播放记录中最早的一条推断；无法推断时保持为 0，
     * 界面显示为尚无记录。
     */
    private fun LibraryState.withFirstPlayedBackfill(): LibraryState {
        if (history.isEmpty() || tracks.none { it.firstPlayedAtMs == 0L }) return this

        val earliest = history
            .groupBy { it.trackId }
            .mapValues { (_, records) -> records.minOf { it.startedAtMs } }

        return copy(
            tracks = tracks.map { track ->
                when {
                    track.firstPlayedAtMs > 0L -> track
                    else -> track.copy(firstPlayedAtMs = earliest[track.id] ?: 0L)
                }
            },
        )
    }
}
