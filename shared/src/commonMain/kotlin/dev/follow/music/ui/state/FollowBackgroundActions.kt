package dev.follow.music.ui.state

import dev.follow.music.core.AlbumDetail
import dev.follow.music.core.AppLog
import dev.follow.music.core.Track
import dev.follow.music.data.RemoteCatalogStore
import dev.follow.music.metadata.TrackMetadataLoader
import dev.follow.music.net.NeteaseCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 歌曲背景优先取腾讯音乐详情，缺项时用网易云专辑资料补全
/**
 * 获取当前曲目的背景信息：歌曲简介、唱片公司、发行时间与专辑介绍。
 *
 * 歌曲简介优先用腾讯音乐歌曲详情的简介与发行资料；缺专辑介绍时再按专辑名查网易云专辑并复用目录缓存。
 * 已有会话缓存直接返回，切换曲目时按请求编号丢弃旧结果；失败只记日志，不向界面报错。
 */
fun FollowAppState.loadTrackBackground(trackId: String) {
    val track = trackById(trackId) ?: return
    val current = trackBackground
    if (current.trackId == trackId && (current.loading || current.info != null)) return
    trackBackgroundCache[trackId]?.let { cached ->
        trackBackground = TrackBackgroundState(trackId = trackId, info = cached)
        return
    }

    val token = ++backgroundRequestToken
    trackBackground = TrackBackgroundState(trackId = trackId, loading = true)
    scope.launch {
        var info = TrackBackgroundInfo(
            trackId = trackId,
            albumName = track.album.trim(),
            songDescription = track.description.trim(),
            publishedAtMs = track.publishedAtMs,
            descriptionSource = "",
        )
        var updatedTrack: Track? = null

        val qqMusic = withContext(Dispatchers.Default) {
            runCatching { TrackMetadataLoader.fetchBackground(track) }
                .onFailure { error ->
                    AppLog.warn("background", "歌曲背景获取失败：${track.title} / ${error.message}")
                }
                .getOrNull()
        }
        if (qqMusic != null) {
            val description = qqMusic.intro.ifBlank { info.songDescription }
            val publishedAt = qqMusic.publishedAtMs.takeIf { it > 0L } ?: info.publishedAtMs
            val albumName = info.albumName.ifBlank { qqMusic.albumName }
            info = info.copy(
                albumName = albumName,
                songDescription = description,
                publishedAtMs = publishedAt,
                company = qqMusic.company,
                descriptionSource = if (qqMusic.intro.isNotBlank()) "腾讯音乐" else info.descriptionSource,
            )
            val latest = trackById(trackId)
            if (latest != null) {
                val nextAlbum = latest.album.ifBlank { qqMusic.albumName }
                if (
                    latest.description != description ||
                    latest.publishedAtMs != publishedAt ||
                    latest.album != nextAlbum
                ) {
                    updatedTrack = latest.copy(
                        description = description,
                        publishedAtMs = publishedAt,
                        album = nextAlbum,
                    )
                }
            }
        }
        if (token != backgroundRequestToken) return@launch

        if (info.albumName.isNotBlank()) {
            val album = withContext(Dispatchers.Default) {
                runCatching { fetchAlbumForBackground(track, info.albumName) }
                    .onFailure { error ->
                        AppLog.warn("background", "专辑背景获取失败：${track.title} / ${error.message}")
                    }
                    .getOrNull()
            }
            if (album != null) {
                info = info.copy(
                    albumName = album.name.ifBlank { info.albumName },
                    albumDescription = album.description,
                    company = info.company.ifBlank { album.company },
                    publishedAtMs = info.publishedAtMs.takeIf { it > 0L } ?: album.publishTimeMs,
                )
            }
        }
        if (token != backgroundRequestToken) return@launch

        updatedTrack?.let { replaceTrack(it, persist = true) }
        trackBackgroundCache[trackId] = info
        trackBackground = TrackBackgroundState(trackId = trackId, info = info)
    }
}

private suspend fun fetchAlbumForBackground(track: Track, albumName: String): AlbumDetail? {
    if (albumName.isBlank()) return null
    val artist = track.artists.firstOrNull().orEmpty()
    var albumId = RemoteCatalogStore.loadAlbumId(artist, albumName)?.id
    if (albumId == null) {
        albumId = NeteaseCatalog.resolveAlbumId(artist, albumName) ?: return null
        RemoteCatalogStore.saveAlbumId(artist, albumName, albumId)
    }
    val cached = RemoteCatalogStore.loadAlbum(albumId)
    if (cached != null && RemoteCatalogStore.isFresh(cached.fetchedAtMs)) return cached.album
    val fetched = NeteaseCatalog.album(albumId)
    RemoteCatalogStore.saveAlbum(fetched)
    return fetched
}
