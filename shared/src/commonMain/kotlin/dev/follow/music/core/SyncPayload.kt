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
    val artists: List<ArtistStat> = emptyList(),
    val history: List<PlayRecord> = emptyList(),
) {
    companion object {
        /** 载荷版本；字段含义变化时必须递增，避免新旧客户端互相覆盖。 */
        const val SYNC_VERSION = 2
    }
}

/** 播放记录在同步时的去重键：曲目与开始时刻共同定位一次播放。 */
private data class PlayKey(val trackId: String, val startedAtMs: Long)

/**
 * 校验远端载荷版本。
 *
 * 远端版本高于本机时不得参与合并或写回：新版本可能改了字段含义，
 * 旧客户端按旧语义解读后会把数据写坏。
 */
fun requireSupportedVersion(remote: SyncPayload) {
    if (remote.version > SyncPayload.SYNC_VERSION) {
        error("远端数据来自更新版本的应用，请先升级后再同步")
    }
}

/**
 * 把本机数据整理成同步载荷。
 *
 * 歌单、统计与播放记录全量导出；未知曲目 id 的记录由合并方自行忽略。
 */
fun syncPayloadOf(
    tracks: List<Track>,
    playlists: List<Playlist>,
    history: List<PlayRecord>,
    nowMs: Long,
    artistStats: List<ArtistStat> = emptyList(),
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
    artists = artistStats,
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
    localArtists: List<ArtistStat> = emptyList(),
): MergeResult {
    val remoteStats = remote.tracks.associateBy { it.id }

    val mergedTracks = localTracks.map { track ->
        val stats = remoteStats[track.id] ?: return@map track
        // 歌词偏移是人工微调的结果：本机非零即以本机为准，避免同步把手调值冲掉。
        mergeTrackStats(statsOf(track), stats).let { merged ->
            track.copy(
                playCount = merged.playCount,
                listenedMs = merged.listenedMs,
                firstPlayedAtMs = merged.firstPlayedAtMs,
                lastPlayedAtMs = merged.lastPlayedAtMs,
                lyricOffsetMs = merged.lyricOffsetMs,
            )
        }
    }

    val mergedPlaylists = mergePlaylists(localPlaylists, remote.playlists)
    val mergedArtists = mergeArtistStats(localArtists, remote.artists)
    val mergedHistory = mergeHistory(localHistory, remote.history, historyLimit)

    return MergeResult(
        tracks = mergedTracks,
        playlists = mergedPlaylists,
        artists = mergedArtists,
        history = mergedHistory,
    )
}

// 上传前与远端载荷合并，不能直接覆盖
// agents see: .agents/memories/codes/core-SyncPayload.md#上传与恢复
/**
 * 上传前的载荷合并：以本机载荷为底，并入远端独有的统计与内容。
 *
 * 上传是单向动作，不能改动本机曲库；但远端可能存着本机没有的曲目统计，
 * 直接覆盖会把另一台设备的数据抹掉，所以先按同一套规则合并再写回。
 */
fun mergePayloads(
    local: SyncPayload,
    remote: SyncPayload,
    historyLimit: Int,
): SyncPayload {
    val localStats = local.tracks.associateBy { it.id }
    val remoteStats = remote.tracks.associateBy { it.id }

    val mergedTracks = local.tracks.map { stats ->
        val other = remoteStats[stats.id]
        if (other == null) stats else mergeTrackStats(stats, other)
    } + remote.tracks.filter { it.id !in localStats }

    return local.copy(
        version = SyncPayload.SYNC_VERSION,
        tracks = mergedTracks,
        playlists = mergePlaylists(local.playlists, remote.playlists),
        artists = mergeArtistStats(local.artists, remote.artists),
        history = mergeHistory(local.history, remote.history, historyLimit),
    )
}

/** 曲目本体转成载荷里的统计条目。 */
private fun statsOf(track: Track): SyncedTrackStats = SyncedTrackStats(
    id = track.id,
    playCount = track.playCount,
    listenedMs = track.listenedMs,
    firstPlayedAtMs = track.firstPlayedAtMs,
    lastPlayedAtMs = track.lastPlayedAtMs,
    lyricOffsetMs = track.lyricOffsetMs,
)

/** 统计合并规则：累计量取大、首次取早、最近取晚，歌词偏移本机非零优先。 */
private fun mergeTrackStats(local: SyncedTrackStats, remote: SyncedTrackStats): SyncedTrackStats =
    local.copy(
        playCount = maxOf(local.playCount, remote.playCount),
        listenedMs = maxOf(local.listenedMs, remote.listenedMs),
        firstPlayedAtMs = earlierTimestamp(local.firstPlayedAtMs, remote.firstPlayedAtMs),
        lastPlayedAtMs = maxOf(local.lastPlayedAtMs, remote.lastPlayedAtMs),
        lyricOffsetMs = local.lyricOffsetMs.takeIf { it != 0L } ?: remote.lyricOffsetMs,
    )

/** 播放记录按「曲目 id + 开始时刻」去重，重复项取较大的收听时长，再按时间截到上限。 */
private fun mergeHistory(
    local: List<PlayRecord>,
    remote: List<PlayRecord>,
    historyLimit: Int,
): List<PlayRecord> {
    val merged = linkedMapOf<PlayKey, PlayRecord>()
    for (record in local + remote) {
        val key = PlayKey(record.trackId, record.startedAtMs)
        val existing = merged[key]
        merged[key] = if (existing == null) {
            record
        } else {
            existing.copy(listenedMs = maxOf(existing.listenedMs, record.listenedMs))
        }
    }
    return merged.values.sortedBy { it.startedAtMs }.takeLast(historyLimit)
}

/** 合并结果：曲目保留本机元数据，只更新统计字段。 */
data class MergeResult(
    val tracks: List<Track>,
    val playlists: List<Playlist>,
    val history: List<PlayRecord>,
    val artists: List<ArtistStat> = emptyList(),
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
                // 与逐曲统计同一规则：收听时长取较大值，来回同步不会相加翻倍。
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

/**
 * 艺人统计按归一化名字对齐，规则与曲目统计一致：累计量取大、首次取早、最近取晚。
 * 远端独有的艺人直接并入，不要求本机曲库里还有这位艺人的歌。
 */
private fun mergeArtistStats(local: List<ArtistStat>, remote: List<ArtistStat>): List<ArtistStat> {
    if (remote.isEmpty()) return local
    val merged = local.associateBy { artistKey(it.name) }.toMutableMap()

    for (stat in remote) {
        val key = artistKey(stat.name)
        if (key.isEmpty()) continue
        val existing = merged[key]
        merged[key] = if (existing == null) {
            stat
        } else {
            existing.copy(
                name = existing.name.ifBlank { stat.name },
                listenedMs = maxOf(existing.listenedMs, stat.listenedMs),
                playCount = maxOf(existing.playCount, stat.playCount),
                firstListenedAtMs = earlierTimestamp(existing.firstListenedAtMs, stat.firstListenedAtMs),
                lastListenedAtMs = maxOf(existing.lastListenedAtMs, stat.lastListenedAtMs),
            )
        }
    }

    return merged.values.toList()
}
