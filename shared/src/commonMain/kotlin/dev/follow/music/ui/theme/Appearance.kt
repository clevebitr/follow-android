package dev.follow.music.ui.theme

import kotlinx.serialization.Serializable

// 主题壳统一解析明暗，各页面只读配色令牌
// agents see: .agents/memories/codes/ui-Theme.md#明暗模式与配色来源
/**
 * 明暗主题模式。
 *
 * 跟随系统时读取系统的深色开关；浅色与深色由用户指定，不受系统设置影响。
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

// 系统取色在旧版本不可用，需回退到封面取色
// agents see: .agents/memories/codes/ui-Theme.md#配色来源与背景
/**
 * 配色来源。
 *
 * 三个来源互斥：从当前封面取色、使用系统的取色结果，或选用预制调色板。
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
 * 只保存种子色的 ARGB 数值，配色由 Material Color Utilities 计算；
 * 换方案只需换一个种子，明暗两档的基调与对比度保持一致。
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
 * 静态档将封面模糊后铺满整页；流体档不使用封面图，
 * 改为绘制由封面色相驱动的流动色场，不受配色来源设置影响。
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
    /** 动态流体背景与环境色场的光晕是否跟随音乐律动，默认关闭。 */
    val backdropRhythmEnabled: Boolean = false,
) {
    /** 当前预制方案的种子色，仅在配色来源为 [ColorSource.Preset] 时使用。 */
    val presetSeed: androidx.compose.ui.graphics.Color
        get() = androidx.compose.ui.graphics.Color(preset.seedArgb)

    /** 将律动强度限制在 0..1 范围内。 */
    val panelRhythmStrength: Float
        get() = panelRhythmIntensity.coerceIn(0f, 1f)

    /** 任一界面启用律动时，音频侧都需要继续分析并发布快照。 */
    val rhythmAnalysisEnabled: Boolean
        get() = panelRhythmEnabled || backdropRhythmEnabled
}
