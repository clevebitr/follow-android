package dev.follow.music.ui.player

import dev.follow.music.ui.components.SheetColumn


import dev.follow.music.ui.components.FollowSheet


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistNames
import dev.follow.music.lyrics.LyricCandidate
import dev.follow.music.lyrics.lyricProvider
import dev.follow.music.ui.components.SearchCandidateItem
import dev.follow.music.ui.components.TagBadge
import dev.follow.music.ui.theme.LocalWindowSize

/**
 * 候选歌词搜索面板，供歌词搜索与元数据匹配共用。
 *
 * 两处只在上方标题与是否显示逐字标记上不同，搜索框、进度提示、候选列表与来源标签保持一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CandidateSearchSheet(
    title: String,
    titleTrailing: (@Composable () -> Unit)? = null,
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onSearch: () -> Unit,
    onDismiss: () -> Unit,
    loading: Boolean,
    message: String?,
    results: List<LyricCandidate>,
    onPick: (LyricCandidate) -> Unit,
    showWordSyncBadge: Boolean = false,
) {
    // 面板保持全宽，内容按最大宽度限宽居中
    val window = LocalWindowSize.current

    FollowSheet(onDismiss = onDismiss) {
        SheetColumn {
            if (titleTrailing == null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    titleTrailing()
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(placeholder) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                trailingIcon = {
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索")
                    }
                },
            )

            if (loading) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            message?.let { text ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    // 限制列表高度范围，矮窗口不超出面板，高窗口不留多余空白。
                    .heightIn(min = 240.dp, max = window.sheetListMaxHeight),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(results) { candidate ->
                    SearchCandidateItem(
                        title = candidate.title,
                        subtitle = candidateSubtitle(candidate),
                        coverUrl = candidate.coverUrl,
                        durationMs = candidate.durationMs,
                        onClick = { onPick(candidate) },
                        badges = {
                            if (showWordSyncBadge && candidate.wordSync) {
                                TagBadge(
                                    text = "逐字歌词",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            TagBadge(
                                text = lyricProvider(candidate.provider)?.displayName
                                    ?: candidate.provider,
                            )
                        },
                    )
                }
            }
        }
    }
}

/** 候选项的副标题：艺人缺失时显示未知艺人，专辑非空时追加在末尾。 */
private fun candidateSubtitle(candidate: LyricCandidate): String = buildString {
    append(ArtistNames.display(candidate.artist).ifBlank { "未知艺人" })
    if (candidate.album.isNotBlank()) {
        append(" · ")
        append(candidate.album)
    }
}
