package dev.follow.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 媒体条目操作面板。
 *
 * 浏览类页面（如趋势榜单）点击条目后从底部弹出，上方显示条目信息，下方列出一组动作。
 * 面板本身不发请求，可执行的动作由调用方传入；
 * 例如「在哔哩哔哩上搜索」只把关键词交给对应应用。
 */
data class MediaSheetAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val detail: String? = null,
    val destructive: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaActionSheet(
    title: String,
    subtitle: String,
    coverUrl: String?,
    actions: List<MediaSheetAction>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 面板宽度仍铺满屏幕，内容区限制最大宽度并居中。
    val window = LocalWindowSize.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
        shape = RoundedCornerShape(topStart = FollowRadius.extraLarge, topEnd = FollowRadius.extraLarge),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = window.sheetMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArt(
                    url = coverUrl,
                    modifier = Modifier.size(64.dp),
                    cornerRadius = FollowRadius.large,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = FollowTypeEmphasized.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!badge.isNullOrBlank()) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(FollowRadius.extraLarge),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    actions.forEachIndexed { index, action ->
                        ListSectionItem(
                            title = action.label,
                            detail = action.detail,
                            icon = action.icon,
                            destructive = action.destructive,
                            divider = index < actions.lastIndex,
                            onClick = if (action.enabled) action.onClick else null,
                        )
                    }
                }
            }
        }
    }
}
