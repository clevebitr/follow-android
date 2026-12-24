package dev.follow.music.ui.state

import dev.follow.music.core.StatsLayout
import dev.follow.music.core.defaultStatsLayout
import dev.follow.music.core.normalized
import dev.follow.music.data.StatsLayoutStore

/** 拖动排序与调整尺寸过程中只更新内存，松手或退出编辑后再写入数据库。 */
fun FollowAppState.previewStatsLayout(layout: StatsLayout) {
    val normalized = layout.normalized()
    if (statsLayout == normalized) return
    statsLayout = normalized
}

/** 把当前统计页布局写入数据库；拖动结束、退出编辑与重置后调用。 */
fun FollowAppState.commitStatsLayout() {
    StatsLayoutStore.save(statsLayout)
}

/** 调整统计页布局并立即写入数据库：适用于点选尺寸与隐藏/恢复等单次操作。 */
fun FollowAppState.updateStatsLayout(layout: StatsLayout) {
    previewStatsLayout(layout)
    commitStatsLayout()
}

/** 恢复默认的组件顺序、尺寸与显示状态。 */
fun FollowAppState.resetStatsLayout() {
    updateStatsLayout(defaultStatsLayout())
}
