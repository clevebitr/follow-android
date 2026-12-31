package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.discoveryQueries
import dev.follow.music.core.selectDiscoveryEntries
import dev.follow.music.net.NeteaseDiscover
import kotlinx.coroutines.launch

/** 请求发现新歌候选；失败时保留旧条目，只在没有旧条目时显示失败提示。 */
fun FollowAppState.loadDiscovery() {
    if (discovery.loading) return
    val token = ++discoveryRequestToken
    discovery = discovery.copy(loading = true, failure = null)
    discoveryJob?.cancel()
    discoveryJob = scope.launch {
        val queries = discoveryQueries(library.tracks, library.artistStats)
        AppLog.info("discover", "拉取发现新歌：${queries.joinToString(" / ") { it.term }}")
        runCatching { NeteaseDiscover.fetch(queries) }
            .onSuccess { candidates ->
                if (token != discoveryRequestToken) return@onSuccess
                val entries = selectDiscoveryEntries(library.tracks, candidates)
                discovery = discovery.copy(
                    loading = false,
                    entries = entries,
                    loadedAtMs = nowMs(),
                    failure = if (entries.isEmpty()) "暂时没有发现新的同风格歌曲" else null,
                )
            }
            .onFailure { error ->
                if (token != discoveryRequestToken) return@onFailure
                AppLog.warn("discover", "发现新歌加载失败：${error.message}")
                discovery = discovery.copy(
                    loading = false,
                    failure = error.message?.takeIf { it.isNotBlank() } ?: "发现新歌加载失败",
                )
            }
    }
}
