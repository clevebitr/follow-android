package dev.follow.music.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.core.ArtistNames
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.HelpHint
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.MatchState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.LocalWindowSize

/**
 * 元数据匹配面板。
 *
 * 检索词默认由「艺人 + 标题」拼成，用户可改写；
 * 选中一条即把标题、艺人、专辑与封面回填到曲目，并记下来源。
 */
/** 面板的帮助内容：搜什么、选中后回填什么。 */
private val MatchHelp = HelpContent(
    title = "关于元数据匹配",
    paragraphs = listOf(
        "按标题与作者搜索网易云、QQ 音乐，两边候选合在一起按标题排序。",
        "选中后回填标题、艺人、专辑与封面；歌词不会跟着换，歌词要在播放页单独匹配。",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetadataMatchSheet(
    match: MatchState,
    state: FollowAppState,
) {
    if (!match.visible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 面板本身仍铺到底，内容限宽居中
    val window = LocalWindowSize.current

    ModalBottomSheet(
        onDismissRequest = { state.closeMatch() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = window.sheetMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "匹配歌曲元数据",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                HelpHint(help = MatchHelp)
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = match.query,
                onValueChange = state::updateMatchQuery,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("标题 艺人") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { state.runMatch(match.query) }),
                trailingIcon = {
                    IconButton(onClick = { state.runMatch(match.query) }) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索")
                    }
                },
            )

            if (match.loading) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            match.message?.let { message ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = window.sheetListMaxHeight),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(match.results) { candidate ->
                    Surface(
                        onClick = { state.applyMatch(candidate) },
                        shape = RoundedCornerShape(FollowRadius.medium),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverArt(
                                url = candidate.coverUrl.takeIf { it.isNotBlank() },
                                modifier = Modifier.size(48.dp),
                                cornerRadius = 10.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = candidate.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        append(ArtistNames.display(candidate.artist).ifBlank { "未知艺人" })
                                        if (candidate.album.isNotBlank()) {
                                            append(" · ")
                                            append(candidate.album)
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = formatDuration(candidate.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
