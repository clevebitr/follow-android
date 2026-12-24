package dev.follow.music.data

import dev.follow.music.core.StatsLayout
import dev.follow.music.core.defaultStatsLayout
import dev.follow.music.core.normalized

private const val STATS_LAYOUT_KEY = "stats.layout"

/** 统计页小组件布局的持久化：顺序、列宽档位、高度档位与隐藏状态。 */
object StatsLayoutStore {

    fun load(): StatsLayout = readDbJson(
        STATS_LAYOUT_KEY,
        StatsLayout.serializer(),
        defaultStatsLayout(),
    ).normalized()

    fun save(layout: StatsLayout) {
        writeDbJson(STATS_LAYOUT_KEY, StatsLayout.serializer(), layout.normalized())
    }
}
