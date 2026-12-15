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
    /** 原始艺人文本，各来源写法不一（「A/B」「A、B」「A feat. B」）。 */
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val addedAtMs: Long = 0L,
    val lyricSource: String? = null,
    val lyricOffsetMs: Long = 0L,
    /**
     * 上次暂停时停留的位置，用于再次播放时续播。
     *
     * 只在用户主动暂停时写入，换曲、停止与中断播放都不产生该值；
     * 小于 3 秒或距结尾不足 5 秒时按从头播放处理。
     */
    val resumePositionMs: Long = 0L,
    /** 上次播放的时刻。 */
    val lastPlayedAtMs: Long = 0L,
    /** 首次收听的时刻；只写一次，统计「第一次听这首歌」时读它。 */
    val firstPlayedAtMs: Long = 0L,
    /** 累计播放次数。进入播放即计一次，与收听时长分开累加。 */
    val playCount: Int = 0,
    /** 累计实际收听时长；拖动跳过的片段不计入。 */
    val listenedMs: Long = 0L,
    /** 元数据来自哪家接口，仅用于界面显示来源。 */
    val metadataSource: String? = null,
    /**
     * 多作者拆分后的名字，由 [ArtistNames.parse] 生成。
     *
     * 展示、统计与歌手资料都读它，不再各自对着 [artist] 猜分隔符；
     * 老数据没有这个字段时按原始串现算，落库时会补齐。
     */
    val artistNames: List<String> = emptyList(),
) {
    /** 拆分后的作者名；字段为空（老数据）时现算一次。 */
    val artists: List<String>
        get() = artistNames.ifEmpty { ArtistNames.parse(artist) }

    /** 展示用的作者串：「A / B / C」。 */
    val displayArtist: String
        get() = artists.joinToString(" / ")

    /** 展示用的「艺人 - 曲名」。 */
    val displayName: String
        get() = if (displayArtist.isBlank()) title else "$displayArtist · $title"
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

/**
 * 一行歌词。
 *
 * [words] 多于一段且拼接后与 [text] 一致时才能逐字高亮；
 * 否则整行随时间轴一次性点亮，不做字符级推测。
 */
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

/**
 * 按艺人聚合的收听统计。
 *
 * 以归一化名字为键单独保存，不依赖曲目记录：删掉某首歌后累计时长与首次收听仍保留。
 * 随曲库落盘，并进入 WebDAV 同步载荷。
 */
@Serializable
data class ArtistStat(
    val name: String,
    val listenedMs: Long = 0L,
    val playCount: Int = 0,
    val firstListenedAtMs: Long = 0L,
    val lastListenedAtMs: Long = 0L,
)
