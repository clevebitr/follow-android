package dev.follow.music.core

/**
 * 榜单条目。
 *
 * 只承载「看」需要的信息：名次、曲名、艺人、封面与专辑。
 * 音频地址不在榜单里，想听要落回数据来源——本地曲库或站内解析。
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
    /** 可点的艺人引用：接口给了拆分结果就用它，老数据按分隔符现拆。 */
    val artistRefs: List<ArtistRef>
        get() = artists.ifEmpty { ArtistNames.parse(artist).map { ArtistRef(name = it) } }
}

/** 可供切换的榜单；地区固定为中国大陆，榜单标识沿用网易云的歌单 id。 */
enum class MusicChart(val remoteId: Long, val title: String) {
    Hot(3778678L, "热歌榜"),
    Rising(19723756L, "飙升榜"),
    New(3779629L, "新歌榜"),
}

/**
 * 在本地曲库里找榜单条目对应的曲目。
 *
 * 先比「标题 + 艺人」的归一化文本，再退到只比标题：榜单里的艺人栏位常带多位合作者，
 * 而曲库标题来自哔哩哔哩投稿标题，两者很难完全一致，因此退回包含关系匹配。
 */
fun matchLocalTrack(tracks: List<Track>, entry: ChartEntry): Track? =
    matchLocalTrack(tracks, entry.title, entry.artist)

/**
 * 按标题与艺人匹配本地曲库；榜单条目、远程目录歌曲与趋势页共用这条规则。
 *
 * 占位曲目没有音频源，不参与匹配：榜单与目录条目点下去要能直接播放。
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

/** 榜单里的合作者常与曲库写法不同，单个名字对单个名字做包含判断即可。 */
private fun nameMatches(localName: String, remoteArtist: String): Boolean {
    val local = normalizeChartText(localName)
    if (local.isEmpty()) return false
    return local.contains(remoteArtist) || remoteArtist.contains(local)
}

// 正则不要写成内联字面量，每行每帧都会重新编译
// agents see: .agents/memories/codes/core-ChartEntry.md#匹配开销
private val BRACKET_PATTERN = Regex("""[（(【\[].*?[)）】\]]""")
private val PUNCTUATION_PATTERN = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")

/** 去掉空白、连字符与括号内容，统一大小写，避免《》与空格造成的不匹配。 */
private fun normalizeChartText(text: String): String = PUNCTUATION_PATTERN.replace(
    BRACKET_PATTERN.replace(text.lowercase(), ""),
    "",
)
