package dev.follow.music.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.setLanReceiveEnabled

/** 局域网推送分组的帮助说明。 */
private val LanPushHelp = HelpContent(
    title = "局域网推送说明",
    paragraphs = listOf(
        "允许接收：开启后应用位于前台时广播本机，同一网络中的 Follow 可以发现并推送歌曲或歌单；关闭后不再被发现，也不能接收。",
        "发送入口：在曲库长按曲目进入多选后点击「推送到…」，或从歌单菜单、解析歌曲面板点击「推送到…」。",
        "推送内容：只传输标题、艺人、专辑与来源页面链接，不传输音频文件；接收方确认后单曲进入曲库，歌单新建歌单。",
        "DLNA：仅支持单曲投送，媒体流由本机局域网代理转发；在线曲目由本机解析并代带来源页请求头，DLNA 设备无需登录。",
        "应用退到后台或关闭接收开关后停止服务与广播；DLNA 投送按需拉起本地媒体代理。",
    ),
)

/**
 * 局域网推送设置分组。
 *
 * 开关控制本机是否接受推送；下方展示本机设备名与当前监听地址，
 * 便于对照其他设备推送面板中显示的条目。
 */
@Composable
internal fun SettingsLanPushGroup(state: FollowAppState) {
    val enabled = state.lanPushSettings.receiveEnabled
    val status = state.lanStatus

    ListSection(title = "局域网推送", help = LanPushHelp) {
        ListSectionItem(
            title = "允许推送歌曲/歌单到本设备",
            detail = when {
                !enabled -> "关闭时其他设备无法发现本机；发送功能仍可使用"
                !state.lanPermissionGranted -> "需要授予本地网络访问权限才能被发现和接收推送"
                status.advertising && status.addressLine != null -> "正在监听 ${status.addressLine}"
                status.error != null -> status.error
                status.running -> "正在注册局域网服务…"
                else -> "等待应用进入前台后启动服务"
            },
            icon = Icons.Rounded.Devices,
            divider = true,
            trailing = {
                Switch(
                    checked = enabled,
                    onCheckedChange = { state.setLanReceiveEnabled(it) },
                )
            },
            onClick = { state.setLanReceiveEnabled(!enabled) },
        )
        ListSectionItem(
            title = "本机设备",
            detail = when {
                !enabled -> "${status.deviceName} · 未开启接收"
                status.addressLine != null -> "${status.deviceName} · ${status.addressLine}"
                status.error != null -> status.error
                else -> "${status.deviceName} · 正在启动"
            },
            monospaceDetail = true,
        )
    }
}
