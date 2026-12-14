package dev.follow.music.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionDivider
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * 通用组件的预览。
 *
 * 样本取设置页的真实排版：分组卡片、缩进分隔线、等宽说明与尾部数值各出现一次，
 * 用来核对组件本身的留白与层级，不受具体页面状态干扰。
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
                    trailing = { ListSectionValue("1.2 MB") },
                    onClick = {},
                )
                ListSectionDivider()
                ListSectionItem(
                    title = "图片缓存",
                    icon = Icons.Rounded.Image,
                    trailing = { ListSectionValue("824 KB") },
                )
                ListSectionDivider()
                ListSectionContent {
                    FilledTonalButton(onClick = {}) { Text("清理媒体缓存") }
                }
            }

            ListSection(title = "文件位置") {
                ListSectionItem(
                    title = "缓存目录",
                    detail = "/data/user/0/dev.follow.music/files/follow",
                    monospaceDetail = true,
                    icon = Icons.Rounded.Folder,
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
                ListSectionDivider()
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
