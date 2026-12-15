package dev.follow.music.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable

/**
 * 远程曲目操作面板。
 *
 * 榜单条目、艺术家歌曲与专辑曲目共用同一套动作顺序：搜索与复制在前、额外入口居中、
 * 播放本地曲库放最后。面板本身不发请求，可做什么完全由调用方决定。
 */
@Composable
fun RemoteMediaSheet(
    title: String,
    subtitle: String,
    coverUrl: String?,
    localMatched: Boolean,
    onPlayLocal: () -> Unit,
    onSearchOnBilibili: () -> Unit,
    onCopyKeyword: () -> Unit,
    onDismiss: () -> Unit,
    badge: String? = null,
    extraActions: List<MediaSheetAction> = emptyList(),
) {
    MediaActionSheet(
        title = title,
        subtitle = subtitle,
        coverUrl = coverUrl,
        badge = badge,
        onDismiss = onDismiss,
        actions = buildList {
            add(
                MediaSheetAction(
                    label = "在哔哩哔哩上搜索",
                    icon = Icons.Rounded.OpenInNew,
                    onClick = onSearchOnBilibili,
                ),
            )
            add(
                MediaSheetAction(
                    label = "复制歌名与艺人",
                    icon = Icons.Rounded.ContentCopy,
                    onClick = onCopyKeyword,
                ),
            )
            addAll(extraActions)
            add(
                MediaSheetAction(
                    label = "播放曲库里的这首",
                    icon = Icons.Rounded.PlayArrow,
                    enabled = localMatched,
                    onClick = onPlayLocal,
                ),
            )
        },
    )
}
