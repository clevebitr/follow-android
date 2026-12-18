package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 悬浮歌词的对齐方式；行宽小于最大宽度时决定内容靠向哪一侧。 */
@Serializable
enum class FloatingLyricsAlignment(val label: String) {
    Start("靠左"),
    Center("居中"),
    End("靠右"),
}

/**
 * 悬浮歌词的样式。
 *
 * 只保存数字与色值，不包含 Compose 类型，使编辑器、渲染器与持久化共用同一份模型，
 * 渲染时再换算为 sp/dp 与 Color。
 *
 * 只有一种文字色：已唱部分使用相同颜色并提高到接近不透明（见
 * `FloatingLyricsTone`），避免多个颜色盖过桌面与封面。
 */
@Serializable
data class FloatingLyricsStyle(
    val textSizeSp: Float = 26f,
    /**
     * 字重使用系统字体实际提供的档位（400/500/700）。
     * 设为 600 时，仅包含 Regular/Medium/Bold 的系统字体会回落到 Medium，显示偏细。
     */
    val fontWeight: Int = 700,
    /** 文字色；已唱与未唱部分仅亮度不同。 */
    val textColorArgb: Long = 0xFFFFFFFF,
    /** 底板不透明度，0 表示不显示底板。 */
    val backgroundAlpha: Float = 0.32f,
    val backgroundArgb: Long = 0xFF141218,
    val cornerRadiusDp: Float = 22f,
    val horizontalPaddingDp: Float = 18f,
    val verticalPaddingDp: Float = 10f,
    /** 窗口最大宽度占可用宽度的比例。 */
    val maxWidthFraction: Float = 0.92f,
    val alignment: FloatingLyricsAlignment = FloatingLyricsAlignment.Center,
    /** 暂停时是否将浮层淡化为半透明，而不是直接隐藏。 */
    val fadeWhenPaused: Boolean = true,
)

/**
 * 浮层在屏幕上的位置。
 *
 * 使用相对比例而不是像素保存，转屏、分屏或更换分辨率后仍位于屏幕的相对同一位置，
 * 不会移出屏幕。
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
    /** 位置锁定：锁定后浮层不接收触摸事件，只能从设置页或通知栏解锁。 */
    val locked: Boolean = false,
    val style: FloatingLyricsStyle = FloatingLyricsStyle(),
    val placement: FloatingLyricsPlacement = FloatingLyricsPlacement(),
)
