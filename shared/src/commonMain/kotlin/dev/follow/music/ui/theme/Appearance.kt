package dev.follow.music.ui.theme

import kotlinx.serialization.Serializable

// 系统取色在低版本没有，必须能回落到封面取色
// agents see: .agents/memories/codes/ui-Theme.md#配色来源与背景预留
/**
 * 配色来源。
 *
 * 三个来源互斥：跟着封面走、交给系统的取色引擎、或用户自己挑一套预制调色板。
 */
@Serializable
enum class ColorSource(val label: String, val detail: String) {
    Artwork("封面取色", "从当前曲目的封面生成整套配色"),
    System("系统取色", "跟随系统壁纸的取色结果（Android 12 起）"),
    Preset("预制调色板", "从下面几套方案里选一套"),
    ;

    companion object {
        val Default = Artwork
    }
}

/**
 * 预制调色板。
 *
 * 种子色只存 ARGB 数值，配色仍由 Material Color Utilities 现算，
 * 因此换一套方案就是换一个种子，暗色基调与对比度保持一致。
 */
@Serializable
enum class PresetPalette(val label: String, val seedArgb: Long) {
    Violet("紫灰", 0xFF9C8CD8),
    Ocean("海蓝", 0xFF5B8DEF),
    Forest("松绿", 0xFF5FA980),
    Ember("暮橙", 0xFFE0895A),
    Sakura("樱粉", 0xFFD97FA0),
    ;

    companion object {
        val Default = Violet
    }
}

/**
 * 背景样式。
 *
 * 目前只实现静态模糊（把封面压暗后铺满整页），流体动态版本留在这里：
 * 接入时在 [FollowBackdrop] 里按同一套参数出图即可，调用方不必改。
 */
@Serializable
enum class BackdropStyle(val label: String, val detail: String) {
    Static("静态模糊", "封面放大模糊后铺满整页"),
    Fluid("动态流体", "封面取色的流动模糊背景，开启后更吃 GPU"),
    ;

    companion object {
        val Default = Static
    }
}

/** 外观设置：配色来源、预制方案与背景样式。 */
@Serializable
data class AppearanceSettings(
    val colorSource: ColorSource = ColorSource.Default,
    val preset: PresetPalette = PresetPalette.Default,
    val backdrop: BackdropStyle = BackdropStyle.Default,
) {
    /** 当前该用哪个种子色；只有预制模式读它。 */
    val presetSeed: androidx.compose.ui.graphics.Color
        get() = androidx.compose.ui.graphics.Color(preset.seedArgb)
}
