package dev.follow.music.core

import kotlinx.serialization.Serializable

/**
 * 一首可播放的曲目。
 *
 * 音频直链由哔哩哔哩接口临时签发，带有效期，因此只在会话内使用，不写入磁盘；
 * 需要重新播放时按 [bvid] 重新解析。
 */
@Serializable
data class Track(
    val id: String,
    val bvid: String?,
    val pageUrl: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val addedAtMs: Long = 0L,
    val lyricSource: String? = null,
    val lyricOffsetMs: Long = 0L,
    /** 上次播到的位置，用于续播；小于 3 秒或接近结尾时忽略。 */
    val resumePositionMs: Long = 0L,
    val lastPlayedAtMs: Long = 0L,
    /** 累计播放次数。进入播放即计一次，与收听时长分开累加。 */
    val playCount: Int = 0,
    /** 累计实际收听时长；拖动跳过的片段不计入。 */
    val listenedMs: Long = 0L,
    /** 元数据来自哪家接口，仅用于界面显示来源。 */
    val metadataSource: String? = null,
) {
    /** 展示用的「艺人 - 曲名」。 */
    val displayName: String
        get() = if (artist.isBlank()) title else "$artist · $title"
}

/** 会话内可播放的曲目：曲目本体加一条临时音频地址。 */
data class PlayableTrack(
    val track: Track,
    val audioUrl: String,
)

/** 单个词的演唱区间。整行没有词级时间轴时为空。 */
@Serializable
data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

/** 一行歌词。[words] 非空表示可做逐字高亮，否则整行一起点亮。 */
@Serializable
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val translation: String? = null,
) {
    val hasWordTiming: Boolean
        get() = words.size > 1
}

/** 一份带时间轴的歌词，附带来源说明，便于界面上提示当前用的是哪家。 */
@Serializable
data class LyricDocument(
    val lines: List<LyricLine>,
    val sourceLabel: String,
) {
    val lastEndMs: Long
        get() = lines.lastOrNull()?.endMs ?: 0L

    companion object {
        val Empty = LyricDocument(emptyList(), "")
    }
}

/** 一条播放记录。只保留曲目 id 与时间，供统计页做趋势聚合。 */
@Serializable
data class PlayRecord(
    val trackId: String,
    val startedAtMs: Long,
    val listenedMs: Long = 0L,
)

/** 用户自建歌单。只保存曲目 id，曲目本体留在曲库里。 */
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAtMs: Long = 0L,
) {
    fun contains(trackId: String): Boolean = trackIds.contains(trackId)
}

/** 歌词检索条件：标题与艺人，由曲目元数据清洗得到。 */
data class LyricQuery(
    val title: String,
    val artist: String,
    val durationMs: Long,
)
