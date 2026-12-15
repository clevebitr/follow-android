package dev.follow.music.net

import dev.follow.music.core.ArtistRef
import dev.follow.music.core.ChartEntry
import dev.follow.music.core.MusicChart
import dev.follow.music.core.secureImageUrl
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable

/**
 * 网易云排行榜。
 *
 * 走网页端的歌单详情接口：榜单在网易云内部就是一个歌单，因此用同一个接口取。
 * 返回结构在旧接口（`result`）与新接口（`playlist`）之间摇摆，两种都要认；
 * 艺人栏位也有 `ar` 与 `artists` 两种写法，同样按存在哪个取哪个。
 *
 * 榜单只用于浏览：条目里没有可播放的地址，点播放时必须落回本地曲库。
 */
object NeteaseCharts {

    private const val REFERER = "https://music.163.com/"

    @Serializable
    private data class ChartRoot(
        val playlist: ChartPlaylist? = null,
        val result: ChartPlaylist? = null,
    )

    @Serializable
    private data class ChartPlaylist(
        val name: String = "",
        val tracks: List<ChartTrack> = emptyList(),
    )

    @Serializable
    private data class ChartTrack(
        val name: String = "",
        val ar: List<ChartArtist> = emptyList(),
        val artists: List<ChartArtist> = emptyList(),
        val al: ChartAlbum? = null,
        val album: ChartAlbum? = null,
    )

    @Serializable
    private data class ChartArtist(val id: Long = 0, val name: String = "")

    @Serializable
    private data class ChartAlbum(
        val id: Long = 0,
        val name: String = "",
        val picUrl: String = "",
    )

    /** 抓取指定榜单，按接口返回顺序编名次。 */
    suspend fun fetch(chart: MusicChart, limit: Int = CHART_LIMIT): Result<List<ChartEntry>> = runCatching {
        val body = FollowHttp.get("https://music.163.com/api/playlist/detail") {
            header("Referer", REFERER)
            header("Accept", "application/json")
            parameter("id", chart.remoteId)
            parameter("n", limit)
            parameter("s", 0)
        }.bodyAsText()

        val root = runCatching { FollowJson.decodeFromString<ChartRoot>(body) }.getOrNull()
            ?: error("榜单返回无法解析")
        val playlist = root.playlist ?: root.result ?: error("榜单内容为空")

        playlist.tracks.take(limit).mapIndexed { index, track ->
            val artists = track.ar.ifEmpty { track.artists }
            val album = track.al ?: track.album
            ChartEntry(
                rank = index + 1,
                title = track.name.trim(),
                artist = artists.joinToString("/") { it.name.trim() },
                album = album?.name.orEmpty(),
                coverUrl = secureImageUrl(album?.picUrl),
                artists = artists.map { ArtistRef(it.id.takeIf { id -> id > 0L }, it.name.trim()) },
                albumId = album?.id?.takeIf { it > 0L },
            )
        }.filter { it.title.isNotEmpty() }
    }

    private const val CHART_LIMIT = 50
}
