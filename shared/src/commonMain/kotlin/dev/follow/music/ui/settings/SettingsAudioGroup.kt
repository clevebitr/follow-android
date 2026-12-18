package dev.follow.music.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.state.FollowAppState
import kotlin.math.roundToInt
import dev.follow.music.ui.state.previewAudioSettings
import dev.follow.music.ui.state.commitAudioSettings
import dev.follow.music.ui.state.setNormalizeEnabled
import dev.follow.music.ui.state.setCrossfadeEnabled

/**
 * 音频处理分组。
 *
 * 音量均衡与歌曲交叉淡化各有一个开关和一条参数滑杆。
 * 滑杆拖动只更新内存与运行时，松手后才保存到文件，避免逐帧写文件。
 */
@Composable
internal fun AudioProcessingGroup(state: FollowAppState) {
    val settings = state.audioSettings

    ListSection("音频处理") {
        ListSectionItem(
            title = "音量均衡",
            detail = if (settings.normalizeEnabled) {
                "实时按目标响度调增益，整首播完后记住这首歌，下次直接按固定增益处理"
            } else {
                "关闭：保持原始音量"
            },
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
        ListSectionContent(divider = true) {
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

        ListSectionItem(
            title = "歌曲交叉淡化",
            detail = "下一首提前淡入并与当前曲目重叠，只在自动切歌时生效",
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
