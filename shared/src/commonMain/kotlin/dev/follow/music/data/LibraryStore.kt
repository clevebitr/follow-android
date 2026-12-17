package dev.follow.music.data

import dev.follow.music.core.ArtistStat
import dev.follow.music.core.LibrarySort
import dev.follow.music.core.PlayRecord
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.artistKey
import dev.follow.music.core.withParsedArtists
import dev.follow.music.net.FollowJson
import kotlinx.serialization.Serializable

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

private const val LIBRARY_FILE = "library.json"

object LibraryStore {

    fun load(): LibraryState {
        val text = LocalFiles.read(LIBRARY_FILE) ?: return LibraryState()
        val state = runCatching { FollowJson.decodeFromString<LibraryState>(text) }
            .getOrDefault(LibraryState())
        return state.withFirstPlayedBackfill().withParsedArtists().withArtistStatsBackfill()
    }

    fun save(state: LibraryState) {
        LocalFiles.writeAtomic(LIBRARY_FILE, FollowJson.encodeToString(LibraryState.serializer(), state))
    }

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

    private fun earlierTimestamp(a: Long, b: Long): Long = when {
        a <= 0L -> b
        b <= 0L -> a
        else -> minOf(a, b)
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
