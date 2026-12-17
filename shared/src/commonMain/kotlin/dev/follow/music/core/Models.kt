package dev.follow.music.core

import kotlinx.serialization.Serializable

/**
 * 一首可播放的曲目。
 *
 * 音频直链由哔哩哔哩接口临时签发，带有效期，因此只在会话内使用，不写入磁盘；
 * 需要重新播放时按 [bvid] 重新解析。本地导入的曲目用 [localAudioUri] 引用原始文件，
 * 不经过站内解析，`pageUrl` 留空。
 */
@Serializable
data class Track(
    val id: String,
    val bvid: String?,
    val pageUrl: String,
    /** 本地音频的持久化 content URI；非空即本地曲目，播放时直接交给 ExoPlayer。 */
    val localAudioUri: String? = null,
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
    /**
     * 占位曲目：只有标题、作者与专辑，没有音频源。
     *
     * 由分享歌单导入产生，只在所属歌单里展示并提示用户自行准备音频；
     * 曲库列表、随机队列与统计都跳过它，导入链接认领后才转为正式曲目。
     */
    val pendingSource: Boolean = false,
) {
    /** 是否是本地导入的音频文件。 */
    val isLocal: Boolean
        get() = !localAudioUri.isNullOrBlank()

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
 * [isBacking] 标记整行被圆括号包裹的和声/对唱副行，展示时作为副行右对齐并紧跟主行。
 * [speaker] 是从「名字：」前缀解析或向后继承得到的对唱歌手/角色；
 * [speakerMarked] 表示该行自带前缀，界面在小标签上显示 [speaker]。
 */
@Serializable
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val translation: String? = null,
    val isBacking: Boolean = false,
    val speaker: String? = null,
    val speakerMarked: Boolean = false,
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
    /** 分享导入后尚未获取元数据的预处理歌单；为真时详情页给出「获取元数据」入口。 */
    val pendingMetadata: Boolean = false,
    /** 歌单简介：用户手写的一句话说明，随 WebDAV 同步与分享文件一起带出。 */
    val description: String = "",
    /** 用户指定的封面地址；为空时取歌单里第一首带封面的曲目。 */
    val coverUrl: String? = null,
    /**
     * 从本歌单开始播放时累计的收听时长。
     *
     * 与曲库的逐曲时长分开计算：只有播放上下文来自这张歌单时才累加，
     * 不从曲目时长反推，避免同一首歌被多张歌单与曲库重复计入。
     */
    val listenedMs: Long = 0L,
) {
    fun contains(trackId: String): Boolean = trackIds.contains(trackId)
}

/** 歌单封面：用户指定优先，否则取歌单里第一首带封面的曲目。 */
fun playlistCoverOf(playlist: Playlist, tracksById: Map<String, Track>): String? {
    playlist.coverUrl?.takeIf { it.isNotBlank() }?.let { return it }
    return playlist.trackIds.firstNotNullOfOrNull { id ->
        tracksById[id]?.coverUrl?.takeIf { it.isNotBlank() }
    }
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
 * 随曲库保存到文件，并进入 WebDAV 同步载荷。
 */
@Serializable
data class ArtistStat(
    val name: String,
    val listenedMs: Long = 0L,
    val playCount: Int = 0,
    val firstListenedAtMs: Long = 0L,
    val lastListenedAtMs: Long = 0L,
)
