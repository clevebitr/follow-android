package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.StorageState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 设置页：缓存、日志与文件系统。
 *
 * 只暴露能被用户理解的三个动作——看占用、清缓存、看日志；
 * 路径直接给出绝对地址，方便用户自己用文件管理器核对。
 */
@Composable
fun SettingsScreen(
    state: FollowAppState,
    storage: StorageState,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { state.refreshStorage() }

    var confirmClearLibrary by remember { mutableStateOf(false) }
    var logVisible by remember { mutableStateOf(false) }

    val topBar = rememberFollowTopBarState()

    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "设置",
            state = topBar,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBar.nestedScrollConnection),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                FollowSectionCaption(text = "缓存、日志与播放数据都在应用私有目录里")
            }

            item { SectionTitle("缓存占用") }
            items(storage.usages) { usage ->
                UsageRow(
                    label = usage.label,
                    detail = usage.detail,
                    value = formatBytes(usage.bytes),
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { state.clearMediaCaches() }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("清理歌词与封面")
                    }
                    OutlinedButton(onClick = { state.clearImageCache() }) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("只清封面")
                    }
                }
            }

            storage.message?.let { message ->
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            item { SectionTitle("文件位置") }
            item {
                PathCard(
                    title = "应用数据目录",
                    path = storage.rootPath,
                    icon = Icons.Rounded.Folder,
                )
            }
            item {
                PathCard(
                    title = "运行日志",
                    path = storage.logPath,
                    icon = Icons.Rounded.Description,
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { logVisible = true }) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("查看日志")
                    }
                    OutlinedButton(onClick = { state.clearLogs() }) {
                        Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("清空日志")
                    }
                }
            }

            item { SectionTitle("播放与数据") }
            item {
                ActionRow(
                    title = "清空续播位置",
                    detail = "下次播放每首歌都从头开始",
                    icon = Icons.Rounded.RestartAlt,
                    onClick = { state.clearPlaybackProgress() },
                )
            }
            item {
                ActionRow(
                    title = "清空曲库与歌单",
                    detail = "只删应用内的数据，不影响哔哩哔哩上的内容",
                    icon = Icons.Rounded.DeleteSweep,
                    onClick = { confirmClearLibrary = true },
                )
            }

            item { SectionTitle("关于") }
            item {
                Surface(
                    shape = RoundedCornerShape(FollowRadius.large),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Follow 0.2.0",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "仅供学习与技术研究使用。应用不提供、不托管、不分发任何音视频内容，" +
                                "播放内容由使用者自行指定，版权归各自权利人所有。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (confirmClearLibrary) {
        AlertDialog(
            onDismissRequest = { confirmClearLibrary = false },
            title = { Text("清空曲库？") },
            text = { Text("曲目、歌单、续播位置与歌词缓存都会被清除，操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearLibrary = false
                        state.clearLibrary()
                    },
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearLibrary = false }) { Text("取消") }
            },
        )
    }

    if (logVisible) {
        AlertDialog(
            onDismissRequest = { logVisible = false },
            title = { Text("运行日志") },
            text = {
                val content = state.readLog()
                Text(
                    text = content.ifBlank { "暂无日志" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = { logVisible = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = FollowTypeEmphasized.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun UsageRow(label: String, detail: String, value: String) {
    Surface(
        shape = RoundedCornerShape(FollowRadius.medium),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PathCard(title: String, path: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(
        shape = RoundedCornerShape(FollowRadius.medium),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Text(
                    text = path.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ActionRow(
    title: String,
    detail: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(FollowRadius.medium),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}
