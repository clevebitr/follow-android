package dev.follow.music.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.theme.ThemeMode
import dev.follow.music.ui.theme.currentIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 预制方案的三色预览：主色、次色与三级色。 */
private data class PresetPreviewColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
)

/**
 * 外观分组。
 *
 * 明暗模式与配色来源各自从三个选项中选一个；预制方案仅在选择预制调色板时展开，
 * 每条用圆形色块预览主色、次色与三级色。背景样式二选一，最后是控制面板律动背景的开关与强度。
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
    val dark = currentIsDarkTheme
    val presetsVisible = appearance.colorSource == ColorSource.Preset
    val previewColors by produceState(
        initialValue = emptyMap<PresetPalette, PresetPreviewColors>(),
        key1 = dark,
        key2 = presetsVisible,
    ) {
        if (!presetsVisible) {
            value = emptyMap()
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            PresetPalette.entries.associateWith { preset ->
                val scheme = dynamicColorScheme(
                    seedColor = Color(preset.seedArgb),
                    isDark = dark,
                    isAmoled = false,
                    style = PaletteStyle.TonalSpot,
                )
                PresetPreviewColors(
                    primary = scheme.primary,
                    secondary = scheme.secondary,
                    tertiary = scheme.tertiary,
                )
            }
        }
    }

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

        AnimatedVisibility(
            visible = presetsVisible,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                PresetPalette.entries.forEach { preset ->
                    ListSectionItem(
                        title = preset.label,
                        detail = preset.detail,
                        leading = {
                            PaletteCircle(previewColors[preset] ?: presetFallbackColors(preset))
                        },
                        divider = true,
                        trailing = {
                            SelectedMark(
                                selected = appearance.colorSource == ColorSource.Preset &&
                                    appearance.preset == preset,
                            )
                        },
                        onClick = { onSelectPreset(preset) },
                    )
                }
            }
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

/** 三色配色在后台算完前，用种子色占位。 */
private fun presetFallbackColors(preset: PresetPalette): PresetPreviewColors {
    val seed = Color(preset.seedArgb)
    return PresetPreviewColors(primary = seed, secondary = seed, tertiary = seed)
}

/** 圆形三色预览：主色占上半部，次色与三级色并排在下半部。 */
@Composable
private fun PaletteCircle(colors: PresetPreviewColors) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    Canvas(modifier = Modifier.size(20.dp)) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val halfWidth = size.width / 2f
        val halfHeight = size.height / 2f
        clipPath(Path().apply { addOval(Rect(center, radius)) }) {
            drawRect(color = colors.primary, size = Size(size.width, halfHeight))
            drawRect(
                color = colors.secondary,
                topLeft = Offset(0f, halfHeight),
                size = Size(halfWidth, halfHeight),
            )
            drawRect(
                color = colors.tertiary,
                topLeft = Offset(halfWidth, halfHeight),
                size = Size(halfWidth, halfHeight),
            )
        }
        drawCircle(
            color = borderColor,
            radius = radius - 0.5.dp.toPx(),
            center = center,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}
