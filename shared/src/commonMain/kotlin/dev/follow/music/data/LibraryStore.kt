package dev.follow.music.data

import dev.follow.music.core.PlayRecord
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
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
)

private const val LIBRARY_FILE = "library.json"

object LibraryStore {

    fun load(): LibraryState {
        val text = LocalFiles.read(LIBRARY_FILE) ?: return LibraryState()
        return runCatching { FollowJson.decodeFromString<LibraryState>(text) }.getOrDefault(LibraryState())
    }

    fun save(state: LibraryState) {
        LocalFiles.write(LIBRARY_FILE, FollowJson.encodeToString(LibraryState.serializer(), state))
    }
}
