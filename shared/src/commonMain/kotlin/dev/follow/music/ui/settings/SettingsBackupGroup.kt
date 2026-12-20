package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.state.BackupAction
import dev.follow.music.ui.state.BackupState

/** 本地备份与恢复分组的帮助内容。 */
private val BackupHelp = HelpContent(
    title = "本地备份说明",
    paragraphs = listOf(
        "备份到本地文件：把曲库、歌单、收听统计、播放记录、外观、音频、悬浮歌词、队列与统计布局等设置，以及本地曲目封面打包为 ZIP。不包含音频缓存、图片缓存、歌词缓存、运行日志与 WebDAV 密码。",
        "本地音频只保存原文件引用，换设备或卸载重装后需要重新授权或导入。",
        "从备份恢复：选择本应用导出的 ZIP，确认后覆盖本机曲库、设置与本地封面，并停止正在播放的曲目。版本高于当前应用的备份会被拒绝，恢复不会清除运行日志与媒体缓存。",
        "备份不含 WebDAV 密码；服务器地址与用户名相同时沿用本机现有密码，否则需要重新填写。",
    ),
)

/**
 * 本地数据备份与恢复分组。
 *
 * 两项操作通过系统文件选择器保存或选择 ZIP 压缩包，执行中在尾部显示进度。
 */
@Composable
internal fun BackupGroup(
    backup: BackupState,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    ListSection("本地备份", help = BackupHelp) {
        ListSectionItem(
            title = "备份到本地文件",
            icon = Icons.Rounded.SaveAlt,
            divider = true,
            trailing = {
                if (backup.action == BackupAction.Exporting) {
                    BackupSpinner()
                } else {
                    ListSectionValue("备份")
                }
            },
            onClick = if (backup.busy) null else onBackup,
        )
        ListSectionItem(
            title = "从备份恢复",
            icon = Icons.Rounded.RestartAlt,
            trailing = {
                if (backup.action == BackupAction.Restoring) {
                    BackupSpinner()
                } else {
                    ListSectionValue("选择文件")
                }
            },
            onClick = if (backup.busy) null else onRestore,
        )
    }
}

/** 备份操作进行中的小型进度指示。 */
@Composable
private fun BackupSpinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(18.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.primary,
    )
}
