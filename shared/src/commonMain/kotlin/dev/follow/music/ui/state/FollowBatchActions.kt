package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.Track
import dev.follow.music.core.normalizeMatchText
import dev.follow.music.core.withParsedArtists
import dev.follow.music.data.AudioCache
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.lyrics.LyricCandidate
import dev.follow.music.net.BilibiliApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
/** 逐首重新解析音轨；串行执行并留出间隔，避免被接口限流。 */
fun FollowAppState.startBatchResolve(trackIds: List<String>) {
    startBatch(BatchKind.Resolve, trackIds.mapNotNull { trackById(it) })
}

/** 逐首按「艺人 + 标题」搜索并写回元数据，选择标题最接近的候选。 */
fun FollowAppState.startBatchMetadata(trackIds: List<String>) {
    startBatch(BatchKind.Metadata, trackIds.mapNotNull { trackById(it) })
}

fun FollowAppState.cancelBatch() {
    val job = batchJob ?: return
    job.cancel()
    batchJob = null
    batch = batch.copy(running = false, message = "已取消")
    notify("批量任务已取消")
}

fun FollowAppState.dismissBatch() {
    if (batch.running) return
    batch = BatchState()
}

/**
 * 批量任务的统一入口：串行处理队列，逐首更新进度，结束后给出汇总。
 *
 * 每首之间的基准间隔按类型区分：元数据匹配每首要搜两个歌词源，
 * 间隔比音轨解析长；连续失败时由 [BatchPacer] 放慢并最终中止，不继续消耗接口配额。
 */
private fun FollowAppState.startBatch(kind: BatchKind, queue: List<Track>) {
    if (batch.running) return

    if (queue.isEmpty()) {
        notify("没有可执行的曲目")
        return
    }

    batch = BatchState(running = true, kind = kind, total = queue.size)
    AppLog.info("batch", "开始批量${kind.label}：${queue.size} 首")

    batchJob = scope.launch {
        var succeeded = 0
        var failed = 0
        val pacer = BatchPacer(
            baseMs = if (kind == BatchKind.Metadata) METADATA_BATCH_INTERVAL_MS else BATCH_INTERVAL_MS,
        )

        try {
            for (track in queue) {
                ensureActive()
                batch = batch.copy(currentTitle = track.title)

                val outcome = runCatching { processOne(kind, track) }
                val ok = outcome.getOrDefault(false)
                val error = outcome.exceptionOrNull()
                pacer.record(success = error == null, reason = error?.message)
                if (ok) succeeded++ else failed++

                batch = batch.copy(
                    done = batch.done + 1,
                    succeeded = succeeded,
                    failed = failed,
                    currentTitle = track.title,
                )
                if (pacer.shouldAbort) {
                    val reason = pacer.failureReason ?: "连续失败"
                    AppLog.warn("batch", "批量${kind.label}中止：$reason")
                    batch = batch.copy(running = false, message = "已中止：$reason")
                    notify("${kind.label}已中止：$reason")
                    return@launch
                }
                pacer.pause()
            }

            batch = batch.copy(
                running = false,
                message = "完成：成功 $succeeded 首，失败 $failed 首",
            )
            AppLog.info("batch", "批量${kind.label}结束：成功 $succeeded，失败 $failed")
            notify("${kind.label}完成：成功 $succeeded，失败 $failed")
        } finally {
            // 取消时也要保存已处理完的曲目，否则这些修改只留在内存里。
            if (succeeded > 0 || failed > 0) persistLibrary()
        }
    }
}

/** 按类型处理单首曲目，返回是否成功；异常由调用方计入失败。 */
private suspend fun FollowAppState.processOne(kind: BatchKind, track: Track): Boolean = when (kind) {
    BatchKind.Resolve -> {
        if (track.isLocal) {
            prepared.remove(track.id)
            true
        } else {
            val result = BilibiliApi.resolve(track.pageUrl)
            val playable = result.playable.copy(track = mergeMetadata(result.playable.track, track))
            resolved[track.id] = playable
            subtitleUrls[track.id] = result.subtitleUrl
            AudioSourceStore.save(track.id, playable.audioUrl)
            AudioCache.ensureCached(track.id, playable.audioUrl)
            prepared.remove(track.id)
            replaceTrack(playable.track, persist = false)
            true
        }
    }

    BatchKind.Metadata -> {
        val term = "${track.artists.firstOrNull().orEmpty()} ${track.title}".trim()
        val candidates = lyricsRepository.search(term)
        val best = pickMetadataCandidate(candidates, track) ?: return false
        val cover = runCatching { lyricsRepository.coverFor(best) }.getOrNull()

        replaceTrack(
            track.copy(
                title = best.title.ifBlank { track.title },
                artist = best.artist.ifBlank { track.artist },
                album = best.album.ifBlank { track.album },
                coverUrl = cover ?: track.coverUrl,
                metadataSource = best.provider,
            ).withParsedArtists(),
            persist = false,
        )
        true
    }
}

/** 批量匹配的候选评分：标题越接近得分越高，时长差在 30 秒内另有加分。 */
internal fun FollowAppState.pickMetadataCandidate(candidates: List<LyricCandidate>, track: Track): LyricCandidate? {
    if (candidates.isEmpty()) return null

    val localTitle = normalizeMatchText(track.title)
    return candidates.maxByOrNull { candidate ->
        val remoteTitle = normalizeMatchText(candidate.title)
        val titleScore = when {
            localTitle.isEmpty() || remoteTitle.isEmpty() -> 0.0
            localTitle == remoteTitle -> 3.0
            localTitle.contains(remoteTitle) || remoteTitle.contains(localTitle) -> 2.0
            else -> 0.0
        }
        val durationScore = if (track.durationMs > 0L && candidate.durationMs > 0L) {
            val diff = kotlin.math.abs(candidate.durationMs - track.durationMs)
            if (diff <= 30_000L) 1.0 - diff / 30_000.0 else 0.0
        } else {
            0.0
        }
        titleScore + durationScore
    }?.takeIf { candidate ->
        normalizeMatchText(candidate.title).let { remote ->
            localTitle.isNotEmpty() && (localTitle == remote || localTitle.contains(remote) || remote.contains(localTitle))
        }
    }
}
