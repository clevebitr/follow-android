package dev.follow.music.core

import kotlinx.serialization.Serializable

/**
 * WebDAV 同步载荷。
 *
 * 只装「换设备后仍然有意义」的数据：歌单、每首曲目的收听统计与歌词偏移、播放记录。
 * 曲目元数据与音频直链不入同步：直链本来有时效，元数据由哔哩哔哩接口重新解析即可，
 * 因此载荷里的曲目 id 只有在本机曲库里存在时才会被采纳。
 */
@Serializable
data class SyncedTrackStats(
    val id: String,
    val playCount: Int = 0,
    val listenedMs: Long = 0L,
    val firstPlayedAtMs: Long = 0L,
    val lastPlayedAtMs: Long = 0L,
    val lyricOffsetMs: Long = 0L,
)

@Serializable
data class SyncPayload(
    val version: Int = SYNC_VERSION,
    val updatedAtMs: Long = 0L,
    val playlists: List<Playlist> = emptyList(),
    val tracks: List<SyncedTrackStats> = emptyList(),
    val history: List<PlayRecord> = emptyList(),
) {
    companion object {
        /** 载荷版本；字段含义变化时必须递增，避免新旧客户端互相覆盖。 */
        const val SYNC_VERSION = 1
    }
}

/** 播放记录在同步时的去重键：曲目与开始时刻共同定位一次播放。 */
private data class PlayKey(val trackId: String, val startedAtMs: Long)

/**
 * 把本机数据整理成同步载荷。
 *
 * 歌单与统计全量导出；播放记录只保留与曲库内曲目相关的部分。
 */
fun syncPayloadOf(
    tracks: List<Track>,
    playlists: List<Playlist>,
    history: List<PlayRecord>,
    nowMs: Long,
): SyncPayload = SyncPayload(
    updatedAtMs = nowMs,
    playlists = playlists,
    tracks = tracks.map { track ->
        SyncedTrackStats(
            id = track.id,
            playCount = track.playCount,
            listenedMs = track.listenedMs,
            firstPlayedAtMs = track.firstPlayedAtMs,
            lastPlayedAtMs = track.lastPlayedAtMs,
            lyricOffsetMs = track.lyricOffsetMs,
        )
    },
    history = history,
)

// 同步统计取大值而不是相加
// agents see: .agents/memories/codes/core-SyncPayload.md#合并规则
/**
 * 合并远端载荷与本机数据。
 *
 * 统计字段一律取两侧较大值而不是相加：同一份数据来回同步时相加会把次数翻倍，
 * 取大值在「多设备各听了一部分」的场景下略保守，但不会凭空放大。
 * 歌单按 id 合并曲目、保留本机名称；播放记录按「曲目 + 开始时刻」去重。
 * 歌单的简介与指定封面属于人工填写，本机有值以本机为准；歌单收听时长取两侧较大值。
 */
fun mergeSyncPayload(
    localTracks: List<Track>,
    localPlaylists: List<Playlist>,
    localHistory: List<PlayRecord>,
    remote: SyncPayload,
    historyLimit: Int,
): MergeResult {
    val remoteStats = remote.tracks.associateBy { it.id }

    val mergedTracks = localTracks.map { track ->
        val stats = remoteStats[track.id] ?: return@map track
        track.copy(
            playCount = maxOf(track.playCount, stats.playCount),
            listenedMs = maxOf(track.listenedMs, stats.listenedMs),
            firstPlayedAtMs = earlierTimestamp(track.firstPlayedAtMs, stats.firstPlayedAtMs),
            lastPlayedAtMs = maxOf(track.lastPlayedAtMs, stats.lastPlayedAtMs),
            // 歌词偏移是人工微调的结果：本机非零即以本机为准，避免同步把手调值冲掉。
            lyricOffsetMs = track.lyricOffsetMs.takeIf { it != 0L } ?: stats.lyricOffsetMs,
        )
    }

    val mergedPlaylists = mergePlaylists(localPlaylists, remote.playlists)
    val mergedHistory = (localHistory + remote.history)
        .associateBy { PlayKey(it.trackId, it.startedAtMs) }
        .values
        .sortedBy { it.startedAtMs }
        .takeLast(historyLimit)

    return MergeResult(
        tracks = mergedTracks,
        playlists = mergedPlaylists,
        history = mergedHistory,
    )
}

/** 合并结果：曲目保留本机元数据，只更新统计字段。 */
data class MergeResult(
    val tracks: List<Track>,
    val playlists: List<Playlist>,
    val history: List<PlayRecord>,
)

/** 曲目按 id 对齐：本机没有的远端歌单直接并入，同名歌单以本机名称为准。 */
private fun mergePlaylists(local: List<Playlist>, remote: List<Playlist>): List<Playlist> {
    val merged = local.associateBy { it.id }.toMutableMap()

    for (playlist in remote) {
        val existing = merged[playlist.id]
        merged[playlist.id] = if (existing == null) {
            playlist
        } else {
            existing.copy(
                trackIds = (existing.trackIds + playlist.trackIds).distinct(),
                // 简介与封面是人工填写的内容：本机为空时才接受远端，不让同步冲掉手写值。
                description = existing.description.takeIf { it.isNotBlank() } ?: playlist.description,
                coverUrl = existing.coverUrl?.takeIf { it.isNotBlank() } ?: playlist.coverUrl,
                // 与逐曲统计同一口径：收听时长取较大值，来回同步不会相加翻倍。
                listenedMs = maxOf(existing.listenedMs, playlist.listenedMs),
            )
        }
    }

    return merged.values.sortedBy { it.createdAtMs }
}

/** 两个首次时间取较早的非零值；都为零时留零，表示尚未有记录。 */
private fun earlierTimestamp(left: Long, right: Long): Long = when {
    left <= 0L -> right
    right <= 0L -> left
    else -> minOf(left, right)
}
