package dev.follow.tv.core

/**
 * TV 端曲目模型。
 *
 * 只保留曲库与播放需要的字段；音频直链不写入磁盘，在线曲目每次播放时按 [pageUrl] 重新解析。
 */
data class TvTrack(
    val id: String,
    val bvid: String?,
    val pageUrl: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val addedAtMs: Long = 0L,
    /** 本地音频文件路径；非空表示本地曲目，不经过在线解析。 */
    val localAudioPath: String? = null,
    /** 占位曲目：只有元数据，没有音频源。 */
    val pendingSource: Boolean = false,
    val lyricSource: String? = null,
) {
    val isLocal: Boolean get() = !localAudioPath.isNullOrBlank()

    val artists: List<String> get() = ArtistNames.parse(artist)

    val displayArtist: String get() = ArtistNames.display(artist)

    val displayName: String get() = if (displayArtist.isBlank()) title else "$displayArtist · $title"
}

/** TV 端歌单，只保存曲目 id。 */
data class TvPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val description: String = "",
    val createdAtMs: Long = 0L,
)

/** TV 端曲库快照。 */
data class TvLibrary(
    val tracks: List<TvTrack> = emptyList(),
    val playlists: List<TvPlaylist> = emptyList(),
)

/** TV 端设置。 */
data class TvSettings(
    val receiveEnabled: Boolean = false,
    val deviceId: String = "",
)

/** 单行歌词；TV 端只处理行级时间轴与翻译。 */
data class TvLyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translation: String? = null,
)

/** 带来源说明的歌词文档。 */
data class TvLyricDocument(
    val lines: List<TvLyricLine> = emptyList(),
    val sourceLabel: String = "",
)

/** 歌词或元数据候选条目。 */
data class LyricCandidate(
    val provider: String,
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val album: String = "",
    val coverUrl: String = "",
) {
    val label: String get() = if (artist.isBlank()) title else "$artist · $title"
}

/** 本机设备信息，供 `/follow/info` 与 mDNS TXT 记录使用。 */
data class FollowDeviceInfo(
    val id: String,
    val name: String,
    val platform: String,
    val protocolVersion: Int = 1,
)
