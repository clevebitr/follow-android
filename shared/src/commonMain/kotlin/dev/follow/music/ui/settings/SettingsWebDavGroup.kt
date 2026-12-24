package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionSubgroup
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

/** WebDAV 同步分组的帮助内容。 */
private val WebDavHelp = HelpContent(
    title = "WebDAV 同步说明",
    paragraphs = listOf(
        "服务器地址、用户名与密码：保存后用于连接 WebDAV 服务器；地址未写协议时按 https 处理，末尾斜杠会自动去掉。",
        "允许不加密的 HTTP 连接：默认关闭；局域网自建 WebDAV 需要 HTTP 时开启，流量与凭据不加密。",
        "测试连接：验证地址与凭据是否可用，不写入远端数据。",
        "上传到云端：合并远端已有数据后写回，不改动本机曲库，远端独有的曲目统计会一并保留。",
        "从云端恢复：拉取远端数据并与本机合并后只写入本机，不回写远端；远端没有数据时不会合并空数据。",
        "密码以明文存在应用私有目录，只有本应用可读；设备被 root 或安装同签名调试包时可能被读取。",
    ),
)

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

    ListSection(
        title = "WebDAV 同步",
        help = WebDavHelp,
        contentPadding = PaddingValues(8.dp),
    ) {
        ListSectionSubgroup(title = "服务器配置") {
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
                icon = Icons.Rounded.CloudSync,
                trailing = {
                    Switch(
                        checked = config.allowInsecureHttp,
                        onCheckedChange = onSetAllowInsecureHttp,
                    )
                },
                onClick = { onSetAllowInsecureHttp(!config.allowInsecureHttp) },
            )
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "连接与同步") {
            ListSectionItem(
                title = "测试连接",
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
                detail = "上次同步：$lastSyncedText",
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
}
