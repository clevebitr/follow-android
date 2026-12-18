package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.metadata.TrackMetadataLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 音乐标签在播放或导入时懒补一次
// agents see: .agents/memories/codes/metadata-TrackMetadata.md#请求时机与失败处理
/**
 * 在后台为曲目补齐曲风、标签、BPM 与语种。
 *
 * 已经请求过的曲目不重复请求；网络错误只记录日志，不向界面报错，
 * 避免播放过程中出现与播放无关的提示。
 */
internal fun FollowAppState.ensureMusicMetadata(trackId: String) {
    val track = trackById(trackId) ?: return
    if (track.musicMetadataFetched) return
    if (!metadataFetching.add(trackId)) return
    scope.launch { fetchAndApplyMusicMetadata(trackId) }
}

/** 顺序导入时使用：等待当前曲目的标签补齐完成，便于调用方控制请求间隔。 */
internal suspend fun FollowAppState.enrichMusicMetadata(trackId: String) {
    val track = trackById(trackId) ?: return
    if (track.musicMetadataFetched) return
    if (!metadataFetching.add(trackId)) return
    fetchAndApplyMusicMetadata(trackId)
}

private suspend fun FollowAppState.fetchAndApplyMusicMetadata(trackId: String) {
    val track = trackById(trackId)
    if (track == null) {
        metadataFetching.remove(trackId)
        return
    }
    val metadata = withContext(Dispatchers.Default) {
        runCatching { TrackMetadataLoader.fetch(track) }
            .onFailure { error ->
                AppLog.warn("metadata", "音乐标签获取失败：${track.title} / ${error.message}")
            }
            .getOrNull()
    }
    metadataFetching.remove(trackId)
    val current = trackById(trackId) ?: return
    val updated = current.copy(
        genres = metadata?.genres?.takeIf { it.isNotEmpty() } ?: current.genres,
        tags = metadata?.tags?.takeIf { it.isNotEmpty() } ?: current.tags,
        bpm = metadata?.bpm?.takeIf { it > 0 } ?: current.bpm,
        language = metadata?.language?.takeIf { it.isNotBlank() } ?: current.language,
        musicMetadataFetched = true,
    )
    if (updated != current) replaceTrack(updated, persist = true)
}
