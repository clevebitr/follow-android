package dev.follow.music.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.components.FollowSheetTopShape
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.SheetColumn
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.acceptIncomingLanPush
import dev.follow.music.ui.state.rejectIncomingLanPush
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 接收推送确认面板。
 *
 * 展示发送方、歌单或曲目清单以及缺少来源链接的提示，由用户明确选择接收或拒绝；
 * 点击外部与返回键不关闭面板，接收后按单曲入库、歌单建歌单的规则处理。
 */
@Composable
fun IncomingPushSheet(state: FollowAppState) {
    val incoming = state.incomingPushes.firstOrNull() ?: return
    val payload = incoming.payload
    val playlist = payload.playlist
    val items = payload.items
    val sender = payload.senderName.ifBlank { "局域网设备" }
    val noSourceCount = items.count { it.pageUrl.isBlank() && it.bvid.isNullOrBlank() }
    val remaining = state.incomingPushes.size - 1

    FollowSheet(
        onDismiss = {},
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = FollowSheetTopShape,
    ) {
        SheetColumn(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(
                    text = "收到推送",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "来自 $sender" + if (incoming.senderAddress.isNotBlank()) "（${incoming.senderAddress}）" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            InfoCard(title = if (playlist != null) "推送的歌单" else "推送的曲目") {
                if (playlist != null) {
                    Text(
                        text = "《${playlist.name}》",
                        style = FollowTypeEmphasized.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (playlist.description.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = playlist.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "共 ${items.size} 首",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 230.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    items.forEach { item ->
                        Column(modifier = Modifier.padding(vertical = 5.dp)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detail = listOf(item.artist, item.album)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            val hasLink = item.pageUrl.isNotBlank() || !item.bvid.isNullOrBlank()
                            Text(
                                text = detail.ifBlank { if (hasLink) "带来源链接" else "没有来源链接" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (noSourceCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "其中 $noSourceCount 首没有来源链接，接收后会保存为待补源条目，需自行准备音频。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (remaining > 0) {
                Text(
                    text = "还有 $remaining 条推送等待确认",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { state.rejectIncomingLanPush(incoming.id) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("拒绝")
                }
                FilledTonalButton(
                    onClick = { state.acceptIncomingLanPush(incoming.id) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("接收")
                }
            }
        }
    }
}
