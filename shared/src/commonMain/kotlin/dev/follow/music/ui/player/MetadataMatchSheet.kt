package dev.follow.music.ui.player

import androidx.compose.runtime.Composable
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.HelpHint
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.MatchState
import dev.follow.music.ui.state.closeMatch
import dev.follow.music.ui.state.updateMatchQuery
import dev.follow.music.ui.state.runMatch
import dev.follow.music.ui.state.applyMatch

// 候选项标注数据源，封面由候选自带
// agents see: .agents/memories/codes/ui-SearchSheets.md#数据源与逐字标签
/**
 * 元数据匹配面板。
 *
 * 用户可在输入框中修改检索词；选中一条候选后，将其标题、艺人、专辑与封面写回曲目并记录来源。
 */
/** 面板的帮助说明，介绍搜索范围与选中后的回填内容。 */
private val MatchHelp = HelpContent(
    title = "关于元数据匹配",
    paragraphs = listOf(
        "按标题与作者搜索网易云、QQ 音乐，两边候选合在一起按标题排序。",
        "选中后回填标题、艺人、专辑与封面；若这首歌之前取词失败，会自动用新信息重搜歌词。",
    ),
)

@Composable
fun MetadataMatchSheet(
    match: MatchState,
    state: FollowAppState,
) {
    if (!match.visible) return

    CandidateSearchSheet(
        title = "匹配歌曲元数据",
        titleTrailing = { HelpHint(help = MatchHelp) },
        query = match.query,
        onQueryChange = state::updateMatchQuery,
        placeholder = "标题 艺人",
        onSearch = { state.runMatch(match.query) },
        onDismiss = { state.closeMatch() },
        loading = match.loading,
        message = match.message,
        results = match.results,
        onPick = state::applyMatch,
    )
}
