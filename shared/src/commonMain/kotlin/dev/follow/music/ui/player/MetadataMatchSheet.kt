package dev.follow.music.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.HelpHint
import dev.follow.music.ui.components.SheetColumn
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.MatchPhase
import dev.follow.music.ui.state.MatchState
import dev.follow.music.ui.state.MatchToken
import dev.follow.music.ui.state.applyMatch
import dev.follow.music.ui.state.clearMatchTokens
import dev.follow.music.ui.state.closeMatch
import dev.follow.music.ui.state.confirmMatchSegments
import dev.follow.music.ui.state.matchQueryFromSelection
import dev.follow.music.ui.state.reopenMatchSegments
import dev.follow.music.ui.state.runMatch
import dev.follow.music.ui.state.selectAllMatchTokens
import dev.follow.music.ui.state.toggleMatchToken
import dev.follow.music.ui.state.updateMatchQuery

/** 面板的帮助说明，介绍分词选择、搜索范围与选中后的回填内容。 */
private val MatchHelp = HelpContent(
    title = "关于元数据匹配",
    paragraphs = listOf(
        "打开后先给标题分词；点按词语选择要参与搜索的关键词，未选中的词不会发送到搜索接口。",
        "确认后按标题与作者搜索网易云、QQ 音乐，两边候选合在一起按标题排序。",
        "选中后回填标题、艺人、专辑与封面；若这首歌之前取词失败，会自动用新信息重搜歌词。",
    ),
)

// 分词确认后才发起元数据搜索
// agents see: .agents/memories/codes/ui-SearchSheets.md#标题分词与元数据搜索
/**
 * 元数据匹配面板。
 *
 * 打开后先展示标题与艺人的分词结果，用户点选要参与搜索的词并确认后才发起搜索；
 * 候选列表中选中一条后，将其标题、艺人、专辑与封面写回曲目并记录来源。
 */
@Composable
fun MetadataMatchSheet(
    match: MatchState,
    state: FollowAppState,
) {
    if (!match.visible) return
    if (match.phase == MatchPhase.Segment) {
        MatchSegmentSheet(match = match, state = state)
        return
    }

    CandidateSearchSheet(
        title = "匹配歌曲元数据",
        titleTrailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { state.reopenMatchSegments() }) {
                    Text("重新分词")
                }
                HelpHint(help = MatchHelp)
            }
        },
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

/** 分词窗口：标题与艺人词块平铺展示，选中词按原顺序拼成检索词。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatchSegmentSheet(
    match: MatchState,
    state: FollowAppState,
) {
    val query = matchQueryFromSelection(match.tokens, match.selectedTokens)
    val artistTokens = match.tokens.withIndex().filter { it.value.fromArtist }
    val titleTokens = match.tokens.withIndex().filterNot { it.value.fromArtist }

    FollowSheet(onDismiss = { state.closeMatch() }) {
        SheetColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "选择检索词",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (artistTokens.isNotEmpty()) {
                TokenGroup(
                    label = "艺人",
                    tokens = artistTokens,
                    selected = match.selectedTokens,
                    onToggle = state::toggleMatchToken,
                )
            }
            if (titleTokens.isNotEmpty()) {
                TokenGroup(
                    label = "标题",
                    tokens = titleTokens,
                    selected = match.selectedTokens,
                    onToggle = state::toggleMatchToken,
                )
            }

            if (query.isNotBlank()) {
                Text(
                    text = "检索词：$query",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { state.selectAllMatchTokens() }) { Text("全选") }
                TextButton(
                    onClick = { state.clearMatchTokens() },
                    enabled = match.selectedTokens.isNotEmpty(),
                ) { Text("清空") }
                Spacer(Modifier.weight(1f))
                FilledTonalButton(
                    onClick = { state.confirmMatchSegments() },
                    enabled = query.isNotBlank(),
                ) { Text("搜索元数据") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TokenGroup(
    label: String,
    tokens: List<IndexedValue<MatchToken>>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            tokens.forEach { indexed ->
                val index = indexed.index
                val isSelected = index in selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onToggle(index) },
                    label = { Text(indexed.value.text) },
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
