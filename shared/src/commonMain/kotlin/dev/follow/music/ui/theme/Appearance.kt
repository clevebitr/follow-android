package dev.follow.music.ui.theme

import kotlinx.serialization.Serializable

// 明暗解析在主题壳里统一完成，各页面只读配色令牌
// agents see: .agents/memories/codes/ui-Theme.md#明暗模式与配色来源
/**
 * 明暗主题模式。
 *
 * 三档互斥：跟随系统时每次组合读系统的深色开关；
 * 浅色与深色是用户显式指定，不再受系统影响。
 */
@Serializable
enum class ThemeMode(val label: String, val detail: String) {
    System("跟随系统", "跟随系统的深色模式开关"),
    Light("浅色", "始终使用浅色底与深色文字"),
    Dark("深色", "始终使用深色底与浅色文字"),
    ;

    companion object {
        val Default = System
    }
}

// 系统取色在低版本没有，必须能回落到封面取色
// agents see: .agents/memories/codes/ui-Theme.md#配色来源与背景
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
 * 因此换一套方案就是换一个种子，明暗两档的基调与对比度保持一致。
 */
@Serializable
enum class PresetPalette(val label: String, val detail: String, val seedArgb: Long) {
    Violet("紫灰", "中性偏冷的紫色，默认方案", 0xFF9C8CD8),
    Ocean("海蓝", "清透的蓝色", 0xFF5B8DEF),
    Forest("松绿", "沉静的松绿", 0xFF5FA980),
    Ember("暮橙", "温暖的暮橙", 0xFFE0895A),
    Sakura("樱粉", "柔和的樱粉", 0xFFD97FA0),
    ;

    companion object {
        val Default = Violet
    }
}

/**
 * 背景样式。
 *
 * 两档互斥：静态档把封面压暗后铺满整页；流体档不用封面图，
 * 改画一层由封面色相驱动的流动色场，与配色的来源设置无关。
 */
@Serializable
enum class BackdropStyle(val label: String, val detail: String) {
    Static("静态模糊", "封面放大模糊后铺满整页"),
    Fluid("动态流体", "不用封面图，直接铺一层封面取色的流动色场"),
    ;

    companion object {
        val Default = Static
    }
}

/** 外观设置：明暗模式、配色来源、预制方案、背景样式与控制面板律动。 */
@Serializable
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.Default,
    val colorSource: ColorSource = ColorSource.Default,
    val preset: PresetPalette = PresetPalette.Default,
    val backdrop: BackdropStyle = BackdropStyle.Default,
    /** 播放页控制面板的星尘粒子背景是否跟随音乐律动。 */
    val panelRhythmEnabled: Boolean = true,
    /** 律动强度（0..1）：映射到粒子亮度、扩散幅度与尺寸。 */
    val panelRhythmIntensity: Float = 0.5f,
) {
    /** 当前该用哪个种子色；只有预制模式读它。 */
    val presetSeed: androidx.compose.ui.graphics.Color
        get() = androidx.compose.ui.graphics.Color(preset.seedArgb)

    /** 律动强度夹到 0..1。 */
    val panelRhythmStrength: Float
        get() = panelRhythmIntensity.coerceIn(0f, 1f)
}
