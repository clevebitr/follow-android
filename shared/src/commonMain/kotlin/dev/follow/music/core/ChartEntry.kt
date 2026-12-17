package dev.follow.music.core

/**
 * 榜单条目。
 *
 * 只包含展示所需的信息：名次、曲名、艺人、封面与专辑。
 * 音频地址不保存在榜单中，播放时需从本地曲库或站内解析获取。
 */
data class ChartEntry(
    val rank: Int,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String? = null,
    val artists: List<ArtistRef> = emptyList(),
    val albumId: Long? = null,
) {
    /** 艺人引用：优先使用接口返回的拆分结果，[artists] 为空时按分隔符解析 [artist]。 */
    val artistRefs: List<ArtistRef>
        get() = artists.ifEmpty { ArtistNames.parse(artist).map { ArtistRef(name = it) } }
}

/** 可切换的榜单；地区固定为中国大陆，榜单标识使用网易云歌单 id。 */
enum class MusicChart(val remoteId: Long, val title: String) {
    Hot(3778678L, "热歌榜"),
    Rising(19723756L, "飙升榜"),
    New(3779629L, "新歌榜"),
}

/**
 * 在本地曲库中查找榜单条目对应的曲目。
 *
 * 先按「标题 + 艺人」的归一化文本匹配，再只按标题匹配。榜单的艺人字段常包含多位合作者，
 * 而曲库标题来自哔哩哔哩投稿标题，两者通常不能完全一致，因此第二次匹配采用包含关系。
 */
fun matchLocalTrack(tracks: List<Track>, entry: ChartEntry): Track? =
    matchLocalTrack(tracks, entry.title, entry.artist)

/**
 * 按标题与艺人匹配本地曲库；榜单条目、远程目录歌曲与趋势页共用此规则。
 *
 * 占位曲目没有音频源，不参与匹配，以保证榜单与目录条目点击后可以直接播放。
 */
fun matchLocalTrack(tracks: List<Track>, rawTitle: String, rawArtist: String): Track? {
    if (tracks.isEmpty()) return null

    val title = normalizeChartText(rawTitle)
    if (title.isEmpty()) return null
    val artist = normalizeChartText(rawArtist)
    val candidates = tracks.filterNot { it.pendingSource }
    if (candidates.isEmpty()) return null

    val exact = candidates.firstOrNull { track ->
        normalizeChartText(track.title) == title &&
            (artist.isEmpty() || track.artists.any { name -> nameMatches(name, artist) })
    }
    if (exact != null) return exact

    return candidates.firstOrNull { track ->
        val localTitle = normalizeChartText(track.title)
        localTitle.isNotEmpty() && (localTitle.contains(title) || title.contains(localTitle))
    }
}

/** 榜单与曲库对合作者的写法可能不同，对单个名字做双向包含判断。 */
private fun nameMatches(localName: String, remoteArtist: String): Boolean {
    val local = normalizeChartText(localName)
    if (local.isEmpty()) return false
    return local.contains(remoteArtist) || remoteArtist.contains(local)
}

// 正则使用常量，避免每次调用重新编译
// agents see: .agents/memories/codes/core-ChartEntry.md#匹配开销
private val BRACKET_PATTERN = Regex("""[（(【\[].*?[)）】\]]""")
private val PUNCTUATION_PATTERN = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")

/** 转为小写并去除括号内容与标点，减少不同写法造成的匹配失败。 */
private fun normalizeChartText(text: String): String = PUNCTUATION_PATTERN.replace(
    BRACKET_PATTERN.replace(text.lowercase(), ""),
    "",
)
