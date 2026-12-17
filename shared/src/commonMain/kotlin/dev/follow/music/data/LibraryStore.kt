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
 * 曲库持久化。
 *
 * 只保存解析得到的元数据；音频直链有时效，重启后一律重新解析，
 * 因此磁盘上不出现任何播放地址。
 */
@Serializable
data class LibraryState(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val currentTrackId: String? = null,
    /** 近期播放记录，按时间升序，仅保留有限条数供统计页使用。 */
    val history: List<PlayRecord> = emptyList(),
    /** 曲库页用网格还是列表；随曲库一起保存到文件，进播放页或重启都保持。 */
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
     * 补齐缺失的多作者拆分。
     *
     * 早期曲库只存整串艺人，读盘时按同一条规则拆一次；之后写入的曲目都带着结果，
     * 因此这里只在字段为空时动手，不做无谓的重算。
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
     * 老版本只有每首歌的统计，首次读到新版本时按曲库里的名字与统计推一份出来；
     * 已经在库里的艺人键不再重算，后续增量由播放流程维护。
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
     * 早期版本没有这个字段，只能用播放记录里最早的一条倒推；倒推不到就留零，
     * 界面上显示为尚无记录，而不是杜撰一个时间。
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
