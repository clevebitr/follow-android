package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 统计页小组件的横向占位档位；实际占用列数不超过当前窗口列数。 */
@Serializable
enum class StatsWidgetWidth { OneColumn, TwoColumns, FullRow }

/** 统计页小组件的高度档位：列表类组件按档位增减条目，图表类组件按档位调整绘制高度。 */
@Serializable
enum class StatsWidgetHeight { Compact, Standard, Expanded }

/** 统计页单个小组件的布局配置。 */
@Serializable
data class StatsWidgetConfig(
    val id: String,
    val width: StatsWidgetWidth = StatsWidgetWidth.FullRow,
    val height: StatsWidgetHeight = StatsWidgetHeight.Standard,
    val hidden: Boolean = false,
)

/** 统计页小组件的布局：按顺序保存全部组件，隐藏项保留原位置。 */
@Serializable
data class StatsLayout(
    val widgets: List<StatsWidgetConfig> = emptyList(),
)

const val StatsWidgetToday = "today"
const val StatsWidgetTotalTime = "total_time"
const val StatsWidgetPlayCount = "play_count"
const val StatsWidgetWeekly = "weekly"
const val StatsWidgetHeatmap = "heatmap"
const val StatsWidgetArtists = "artists"
const val StatsWidgetTracks = "tracks"
const val StatsWidgetRecent = "recent"

/** 默认布局：与改版前的统计墙一致，只有累计收听与播放次数占单列。 */
fun defaultStatsWidgets(): List<StatsWidgetConfig> = listOf(
    StatsWidgetConfig(StatsWidgetToday),
    StatsWidgetConfig(StatsWidgetTotalTime, width = StatsWidgetWidth.OneColumn),
    StatsWidgetConfig(StatsWidgetPlayCount, width = StatsWidgetWidth.OneColumn),
    StatsWidgetConfig(StatsWidgetWeekly),
    StatsWidgetConfig(StatsWidgetHeatmap),
    StatsWidgetConfig(StatsWidgetArtists),
    StatsWidgetConfig(StatsWidgetTracks),
    StatsWidgetConfig(StatsWidgetRecent),
)

/** 默认统计布局。 */
fun defaultStatsLayout(): StatsLayout = StatsLayout(defaultStatsWidgets())

/**
 * 补齐缺失组件、去掉未知与重复项，保留已保存的顺序与配置。
 *
 * 旧版本或损坏的布局数据在读取与写入时都经过这里，避免新增组件在升级后不出现，
 * 也避免重复 id 让列表项 key 冲突。
 */
fun StatsLayout.normalized(): StatsLayout {
    val defaults = defaultStatsWidgets()
    val knownIds = defaults.map { it.id }.toSet()
    val seen = mutableSetOf<String>()
    val result = ArrayList<StatsWidgetConfig>(defaults.size)
    for (widget in widgets) {
        if (widget.id in knownIds && seen.add(widget.id)) result += widget
    }
    for (widget in defaults) {
        if (seen.add(widget.id)) result += widget
    }
    return copy(widgets = result)
}

/** 当前列数下组件实际占用的网格列数。 */
fun StatsWidgetWidth.cellSpan(columns: Int): Int {
    val safeColumns = columns.coerceAtLeast(1)
    return when (this) {
        StatsWidgetWidth.OneColumn -> 1
        StatsWidgetWidth.TwoColumns -> minOf(2, safeColumns)
        StatsWidgetWidth.FullRow -> safeColumns
    }.coerceIn(1, safeColumns)
}
