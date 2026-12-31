package dev.follow.music.core

import kotlinx.serialization.Serializable

/**
 * 一首可播放的曲目。
 *
 * 哔哩哔哩接口签发的音频直链带有效期，只在会话内使用，不写入磁盘；
 * 需要重新播放时按 [bvid] 重新解析。本地导入的曲目用 [localAudioUri] 引用原始文件，
 * 不经过站内解析，[pageUrl] 留空。
 */
@Serializable
data class Track(
    val id: String,
    val bvid: String?,
    val pageUrl: String,
    /** 本地音频的持久化 content URI；非空表示本地曲目，播放时直接交给 ExoPlayer。 */
    val localAudioUri: String? = null,
    val title: String,
    /** 原始艺人文本，各来源写法不同（如「A/B」「A、B」「A feat. B」）。 */
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val addedAtMs: Long = 0L,
    val lyricSource: String? = null,
    val lyricOffsetMs: Long = 0L,
    /** 曲风（如「流行-华语流行」），来自音乐标签接口；空表示未知。 */
    val genres: List<String> = emptyList(),
    /** 推荐标签（如「治愈」「放松」），与曲风来自同一接口。 */
    val tags: List<String> = emptyList(),
    /** 每分钟节拍数；0 表示未知。 */
    val bpm: Int = 0,
    /** 语种（如「国语」）；空表示未知。 */
    val language: String = "",
    /** 音乐标签是否已请求过：无结果也置真，避免每次播放重复请求。 */
    val musicMetadataFetched: Boolean = false,
    /**
     * 上次暂停时停留的位置，用于再次播放时续播。
     *
     * 只在用户主动暂停时写入，换曲、停止或播放中断时不会重新写入；
     * 小于 3 秒或距结尾不足 5 秒时不提供续播，从头开始播放。
     */
    val resumePositionMs: Long = 0L,
    /** 最近一次开始播放的时间（毫秒）。 */
    val lastPlayedAtMs: Long = 0L,
    /** 首次收听的时间（毫秒）；只写入一次，统计首次收听时读取。 */
    val firstPlayedAtMs: Long = 0L,
    /** 累计播放次数。开始播放即计一次，与收听时长分开累加。 */
    val playCount: Int = 0,
    /** 累计实际收听时长（毫秒）；拖动跳过的片段不计入。 */
    val listenedMs: Long = 0L,
    /** 元数据来源的接口名称，仅用于界面显示来源。 */
    val metadataSource: String? = null,
    /** 歌曲简介；空表示尚未获取。 */
    val description: String = "",
    /** 歌曲发行时间（毫秒）；未知时为 0。 */
    val publishedAtMs: Long = 0L,
    /**
     * 拆分后的作者名列表，由 [ArtistNames.parse] 生成。
     *
     * 界面展示、统计与歌手资料都读取它，避免各自从 [artist] 推断分隔符；
     * 老数据没有该字段时，读取曲库时按 [artist] 补齐。
     */
    val artistNames: List<String> = emptyList(),
    /**
     * 占位曲目标记：只有标题、作者与专辑，没有音频源。
     *
     * 由分享歌单导入产生，只在所属歌单中显示并提示用户自行准备音频；
     * 曲库列表、随机队列与统计都会跳过它，直到被正式曲目替换。
     */
    val pendingSource: Boolean = false,
) {
    /** 是否为本地导入的音频文件。 */
    val isLocal: Boolean
        get() = !localAudioUri.isNullOrBlank()

    /** 拆分后的作者名列表；[artistNames] 为空（老数据）时按 [artist] 解析。 */
    val artists: List<String>
        get() = artistNames.ifEmpty { ArtistNames.parse(artist) }

    /** 展示用的作者文本：「A / B / C」。 */
    val displayArtist: String
        get() = artists.joinToString(" / ")

    /** 展示用的「艺人 · 曲名」；没有作者时只显示曲名。 */
    val displayName: String
        get() = if (displayArtist.isBlank()) title else "$displayArtist · $title"
}

/** 过滤没有音频源的占位曲目，它们不参与播放、随机队列与统计。 */
fun List<Track>.playableOnly(): List<Track> = filterNot { it.pendingSource }

/** 会话内可播放的曲目：曲目本身加一条临时音频地址。 */
data class PlayableTrack(
    val track: Track,
    val audioUrl: String,
)

/** 单个词的演唱区间。 */
@Serializable
data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

/**
 * 一行歌词。
 *
 * [words] 多于一段且拼接后与 [text] 一致时才能逐字高亮，
 * 否则整行按时间轴一次性高亮，不做字符级推测。
 * [isBacking] 标记整行被圆括号包裹的和声副行，展示时作为副行右对齐并紧跟主行。
 * [speaker] 是从「名字：」前缀解析得到或从上一行继承的对唱歌手；
 * [speakerMarked] 表示该行自带前缀，界面用小标签显示 [speaker]。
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

/** 带时间轴的歌词文档，附带来源说明，供界面提示当前歌词来源。 */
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

/** 一次播放的来源，供推荐画像区分曲库、歌单与电台。 */
@Serializable
enum class PlaySource(val label: String) {
    Library("曲库"),
    Playlist("歌单"),
    Radio("电台"),
}

/** 一条播放记录。保留曲目 id、时间、收听时长、来源与是否听完。 */
@Serializable
data class PlayRecord(
    val trackId: String,
    val startedAtMs: Long,
    val listenedMs: Long = 0L,
    val source: PlaySource = PlaySource.Library,
    val completed: Boolean = false,
)

/** 用户自建歌单。只保存曲目 id，曲目本体留在曲库中。 */
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAtMs: Long = 0L,
    /** 分享导入后尚未获取元数据的歌单；为 true 时详情页提供「获取元数据」入口。 */
    val pendingMetadata: Boolean = false,
    /** 歌单简介：用户填写的文字说明，随 WebDAV 同步与分享文件一起传输。 */
    val description: String = "",
    /** 用户指定的封面地址；为空时取歌单中第一首带封面的曲目。 */
    val coverUrl: String? = null,
    /**
     * 从本歌单开始播放时累计的收听时长。
     *
     * 与曲库的逐曲时长分开计算：只有播放上下文来自这张歌单时才累加，
     * 不从曲目时长推算，避免同一首歌被多张歌单与曲库重复计入。
     */
    val listenedMs: Long = 0L,
) {
    fun contains(trackId: String): Boolean = trackIds.contains(trackId)
}

/** 获取歌单封面地址：优先使用用户指定的地址，否则取歌单中第一首带封面的曲目。 */
fun playlistCoverOf(playlist: Playlist, tracksById: Map<String, Track>): String? {
    playlist.coverUrl?.takeIf { it.isNotBlank() }?.let { return it }
    return playlist.trackIds.firstNotNullOfOrNull { id ->
        tracksById[id]?.coverUrl?.takeIf { it.isNotBlank() }
    }
}

/** 歌词检索条件：标题、艺人与时长，由曲目元数据整理得到。 */
data class LyricQuery(
    val title: String,
    val artist: String,
    val durationMs: Long,
)

/**
 * 按艺人汇总的收听统计。
 *
 * 以归一化名字为键单独保存，不依赖曲目记录：删除某首曲目后累计时长与首次收听仍保留。
 * 随曲库保存到文件，并随 WebDAV 同步传输。
 */
@Serializable
data class ArtistStat(
    val name: String,
    val listenedMs: Long = 0L,
    val playCount: Int = 0,
    val firstListenedAtMs: Long = 0L,
    val lastListenedAtMs: Long = 0L,
)
