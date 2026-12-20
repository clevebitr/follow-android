package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.follow.music.core.formatBytes
import dev.follow.music.platform.StorageUsage
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionActions
import dev.follow.music.ui.components.ListSectionButton
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionSubgroup
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.state.StorageState

/** 存储占用分组的帮助内容。 */
private val StorageHelp = HelpContent(
    title = "存储占用说明",
    paragraphs = listOf(
        "缓存、日志与播放数据都存放在应用私有目录，应用卸载时会一并清除。",
        "占用统计：音频缓存是已下载的曲目音频，离线可播；封面缓存是图片库磁盘缓存；运行日志超过 256KB 自动截断；曲库数据包含曲目、歌单、缓存与设置；旧版缓存文件是升级后残留的 JSON 缓存。",
        "清理歌词与封面：清除歌词缓存、封面缓存、远端目录缓存与离线音频缓存，保留曲库与设置，清理后按需重新获取。只清封面仅清除图片库磁盘缓存，保留歌词缓存与离线音频缓存。",
    ),
)

/** 存储占用分组，列出各缓存占用与清理操作。 */
@Composable
internal fun StorageGroup(
    storage: StorageState,
    onClearAll: () -> Unit,
    onClearImages: () -> Unit,
) {
    ListSection(
        title = "存储占用",
        help = StorageHelp,
        contentPadding = PaddingValues(8.dp),
    ) {
        ListSectionSubgroup(title = "占用统计") {
            // 本组条目没有图标，分隔线由每行绘制，使其起点与内边距对齐。
            storage.usages.forEachIndexed { index, usage ->
                UsageItem(usage = usage, divider = index < storage.usages.lastIndex)
            }

            storage.message?.let { message ->
                ListSectionContent {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "清理缓存") {
            ListSectionActions {
                ListSectionButton(
                    text = "清理歌词与封面",
                    icon = Icons.Rounded.DeleteSweep,
                    onClick = onClearAll,
                )
                ListSectionButton(
                    text = "只清封面",
                    icon = Icons.Rounded.Image,
                    tonal = false,
                    onClick = onClearImages,
                )
            }
        }
    }
}

@Composable
private fun UsageItem(usage: StorageUsage, divider: Boolean) {
    ListSectionItem(
        title = usage.label,
        divider = divider,
        trailing = { ListSectionValue(formatBytes(usage.bytes)) },
    )
}

/** 路径条目，路径文本用等宽字体，右侧提供复制按钮。 */
@Composable
internal fun PathItem(
    title: String,
    path: String,
    icon: ImageVector,
    divider: Boolean,
    onCopy: () -> Unit,
) {
    ListSectionItem(
        title = title,
        detail = path.ifBlank { "—" },
        monospaceDetail = true,
        icon = icon,
        divider = divider,
        trailing = {
            IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "复制路径",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
