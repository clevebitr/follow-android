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
    LocalTrackMatcher(tracks).match(entry)

/**
 * 按标题与艺人匹配本地曲库；榜单条目、远程目录歌曲与趋势页共用此规则。
 *
 * 占位曲目没有音频源，不参与匹配，以保证榜单与目录条目点击后可以直接播放。
 */
fun matchLocalTrack(tracks: List<Track>, rawTitle: String, rawArtist: String): Track? =
    LocalTrackMatcher(tracks).match(rawTitle, rawArtist)

/**
 * 本地曲库的匹配索引。
 *
 * 曲名与艺人先归一化一次再逐条比对；逐条调用 [matchLocalTrack] 时，
 * 每个条目都要重新过滤整份曲库并归一化所有曲名，榜单几十行就会变成几十倍的正则运算。
 * 匹配规则与 [matchLocalTrack] 一致：先比标题与艺人，再退到标题互相包含。
 */
// 批量匹配复用归一化结果
// agents see: .agents/memories/codes/core-ChartEntry.md#匹配开销
class LocalTrackMatcher(tracks: List<Track>) {
    private val candidates: List<Track> = tracks.playableOnly()
    private val titles: List<String> = candidates.map { normalizeMatchText(it.title) }
    private val artists: List<List<String>> = candidates.map { track ->
        track.artists.map { name -> normalizeMatchText(name) }
    }

    /** 匹配榜单条目。 */
    fun match(entry: ChartEntry): Track? = match(entry.title, entry.artist)

    /** 按标题与艺人匹配，找不到时返回 null。 */
    fun match(rawTitle: String, rawArtist: String): Track? {
        if (candidates.isEmpty()) return null
        val title = normalizeMatchText(rawTitle)
        if (title.isEmpty()) return null
        val artist = normalizeMatchText(rawArtist)

        val exact = candidates.indices.firstOrNull { index ->
            titles[index] == title &&
                (artist.isEmpty() || artists[index].any { name -> normalizedNameMatches(name, artist) })
        }
        if (exact != null) return candidates[exact]

        val contained = candidates.indices.firstOrNull { index ->
            val localTitle = titles[index]
            localTitle.isNotEmpty() && (localTitle.contains(title) || title.contains(localTitle))
        }
        return contained?.let { candidates[it] }
    }
}
