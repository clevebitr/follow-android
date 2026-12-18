package dev.follow.music.ui.player

import androidx.compose.runtime.Composable
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.closeLyricSearch
import dev.follow.music.ui.state.updateSearchQuery
import dev.follow.music.ui.state.runSearch
import dev.follow.music.ui.state.applyCandidate

// 候选条目显示歌词来源与逐字标记
// agents see: .agents/memories/codes/ui-SearchSheets.md#数据源与逐字标签
/**
 * 歌词搜索面板。
 *
 * 自动匹配失败时，用户可以输入关键词从候选结果中手动选择；
 * 选中后替换当前歌词并缓存，同一首曲目不再重复匹配。
 */
@Composable
fun LyricSearchSheet(state: FollowAppState) {
    val search = state.search
    if (!search.visible) return

    CandidateSearchSheet(
        title = "更换歌词来源",
        query = search.query,
        onQueryChange = state::updateSearchQuery,
        placeholder = "曲名 艺人",
        onSearch = { state.runSearch(search.query) },
        onDismiss = { state.closeLyricSearch() },
        loading = search.loading,
        message = search.message,
        results = search.results,
        onPick = state::applyCandidate,
        showWordSyncBadge = true,
    )
}
