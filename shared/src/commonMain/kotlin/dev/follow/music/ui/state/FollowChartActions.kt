package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.ChartEntry
import dev.follow.music.core.MusicChart
import dev.follow.music.core.matchLocalTrack
import dev.follow.music.net.NeteaseCharts
import kotlinx.coroutines.launch
/** 切换榜单并重新请求；当前榜单正在加载或已有条目时，重复点击不会再次请求。 */
fun FollowAppState.selectChart(target: MusicChart) {
    if (chart.chart == target && (chart.loading || chart.entries.isNotEmpty())) return
    // 切换榜单前先取消旧请求并清除加载状态，否则 loadChart 会因旧请求仍在加载而直接返回。
    chartJob?.cancel()
    chartJob = null
    chartRequestToken += 1
    chart = chart.copy(chart = target, entries = emptyList(), loading = false, failure = null)
    loadChart()
}

/** 请求当前榜单；失败时只记录错误信息，不清空已获取的条目。 */
fun FollowAppState.loadChart() {
    if (chart.loading) return

    val target = chart.chart
    val token = ++chartRequestToken
    chart = chart.copy(loading = true, failure = null)
    AppLog.info("chart", "拉取榜单：${target.title}")

    chartJob = scope.launch {
        NeteaseCharts.fetch(target)
            .onSuccess { entries ->
                if (token != chartRequestToken || chart.chart != target) return@onSuccess
                chart = chart.copy(loading = false, entries = entries, failure = null)
                if (entries.isEmpty()) chart = chart.copy(failure = "榜单暂时没有内容")
            }
            .onFailure { error ->
                if (token != chartRequestToken || chart.chart != target) return@onFailure
                AppLog.warn("chart", "榜单拉取失败：${error.message}")
                chart = chart.copy(
                    loading = false,
                    failure = error.message?.takeIf { it.isNotBlank() } ?: "榜单拉取失败",
                )
            }
    }
}

/**
 * 播放榜单条目：只在本地曲库中匹配同一首歌。
 *
 * 榜单不含可播放地址，找不到时提示需要数据来源，不在后台搜索或下载。
 */
fun FollowAppState.playChartEntry(entry: ChartEntry) {
    val matched = matchLocalTrack(tracksWithSource(), entry)
    if (matched == null) {
        notify("需要数据来源：先在曲库导入《${entry.title}》的链接")
        return
    }

    play(matched)
}
