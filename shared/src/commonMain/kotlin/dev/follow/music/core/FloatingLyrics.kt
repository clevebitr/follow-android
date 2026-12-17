package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 悬浮歌词的对齐方式；行宽不足最大宽度时决定画面往哪边靠。 */
@Serializable
enum class FloatingLyricsAlignment(val label: String) {
    Start("靠左"),
    Center("居中"),
    End("靠右"),
}

/**
 * 悬浮歌词的样式。
 *
 * 只存数字与色值，不存 Compose 类型：编辑器、渲染器与持久化共用同一份模型，
 * 渲染时才换算成 sp/dp 与 Color。所有默认值都按「黑底下压得住、白字不刺眼」调过。
 *
 * 只有一种文字色：已唱部分不是另一个颜色，而是同一个颜色提到接近不透明（见
 * `FloatingLyricsTone`），颜色统一才不会盖过桌面与封面。
 */
@Serializable
data class FloatingLyricsStyle(
    val textSizeSp: Float = 26f,
    /**
     * 字重取系统字体真正带有的档位（400/500/700）。
     * 写 600 在只带 Regular/Medium/Bold 的系统字体上会回落到 Medium，看起来偏瘦。
     */
    val fontWeight: Int = 700,
    /** 文字色；已唱与未唱只差亮度。 */
    val textColorArgb: Long = 0xFFFFFFFF,
    /** 底板不透明度，0 表示不要底板。 */
    val backgroundAlpha: Float = 0.32f,
    val backgroundArgb: Long = 0xFF141218,
    val cornerRadiusDp: Float = 22f,
    val horizontalPaddingDp: Float = 18f,
    val verticalPaddingDp: Float = 10f,
    /** 窗口最大宽度占可用宽度的比例。 */
    val maxWidthFraction: Float = 0.92f,
    val alignment: FloatingLyricsAlignment = FloatingLyricsAlignment.Center,
    /** 暂停时是否把浮层淡到半透明而不是直接隐藏。 */
    val fadeWhenPaused: Boolean = true,
)

/**
 * 浮层在屏幕上的位置。
 *
 * 存相对分数而不是像素：转屏、分屏、换分辨率之后仍然落在相对的同一处，
 * 不会出现「换个方向就跑到屏幕外」。
 */
@Serializable
data class FloatingLyricsPlacement(
    val xFraction: Float = 0.5f,
    val yFraction: Float = 0.72f,
)

/** 悬浮歌词的整体设置：是否开启、是否锁住位置、样式与位置。 */
@Serializable
data class FloatingLyricsSettings(
    val enabled: Boolean = false,
    /** 位置锁定：锁定后浮层不接收触摸，只能从设置页或通知栏解锁。 */
    val locked: Boolean = false,
    val style: FloatingLyricsStyle = FloatingLyricsStyle(),
    val placement: FloatingLyricsPlacement = FloatingLyricsPlacement(),
)
