package dev.follow.music.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.theme.ThemeMode

/**
 * 外观分组。
 *
 * 明暗模式与配色来源各自从三个选项中选一个，预制方案各占一条条目，色点放在图标位置；
 * 背景样式二选一，最后是控制面板律动背景的开关与强度。
 */
@Composable
internal fun AppearanceGroup(
    appearance: AppearanceSettings,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectSource: (ColorSource) -> Unit,
    onSelectPreset: (PresetPalette) -> Unit,
    onSelectBackdrop: (BackdropStyle) -> Unit,
    onSetPanelRhythmEnabled: (Boolean) -> Unit,
    onPreviewAppearance: (AppearanceSettings) -> Unit,
    onCommitAppearance: () -> Unit,
) {
    ListSection("外观") {
        ThemeMode.entries.forEach { mode ->
            ListSectionItem(
                title = mode.label,
                detail = mode.detail,
                icon = when (mode) {
                    ThemeMode.System -> Icons.Rounded.BrightnessAuto
                    ThemeMode.Light -> Icons.Rounded.LightMode
                    ThemeMode.Dark -> Icons.Rounded.DarkMode
                },
                divider = true,
                trailing = { SelectedMark(selected = appearance.themeMode == mode) },
                onClick = { onSelectThemeMode(mode) },
            )
        }

        ColorSource.entries.forEach { source ->
            ListSectionItem(
                title = source.label,
                detail = source.detail,
                icon = when (source) {
                    ColorSource.Artwork -> Icons.Rounded.Palette
                    ColorSource.System -> Icons.Rounded.ColorLens
                    ColorSource.Preset -> Icons.Rounded.Style
                },
                divider = true,
                trailing = { SelectedMark(selected = appearance.colorSource == source) },
                onClick = { onSelectSource(source) },
            )
        }

        PresetPalette.entries.forEach { preset ->
            ListSectionItem(
                title = preset.label,
                detail = preset.detail,
                leading = { PaletteDot(color = Color(preset.seedArgb)) },
                divider = true,
                trailing = {
                    SelectedMark(
                        selected = appearance.colorSource == ColorSource.Preset && appearance.preset == preset,
                    )
                },
                onClick = { onSelectPreset(preset) },
            )
        }

        BackdropStyle.entries.forEach { style ->
            ListSectionItem(
                title = style.label,
                detail = style.detail,
                icon = Icons.Rounded.BlurOn,
                divider = true,
                trailing = { SelectedMark(selected = appearance.backdrop == style) },
                onClick = { onSelectBackdrop(style) },
            )
        }

        ListSectionItem(
            title = "控制面板律动",
            detail = "播放页控制面板的星尘粒子背景跟随音乐律动，颜色取自封面",
            icon = Icons.Rounded.AutoAwesome,
            divider = true,
            trailing = {
                Switch(
                    checked = appearance.panelRhythmEnabled,
                    onCheckedChange = onSetPanelRhythmEnabled,
                )
            },
            onClick = { onSetPanelRhythmEnabled(!appearance.panelRhythmEnabled) },
        )
        ListSectionContent {
            AudioSliderRow(
                label = "律动强度",
                valueText = when {
                    appearance.panelRhythmStrength < 0.35f -> "轻"
                    appearance.panelRhythmStrength < 0.75f -> "标准"
                    else -> "强"
                },
                value = appearance.panelRhythmStrength,
                range = 0f..1f,
                steps = 2,
                enabled = appearance.panelRhythmEnabled,
                onChange = { value ->
                    onPreviewAppearance(appearance.copy(panelRhythmIntensity = value))
                },
                onChangeFinished = onCommitAppearance,
            )
        }
    }
}

/** 单选组使用的选中勾标记。 */
@Composable
private fun SelectedMark(selected: Boolean) {
    Icon(
        imageVector = Icons.Rounded.Check,
        contentDescription = null,
        tint = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        modifier = Modifier.size(18.dp),
    )
}

/** 预制方案的颜色圆点，放在条目的图标位置。 */
@Composable
private fun PaletteDot(color: Color) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), CircleShape),
    )
}
