package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionSubgroup
import dev.follow.music.ui.components.ListSectionValue
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.Screen
import kotlinx.coroutines.delay
import dev.follow.music.ui.state.setFloatingLyricsEnabled
import dev.follow.music.ui.state.setFloatingLyricsLocked
import dev.follow.music.ui.state.refreshFloatingLyrics
import dev.follow.music.ui.state.openFloatingLyricsStyle

/** 悬浮歌词分组的帮助内容。 */
private val FloatingLyricsHelp = HelpContent(
    title = "悬浮歌词说明",
    paragraphs = listOf(
        "悬浮窗歌词：需要在系统设置中授予「显示在其他应用上层」权限；首次开启会跳到授权页，授权后再次打开开关生效。浮层跟随本应用播放显示当前歌词，开启后未运行可再点一次重新拉起，失败原因见运行日志。",
        "位置锁定：锁定后浮层不接收触摸，拖动不会挪动浮层；可在通知栏或本页解锁。",
        "样式与位置：进入后调整字号、字重、文字颜色、底板、圆角与内边距，并选择对齐方式与浮层位置。",
    ),
)

/**
 * 悬浮歌词设置分组。
 *
 * 未获得悬浮窗权限时先打开系统授权页，授权后需要再次打开开关才会生效。
 * 样式细节放在「样式与位置」条目中。
 */
@Composable
internal fun FloatingLyricsGroup(state: FollowAppState) {
    // 浮层上的小锁与通知栏开关都会改写磁盘上的设置，回到设置页时需重新读取。
    // 分区页面常驻组合，`LaunchedEffect(Unit)` 只在首次进入时执行，因此以当前屏幕为键。
    LaunchedEffect(state.screen) {
        if (state.screen is Screen.Settings) state.refreshFloatingLyrics()
    }

    val enabled = state.floatingLyrics.enabled
    val granted = FloatingLyricsHost.overlayPermissionGranted()

    // 开关状态与服务运行状态不同步，切换后短暂轮询，以便显示启动失败的原因。
    var running by remember { mutableStateOf(FloatingLyricsHost.isRunning()) }
    var failure by remember { mutableStateOf(FloatingLyricsHost.lastError()) }
    LaunchedEffect(enabled) {
        repeat(12) {
            running = FloatingLyricsHost.isRunning()
            failure = FloatingLyricsHost.lastError()
            if (enabled == running) return@LaunchedEffect
            delay(250)
        }
    }

    ListSection(
        title = "悬浮歌词",
        help = FloatingLyricsHelp,
        contentPadding = PaddingValues(8.dp),
    ) {
        ListSectionSubgroup(title = "显示控制") {
            ListSectionItem(
                title = "悬浮窗歌词",
                detail = when {
                    !granted -> "需要「显示在其他应用上层」权限，点一下去授权"
                    enabled && running -> "已开启，跟随本应用的播放显示"
                    enabled -> failure ?: "已开启但浮层没在运行，点一下重新拉起"
                    else -> null
                },
                divider = true,
                trailing = {
                    Switch(
                        checked = enabled,
                        onCheckedChange = { value ->
                            if (!value) {
                                state.setFloatingLyricsEnabled(false)
                                FloatingLyricsHost.stop()
                            } else if (FloatingLyricsHost.start()) {
                                state.setFloatingLyricsEnabled(true)
                            } else {
                                FloatingLyricsHost.openOverlayPermissionSettings()
                            }
                        },
                    )
                },
                onClick = {
                    if (enabled) {
                        state.setFloatingLyricsEnabled(false)
                        FloatingLyricsHost.stop()
                    } else if (FloatingLyricsHost.start()) {
                        state.setFloatingLyricsEnabled(true)
                    } else {
                        FloatingLyricsHost.openOverlayPermissionSettings()
                    }
                },
            )
            ListSectionItem(
                title = "位置锁定",
                detail = if (state.floatingLyrics.locked) {
                    "已锁定：浮层不接收触摸，可在通知栏或这里解锁"
                } else {
                    "未锁定"
                },
                icon = Icons.Rounded.Lock,
                trailing = {
                    Switch(
                        checked = state.floatingLyrics.locked,
                        onCheckedChange = { value -> state.setFloatingLyricsLocked(value) },
                    )
                },
            )
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "样式设置") {
            ListSectionItem(
                title = "样式与位置",
                icon = Icons.Rounded.Style,
                trailing = { ListSectionValue("编辑") },
                onClick = { state.openFloatingLyricsStyle() },
            )
        }
    }
}
