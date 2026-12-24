package dev.follow.music

import dev.follow.music.core.StatsLayout
import dev.follow.music.core.StatsWidgetConfig
import dev.follow.music.core.StatsWidgetHeight
import dev.follow.music.core.StatsWidgetWidth
import dev.follow.music.core.StatsWidgetToday
import dev.follow.music.core.StatsWidgetWeekly
import dev.follow.music.core.cellSpan
import dev.follow.music.core.defaultStatsWidgets
import dev.follow.music.core.normalized
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StatsWidgetsTest {

    @Test
    fun normalizeFillsDefaultWidgetsInOrder() {
        val layout = StatsLayout(emptyList()).normalized()

        assertEquals(
            defaultStatsWidgets().map { it.id },
            layout.widgets.map { it.id },
        )
    }

    @Test
    fun normalizeDropsUnknownAndDuplicateWidgets() {
        val layout = StatsLayout(
            listOf(
                StatsWidgetConfig("unknown"),
                StatsWidgetConfig(StatsWidgetWeekly, height = StatsWidgetHeight.Expanded),
                StatsWidgetConfig(StatsWidgetWeekly),
                StatsWidgetConfig(StatsWidgetToday, width = StatsWidgetWidth.TwoColumns, hidden = true),
            ),
        ).normalized()

        assertEquals(defaultStatsWidgets().size, layout.widgets.size)
        val weekly = layout.widgets.first { it.id == StatsWidgetWeekly }
        assertEquals(StatsWidgetHeight.Expanded, weekly.height)
        val today = layout.widgets.first { it.id == StatsWidgetToday }
        assertEquals(StatsWidgetWidth.TwoColumns, today.width)
        assertTrue(today.hidden)
        assertTrue(layout.widgets.none { it.id == "unknown" })
    }

    @Test
    fun normalizeKeepsSavedOrderForKnownWidgets() {
        val reordered = listOf(
            StatsWidgetConfig("recent"),
            StatsWidgetConfig("tracks"),
        )
        val layout = StatsLayout(reordered).normalized()

        assertEquals("recent", layout.widgets.first().id)
        assertEquals("tracks", layout.widgets[1].id)
        assertEquals(defaultStatsWidgets().size, layout.widgets.map { it.id }.toSet().size)
    }

    @Test
    fun cellSpanClampsToAvailableColumns() {
        assertEquals(1, StatsWidgetWidth.OneColumn.cellSpan(2))
        assertEquals(2, StatsWidgetWidth.TwoColumns.cellSpan(2))
        assertEquals(2, StatsWidgetWidth.FullRow.cellSpan(2))
        assertEquals(2, StatsWidgetWidth.TwoColumns.cellSpan(3))
        assertEquals(3, StatsWidgetWidth.FullRow.cellSpan(3))
        assertEquals(1, StatsWidgetWidth.FullRow.cellSpan(1))
    }
}
