package dev.follow.music.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.desktop.LocalDesktopLayout
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionSubgroup
import dev.follow.music.ui.state.FollowAppState
import kotlin.math.roundToInt
import dev.follow.music.ui.state.previewAudioSettings
import dev.follow.music.ui.state.commitAudioSettings
import dev.follow.music.ui.state.setNormalizeEnabled
import dev.follow.music.ui.state.setCrossfadeEnabled

/** 音频处理分组的帮助内容。 */
private val AudioProcessingHelp = HelpContent(
    title = "音频处理说明",
    paragraphs = listOf(
        "音量均衡：实时按目标响度调整增益，整首播完后记住该曲目的响度，下次播放直接按固定增益处理；关闭时保持原始音量。目标响度可调范围为 -20 至 -12 LUFS。",
        "歌曲交叉淡化：下一首提前淡入并与当前曲目重叠，只在自然播完自动切歌时生效；手动切歌与拖动跳转立即生效。过渡时长为 0 秒表示不淡化。",
    ),
)

/**
 * 音频处理分组。
 *
 * 音量均衡与歌曲交叉淡化各有一个开关和一条参数滑杆。
 * 滑杆拖动只更新内存与运行时，松手后才保存到文件，避免逐帧写文件。
 */
@Composable
internal fun AudioProcessingGroup(state: FollowAppState) {
    val settings = state.audioSettings

    // 桌面端播放器暂不处理响度均衡与交叉淡化，避免开关看起来可用但实际无效。
    if (LocalDesktopLayout.current) {
        ListSection(title = "音频处理", help = AudioProcessingHelp) {
            ListSectionItem(
                title = "桌面端暂不支持",
                detail = "音量均衡与歌曲交叉淡化目前仅在 Android 端生效；桌面端会忽略这两个开关。",
                icon = Icons.Rounded.GraphicEq,
            )
        }
        return
    }

    ListSection(
        title = "音频处理",
        help = AudioProcessingHelp,
        contentPadding = PaddingValues(8.dp),
    ) {
        ListSectionSubgroup(title = "响度均衡") {
            ListSectionItem(
                title = "音量均衡",
                icon = Icons.Rounded.GraphicEq,
                divider = true,
                trailing = {
                    Switch(
                        checked = settings.normalizeEnabled,
                        onCheckedChange = { state.setNormalizeEnabled(it) },
                    )
                },
                onClick = { state.setNormalizeEnabled(!settings.normalizeEnabled) },
            )
            ListSectionContent {
                AudioSliderRow(
                    label = "目标响度",
                    valueText = "${settings.targetLoudness.roundToInt()} LUFS",
                    value = settings.targetLoudness,
                    range = AudioProcessingSettings.MinTargetLoudness..AudioProcessingSettings.MaxTargetLoudness,
                    steps = 7,
                    enabled = settings.normalizeEnabled,
                    onChange = { value ->
                        state.previewAudioSettings(settings.copy(targetLoudnessLufs = value))
                    },
                    onChangeFinished = { state.commitAudioSettings() },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "歌曲过渡") {
            ListSectionItem(
                title = "歌曲交叉淡化",
                icon = Icons.Rounded.SwapHoriz,
                divider = true,
                trailing = {
                    Switch(
                        checked = settings.crossfadeEnabled,
                        onCheckedChange = { state.setCrossfadeEnabled(it) },
                    )
                },
                onClick = { state.setCrossfadeEnabled(!settings.crossfadeEnabled) },
            )
            ListSectionContent {
                AudioSliderRow(
                    label = "过渡时长",
                    valueText = if (settings.crossfadeSeconds <= 0f) {
                        "不淡化"
                    } else {
                        "${settings.crossfadeSeconds.roundToInt()} 秒"
                    },
                    value = settings.crossfadeSeconds,
                    range = 0f..AudioProcessingSettings.MaxCrossfadeSeconds,
                    steps = 11,
                    enabled = settings.crossfadeEnabled,
                    onChange = { value ->
                        state.previewAudioSettings(settings.copy(crossfadeSeconds = value))
                    },
                    onChangeFinished = { state.commitAudioSettings() },
                )
            }
        }
    }
}
