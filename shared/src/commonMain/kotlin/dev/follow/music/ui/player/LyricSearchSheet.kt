package dev.follow.music.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistNames
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.LocalWindowSize

/**
 * 歌词搜索面板。
 *
 * 自动匹配不中时，用户可以自己输入关键词从两家源里挑一条；
 * 选中后立即替换并缓存，后续同一首不再重复匹配。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricSearchSheet(state: FollowAppState) {
    val search = state.search
    if (!search.visible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 面板本身仍铺到底，内容限宽居中
    val window = LocalWindowSize.current

    ModalBottomSheet(
        onDismissRequest = { state.closeLyricSearch() },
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
            Text(
                text = "更换歌词来源",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = search.query,
                onValueChange = state::updateSearchQuery,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("曲名 艺人") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { state.runSearch(search.query) }),
                trailingIcon = {
                    IconButton(onClick = { state.runSearch(search.query) }) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索")
                    }
                },
            )

            if (search.loading) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            search.message?.let { message ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    // 结果列表高度跟着窗口走：矮窗口不顶破面板，高窗口不空出一截。
                    .heightIn(min = 240.dp, max = window.sheetListMaxHeight),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(search.results) { candidate ->
                    ListItem(
                        headlineContent = {
                            Text(
                                text = candidate.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = buildString {
                                    append(ArtistNames.display(candidate.artist).ifBlank { "未知艺人" })
                                    if (candidate.album.isNotBlank()) {
                                        append(" · ")
                                        append(candidate.album)
                                    }
                                    append(" · ")
                                    append(if (candidate.provider == "netease") "网易云" else "QQ 音乐")
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Text(
                                text = formatDuration(candidate.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FollowRadius.medium))
                            .clickable { state.applyCandidate(candidate) },
                    )
                }
            }
        }
    }
}
