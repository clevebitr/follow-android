package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import io.ktor.client.request.get
import kotlinx.serialization.Serializable

/** 一条候选歌词，用于自动匹配与手动换源。 */
@Serializable
data class LyricCandidate(
    val provider: String,
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val album: String = "",
    /** 部分源直接在搜索结果里给出封面，取不到的留空，选中时再补。 */
    val coverUrl: String = "",
    /** 是否含逐字时间轴（yrc）；手动筛选歌词时用于特别标记。 */
    val wordSync: Boolean = false,
) {
    val label: String
        get() = if (artist.isBlank()) title else "$artist · $title"
}

/**
 * 歌词源。
 *
 * 网易云与 QQ 音乐都只提供网页端私有接口，这里仅读取用户本来就能看到的歌词文本，
 * 不涉及音频流。接口随时可能调整，因此各源独立失败、互不影响，取不到时由上层换源。
 */
// QQ 搜索需兼容两套字段名
// agents see: .agents/memories/codes/lyrics-LyricSources.md#QQ 搜索的两套字段名
// 各歌词源须独立失败
// agents see: .agents/memories/codes/lyrics-LyricSources.md#两家歌词源的实际差异
interface LyricProvider {
    val id: String
    val displayName: String

    suspend fun search(term: String, limit: Int = 8): List<LyricCandidate>

    suspend fun fetch(candidate: LyricCandidate): LyricDocument?

    /** 判断候选是否含逐字歌词；默认返回 false，只有支持逐字的源会覆盖。 */
    suspend fun hasWordSync(candidate: LyricCandidate): Boolean = false
}

/** 按 id 取回歌词源实例。 */
fun lyricProvider(id: String): LyricProvider? = when (id.lowercase()) {
    NeteaseProvider.id, "neteasecloudmusic" -> NeteaseProvider
    QqMusicProvider.id, "qqmusic" -> QqMusicProvider
    else -> null
}

val AllLyricProviders: List<LyricProvider> = listOf(NeteaseProvider, QqMusicProvider)
