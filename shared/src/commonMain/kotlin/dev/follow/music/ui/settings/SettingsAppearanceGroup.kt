package dev.follow.music.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.ListSectionSubgroup
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.theme.ThemeMode
import dev.follow.music.ui.theme.currentIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 外观分组的帮助内容：各条目说明集中在此面板。 */
private val AppearanceHelp = HelpContent(
    title = "外观说明",
    paragraphs = listOf(
        "明暗模式：跟随系统时读取系统的深色开关；浅色与深色固定使用对应配色，不受系统设置影响。",
        "配色来源：封面取色从当前曲目封面生成整套配色；系统取色跟随壁纸（Android 12 起，不可用时回退到封面取色）；预制调色板从下方方案中选一套。",
        "预制方案：紫灰为默认方案，中性偏冷；海蓝清透，松绿沉静，暮橙温暖，樱粉柔和。圆形预览上半部为主色，下半部左为次色、右为三级色。",
        "背景样式：静态模糊使用封面模糊后铺满整页；动态流体不用封面图，按封面取色绘制流动色场，不受配色来源设置影响。",
        "控制面板律动：播放页控制面板的星尘粒子背景跟随音乐律动，粒子颜色取自封面，亮度与扩散随音频响度与低频变化。",
        "背景光晕律动：动态流体背景与分区环境色场的光晕随音频频率轻微起伏，变化幅度小于粒子效果；默认关闭，与前一项都关闭时才停止音频分析。",
    ),
)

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
 * 每条用圆形色块预览主色、次色与三级色。背景样式与控制面板律动放在「动态效果」子分组。
 * 条目说明集中在分组标题旁的帮助面板中。
 */
@Composable
internal fun AppearanceGroup(
    appearance: AppearanceSettings,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectSource: (ColorSource) -> Unit,
    onSelectPreset: (PresetPalette) -> Unit,
    onSelectBackdrop: (BackdropStyle) -> Unit,
    onSetPanelRhythmEnabled: (Boolean) -> Unit,
    onSetBackdropRhythmEnabled: (Boolean) -> Unit,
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

    ListSection(
        title = "外观",
        help = AppearanceHelp,
        contentPadding = PaddingValues(8.dp),
    ) {
        ListSectionSubgroup(title = "明暗模式") {
            ThemeMode.entries.forEachIndexed { index, mode ->
                ListSectionItem(
                    title = mode.label,
                    icon = when (mode) {
                        ThemeMode.System -> Icons.Rounded.BrightnessAuto
                        ThemeMode.Light -> Icons.Rounded.LightMode
                        ThemeMode.Dark -> Icons.Rounded.DarkMode
                    },
                    divider = index < ThemeMode.entries.lastIndex,
                    trailing = { SelectedMark(selected = appearance.themeMode == mode) },
                    onClick = { onSelectThemeMode(mode) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "主题颜色") {
            ColorSource.entries.forEachIndexed { index, source ->
                ListSectionItem(
                    title = source.label,
                    icon = when (source) {
                        ColorSource.Artwork -> Icons.Rounded.Palette
                        ColorSource.System -> Icons.Rounded.ColorLens
                        ColorSource.Preset -> Icons.Rounded.Style
                    },
                    divider = presetsVisible || index < ColorSource.entries.lastIndex,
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
                    PresetPalette.entries.forEachIndexed { index, preset ->
                        ListSectionItem(
                            title = preset.label,
                            leading = {
                                PaletteCircle(previewColors[preset] ?: presetFallbackColors(preset))
                            },
                            divider = index < PresetPalette.entries.lastIndex,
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
        }

        Spacer(Modifier.height(8.dp))

        ListSectionSubgroup(title = "动态效果") {
            BackdropStyle.entries.forEach { style ->
                ListSectionItem(
                    title = style.label,
                    icon = Icons.Rounded.BlurOn,
                    divider = true,
                    trailing = { SelectedMark(selected = appearance.backdrop == style) },
                    onClick = { onSelectBackdrop(style) },
                )
            }

            ListSectionItem(
                title = "控制面板律动",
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
            ListSectionItem(
                title = "背景光晕律动",
                icon = Icons.Rounded.AutoAwesome,
                divider = false,
                trailing = {
                    Switch(
                        checked = appearance.backdropRhythmEnabled,
                        onCheckedChange = onSetBackdropRhythmEnabled,
                    )
                },
                onClick = { onSetBackdropRhythmEnabled(!appearance.backdropRhythmEnabled) },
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
