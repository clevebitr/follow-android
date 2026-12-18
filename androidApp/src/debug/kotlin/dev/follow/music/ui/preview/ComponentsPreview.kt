package dev.follow.music.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.MetricCell
import dev.follow.music.ui.components.MetricRow
import dev.follow.music.ui.components.SelectionAction
import dev.follow.music.ui.components.SelectionActionBar
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionActions
import dev.follow.music.ui.components.ListSectionButton
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTheme

/**
 * 通用组件的预览。
 *
 * 示例采用设置页的实际排版，包含分组卡片、缩进分隔线、等宽说明与尾部数值，
 * 用于核对组件自身的留白与层级，不依赖具体页面状态。
 */
@Preview(name = "组件 · 分组列表", widthDp = 360, heightDp = 560)
@Composable
fun ListSectionPreview() {
    FollowTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ListSection(title = "缓存") {
                ListSectionItem(
                    title = "歌词与封面",
                    detail = "缓存目录位于应用私有空间",
                    icon = Icons.Rounded.Storage,
                    divider = true,
                    trailing = { ListSectionValue("1.2 MB") },
                    onClick = {},
                )
                ListSectionItem(
                    title = "图片缓存",
                    icon = Icons.Rounded.Image,
                    divider = true,
                    trailing = { ListSectionValue("824 KB") },
                )
                // 动作按钮按内容宽度排列，窄屏时换行，避免按钮文字被截断。
                ListSectionActions {
                    ListSectionButton(
                        text = "清理歌词与封面",
                        icon = Icons.Rounded.DeleteSweep,
                        onClick = {},
                    )
                    ListSectionButton(text = "只清封面", tonal = false, onClick = {})
                }
            }

            ListSection(title = "文件位置") {
                ListSectionItem(
                    title = "缓存目录",
                    detail = "/data/user/0/dev.follow.music/files/follow",
                    monospaceDetail = true,
                    icon = Icons.Rounded.Folder,
                    divider = true,
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
                ListSectionItem(
                    title = "清空曲库与歌单",
                    destructive = true,
                    icon = Icons.Rounded.DeleteForever,
                )
            }
        }
    }
}

@Preview(name = "组件 · 顶栏与说明", widthDp = 360, heightDp = 220)
@Composable
fun TopBarPreview() {
    FollowTheme {
        val topBar = rememberFollowTopBarState()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            FollowTopBar(
                title = "Follow",
                state = topBar,
                actions = {
                    IconButton(onClick = {}) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
            FollowSectionCaption(
                text = "把正在听什么摆到屏幕上",
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Preview(name = "组件 · 封面回退", widthDp = 360, heightDp = 200)
@Composable
fun CoverArtPreview() {
    FollowTheme {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverArt(url = null, modifier = Modifier.size(96.dp), cornerRadius = FollowRadius.medium)
            CoverArt(url = null, modifier = Modifier.size(96.dp), cornerRadius = FollowRadius.extraLarge)
            CoverArt(url = " ", modifier = Modifier.size(96.dp), cornerRadius = FollowRadius.extraExtraLarge)
        }
    }
}

/** 信息卡片与指标行，播放页统计区和趋势页的加载、失败状态均使用这两个组件。 */
@Preview(name = "组件 · 信息卡片", widthDp = 360, heightDp = 320)
@Composable
fun InfoCardPreview() {
    FollowTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoCard(title = "收听统计") {
                MetricCell(value = "2026年12月14日", label = "首次收听 · 13:05")
                Spacer(Modifier.height(12.dp))
                MetricRow {
                    MetricCell(value = "3 小时 12 分", label = "累计收听", modifier = Modifier.weight(1f))
                    MetricCell(value = "27 遍", label = "播放次数", modifier = Modifier.weight(1f))
                }
            }

            InfoCard(title = "艺人") {
                Text(
                    text = "最近活动",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "暂无公开的演唱会或巡演信息",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 批量操作横条的预览，包含选中状态与执行中状态。 */
@Preview(name = "组件 · 批量操作条", widthDp = 360, heightDp = 260)
@Composable
fun SelectionActionBarPreview() {
    FollowTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SelectionActionBar(
                title = "已选 3 首",
                detail = "长按其他曲目可继续多选",
            ) {
                SelectionAction("全选", onClick = {})
                SelectionAction("解析音轨", onClick = {})
                SelectionAction("匹配元数据", onClick = {})
                SelectionAction("退出", onClick = {})
            }

            SelectionActionBar(
                title = "重新解析音轨 4/9",
                detail = "夜色在窗外慢慢退下去",
                progress = 4f / 9f,
            ) {
                SelectionAction("取消", onClick = {})
            }
        }
    }
}
