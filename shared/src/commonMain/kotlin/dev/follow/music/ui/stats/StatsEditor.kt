package dev.follow.music.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.valhalla.asgard.components.AsgardListRow
import com.valhalla.asgard.components.AsgardSectionCard
import dev.follow.music.core.ListeningStats
import dev.follow.music.core.StatsWidgetArtists
import dev.follow.music.core.StatsWidgetConfig
import dev.follow.music.core.StatsWidgetHeatmap
import dev.follow.music.core.StatsWidgetHeight
import dev.follow.music.core.StatsWidgetPlayCount
import dev.follow.music.core.StatsWidgetRecent
import dev.follow.music.core.StatsWidgetToday
import dev.follow.music.core.StatsWidgetTotalTime
import dev.follow.music.core.StatsWidgetTracks
import dev.follow.music.core.StatsWidgetWeekly
import dev.follow.music.core.StatsWidgetWidth
import dev.follow.music.core.cellSpan
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.components.FollowSheetTopShape
import dev.follow.music.ui.components.SheetColumn
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/** 统计卡片的统一圆角，与页面其他卡片保持一致。 */
internal val StatsCardShape = RoundedCornerShape(FollowRadius.extraLarge)

/** Asgard 分组卡片的默认纵向内边距；标题区块自带上下留白。 */
internal val StatsSectionPadding = PaddingValues(vertical = 4.dp)

/** 统计页小组件的显示名。 */
internal fun statsWidgetTitle(id: String): String = when (id) {
    StatsWidgetToday -> "今日收听"
    StatsWidgetTotalTime -> "累计收听"
    StatsWidgetPlayCount -> "播放次数"
    StatsWidgetWeekly -> "近七日"
    StatsWidgetHeatmap -> "收听热力图"
    StatsWidgetArtists -> "常听艺人"
    StatsWidgetTracks -> "听得最多"
    StatsWidgetRecent -> "最近播放"
    else -> id
}

/** 高度档位的显示名。 */
internal fun StatsWidgetHeight.label(): String = when (this) {
    StatsWidgetHeight.Compact -> "紧凑"
    StatsWidgetHeight.Standard -> "标准"
    StatsWidgetHeight.Expanded -> "展开"
}

/** 统计页中当前有内容可显示的组件；没有播放记录时曲目与最近播放不占位置。 */
internal fun statsWidgetHasData(id: String, stats: ListeningStats): Boolean = when (id) {
    StatsWidgetArtists -> stats.topArtists.isNotEmpty()
    StatsWidgetTracks -> stats.topTracks.isNotEmpty()
    StatsWidgetRecent -> stats.recent.isNotEmpty()
    else -> true
}

/** 统计页各组件在三个高度档位下的目标高度；同一行卡片取行内最大值作为行高。 */
internal fun statsWidgetTargetHeight(id: String, height: StatsWidgetHeight): Dp = when (id) {
    StatsWidgetToday -> when (height) {
        StatsWidgetHeight.Compact -> 112.dp
        StatsWidgetHeight.Standard -> 148.dp
        StatsWidgetHeight.Expanded -> 196.dp
    }
    StatsWidgetTotalTime, StatsWidgetPlayCount -> when (height) {
        StatsWidgetHeight.Compact -> 92.dp
        StatsWidgetHeight.Standard -> 112.dp
        StatsWidgetHeight.Expanded -> 152.dp
    }
    StatsWidgetWeekly -> when (height) {
        StatsWidgetHeight.Compact -> 132.dp
        StatsWidgetHeight.Standard -> 168.dp
        StatsWidgetHeight.Expanded -> 220.dp
    }
    StatsWidgetHeatmap -> when (height) {
        StatsWidgetHeight.Compact -> 196.dp
        StatsWidgetHeight.Standard -> 248.dp
        StatsWidgetHeight.Expanded -> 308.dp
    }
    StatsWidgetArtists -> when (height) {
        StatsWidgetHeight.Compact -> 168.dp
        StatsWidgetHeight.Standard -> 216.dp
        StatsWidgetHeight.Expanded -> 400.dp
    }
    StatsWidgetTracks -> when (height) {
        StatsWidgetHeight.Compact -> 204.dp
        StatsWidgetHeight.Standard -> 300.dp
        StatsWidgetHeight.Expanded -> 536.dp
    }
    StatsWidgetRecent -> when (height) {
        StatsWidgetHeight.Compact -> 146.dp
        StatsWidgetHeight.Standard -> 236.dp
        StatsWidgetHeight.Expanded -> 416.dp
    }
    else -> 168.dp
}

/**
 * 按列宽档位把组件排成行，并返回每个组件的行高。
 *
 * 行的划分与 LazyVerticalGrid 对 span 的贪心排布一致：当前行放不下时换到下一行；
 * 行高取组内组件目标高度的最大值，使同一行的卡片等高。
 */
internal fun statsRowHeights(widgets: List<StatsWidgetConfig>, columns: Int): Map<String, Dp> {
    val safeColumns = columns.coerceAtLeast(1)
    val rows = mutableListOf<MutableList<StatsWidgetConfig>>()
    var used = 0
    for (widget in widgets) {
        val span = widget.width.cellSpan(safeColumns)
        if (rows.isEmpty() || used + span > safeColumns) {
            rows += mutableListOf(widget)
            used = span
        } else {
            rows.last() += widget
            used += span
        }
    }
    val result = HashMap<String, Dp>(widgets.size)
    for (row in rows) {
        val rowHeight = row.maxOf { statsWidgetTargetHeight(it.id, it.height) }
        for (widget in row) result[widget.id] = rowHeight
    }
    return result
}

/** 当前列数下可选的列宽档位，去重后按从小到大排列。 */
internal fun statsWidthSpans(columns: Int): List<Int> =
    listOf(1, minOf(2, columns), columns).distinct().sorted()

/** 编辑条上的尺寸摘要，例如「整行 · 标准」。 */
internal fun statsWidgetSizeLabel(config: StatsWidgetConfig, columns: Int): String {
    val span = config.width.cellSpan(columns)
    val width = if (span >= columns) "整行" else "${span} 列"
    return "$width · ${config.height.label()}"
}

/** 列宽档位对应的显示名。 */
internal fun statsWidthLabel(span: Int, columns: Int): String =
    if (span >= columns) "整行" else "$span 列"

/** 用户选择的实际列数还原为列宽档位；整行单独保存，换到更宽的窗口后仍占满整行。 */
internal fun statsWidthForSpan(span: Int, columns: Int): StatsWidgetWidth = when {
    span >= columns -> StatsWidgetWidth.FullRow
    span <= 1 -> StatsWidgetWidth.OneColumn
    else -> StatsWidgetWidth.TwoColumns
}

/**
 * 把拖动后的可见组件顺序写回布局。
 *
 * 隐藏组件与当前没有数据而未显示的组件保持原位置，只在原本属于它们的槽位之间移动。
 */
internal fun reorderDisplayedWidgets(
    widgets: List<StatsWidgetConfig>,
    displayedIds: List<String>,
    from: Int,
    to: Int,
): List<StatsWidgetConfig> {
    if (from !in displayedIds.indices || to !in displayedIds.indices || from == to) return widgets
    val displayedSet = displayedIds.toSet()
    val displayed = widgets.filter { it.id in displayedSet }.toMutableList()
    if (from !in displayed.indices || to !in displayed.indices) return widgets
    displayed.add(to, displayed.removeAt(from))
    val iterator = displayed.iterator()
    return widgets.map { widget -> if (widget.id in displayedSet) iterator.next() else widget }
}

/** 编辑态的卡片顶条：拖动图标、尺寸摘要、调整与隐藏按钮。 */
@Composable
internal fun StatsWidgetEditStrip(
    config: StatsWidgetConfig,
    columns: Int,
    handleModifier: Modifier,
    onTune: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .then(handleModifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "长按拖动排序",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = statsWidgetSizeLabel(config, columns),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onTune, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = "调整${statsWidgetTitle(config.id)}的大小",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onHide, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.VisibilityOff,
                contentDescription = "隐藏${statsWidgetTitle(config.id)}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 编辑态下调整单个组件列宽与高度档位的底部面板。 */
@Composable
internal fun StatsWidgetTuneSheet(
    config: StatsWidgetConfig,
    columns: Int,
    onWidthChange: (StatsWidgetWidth) -> Unit,
    onHeightChange: (StatsWidgetHeight) -> Unit,
    onHide: () -> Unit,
    onDismiss: () -> Unit,
) {
    FollowSheet(onDismiss = onDismiss, shape = FollowSheetTopShape) {
        SheetColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = "组件设置 · ${statsWidgetTitle(config.id)}",
                style = FollowTypeEmphasized.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            TuneOptionRow(title = "列宽") {
                val currentSpan = config.width.cellSpan(columns)
                statsWidthSpans(columns).forEach { span ->
                    FilterChip(
                        selected = currentSpan == span,
                        onClick = { onWidthChange(statsWidthForSpan(span, columns)) },
                        label = { Text(statsWidthLabel(span, columns)) },
                    )
                }
            }

            TuneOptionRow(title = "高度") {
                StatsWidgetHeight.entries.forEach { height ->
                    FilterChip(
                        selected = config.height == height,
                        onClick = { onHeightChange(height) },
                        label = { Text(height.label()) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onHide) {
                    Text("隐藏组件")
                }
                TextButton(onClick = onDismiss) {
                    Text("完成")
                }
            }
        }
    }
}

@Composable
private fun TuneOptionRow(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

/** 编辑态下列出已隐藏的组件，提供恢复入口。 */
@Composable
internal fun HiddenWidgetsCard(
    hidden: List<StatsWidgetConfig>,
    onRestore: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    AsgardSectionCard(
        title = "已隐藏的组件",
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleStyle = FollowTypeEmphasized.titleSmall,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = StatsCardShape,
        contentPadding = StatsSectionPadding,
        modifier = modifier,
    ) {
        if (hidden.isEmpty()) {
            Text(
                text = "没有隐藏的组件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        hidden.forEach { config ->
            AsgardListRow(
                title = statsWidgetTitle(config.id),
                trailing = {
                    TextButton(onClick = { onRestore(config.id) }) {
                        Text("恢复")
                    }
                },
                titleStyle = MaterialTheme.typography.bodyMedium,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}
