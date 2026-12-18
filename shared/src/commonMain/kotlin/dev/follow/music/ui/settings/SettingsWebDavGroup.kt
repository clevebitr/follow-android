package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.core.formatRelativeTime
import dev.follow.music.data.WebDavConfig
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.state.SyncAction
import dev.follow.music.ui.state.SyncState

/** 可在设置页直接编辑的 WebDAV 配置字段。 */
internal enum class WebDavField(val title: String, val placeholder: String) {
    Server("服务器地址", "https://dav.example.com/dav"),
    User("用户名", "留空表示匿名访问"),
    Password("密码", "留空表示匿名访问"),
    ;

    fun read(config: WebDavConfig): String = when (this) {
        Server -> config.baseUrl
        User -> config.userName
        Password -> config.password
    }

    fun write(config: WebDavConfig, value: String): WebDavConfig = when (this) {
        Server -> config.copy(baseUrl = value)
        User -> config.copy(userName = value)
        Password -> config.copy(password = value)
    }
}

/**
 * WebDAV 同步分组，提供地址与凭据编辑、HTTP 开关、连接测试、上传与恢复。
 *
 * 上传与恢复互不自动触发：上传只写远端，恢复只写本机。
 */
@Composable
internal fun WebDavGroup(
    sync: SyncState,
    onEdit: (WebDavField) -> Unit,
    onSetAllowInsecureHttp: (Boolean) -> Unit,
    onTest: () -> Unit,
    onUpload: () -> Unit,
    onRestore: () -> Unit,
) {
    val config = sync.config
    val lastSynced = config.lastSyncedAtMs
    val lastSyncedText = if (lastSynced > 0L) {
        formatRelativeTime(lastSynced, kotlin.time.Clock.System.now().toEpochMilliseconds())
    } else {
        "从未同步"
    }

    ListSection("WebDAV 同步") {
        ListSectionItem(
            title = "服务器地址",
            detail = config.normalizedUrl.ifBlank { "未设置" },
            monospaceDetail = true,
            icon = Icons.Rounded.Dns,
            divider = true,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.Server) },
        )
        ListSectionItem(
            title = "用户名",
            detail = config.userName.ifBlank { "匿名访问" },
            icon = Icons.Rounded.Person,
            divider = true,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.User) },
        )
        ListSectionItem(
            title = "密码",
            detail = if (config.password.isBlank()) "未设置" else "已保存",
            icon = Icons.Rounded.Lock,
            divider = true,
            trailing = { ListSectionValue("编辑") },
            onClick = { onEdit(WebDavField.Password) },
        )
        ListSectionItem(
            title = "允许不加密的 HTTP 连接",
            detail = if (config.allowInsecureHttp) {
                "已允许：自建 NAS 的 HTTP 地址可用，流量不加密"
            } else {
                "默认关闭：仅局域网自建 WebDAV 需要时开启"
            },
            icon = Icons.Rounded.CloudSync,
            divider = true,
            trailing = {
                Switch(
                    checked = config.allowInsecureHttp,
                    onCheckedChange = onSetAllowInsecureHttp,
                )
            },
            onClick = { onSetAllowInsecureHttp(!config.allowInsecureHttp) },
        )
        ListSectionItem(
            title = "测试连接",
            detail = "验证地址与凭据是否可用",
            icon = Icons.Rounded.CloudSync,
            divider = true,
            trailing = {
                if (sync.action == SyncAction.Testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    ListSectionValue("测试")
                }
            },
            onClick = onTest,
        )
        ListSectionItem(
            title = "上传到云端",
            detail = "合并远端已有数据后写回，不改动本机曲库",
            icon = Icons.Rounded.CloudUpload,
            divider = true,
            trailing = {
                if (sync.action == SyncAction.Uploading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    ListSectionValue("上传")
                }
            },
            onClick = onUpload,
        )
        ListSectionItem(
            title = "从云端恢复",
            detail = "拉取远端并与本机合并 · 上次同步：$lastSyncedText",
            icon = Icons.Rounded.CloudDownload,
            trailing = {
                if (sync.action == SyncAction.Restoring) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    ListSectionValue("恢复")
                }
            },
            onClick = onRestore,
        )
    }
}
