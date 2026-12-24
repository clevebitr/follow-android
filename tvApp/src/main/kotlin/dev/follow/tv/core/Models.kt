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
    /** 歌词偏移，单位毫秒；歌词显示时间 = 播放位置 - 偏移。 */
    val lyricOffsetMs: Long = 0L,
    /** 曲风，来自音乐标签接口；空表示未知。 */
    val genres: List<String> = emptyList(),
    /** 推荐标签，来自音乐标签接口；空表示未知。 */
    val tags: List<String> = emptyList(),
    /** 每分钟节拍数；0 表示未知。 */
    val bpm: Int = 0,
    /** 语种；空表示未知。 */
    val language: String = "",
    /** 是否已请求过音乐标签，避免每次播放重复请求。 */
    val musicMetadataFetched: Boolean = false,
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

/** 曲目的音乐标签：曲风、推荐标签、BPM 与语种；缺失项用空值表示。 */
data class TvMusicMetadata(
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val bpm: Int = 0,
    val language: String = "",
) {
    val hasAny: Boolean
        get() = genres.isNotEmpty() || tags.isNotEmpty() || bpm > 0 || language.isNotBlank()

    val isComplete: Boolean
        get() = genres.isNotEmpty() && bpm > 0 && language.isNotBlank()
}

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
