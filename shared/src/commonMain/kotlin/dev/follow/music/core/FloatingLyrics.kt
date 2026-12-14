package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 悬浮歌词的对齐方式；行宽不足最大宽度时决定画面往哪边靠。 */
@Serializable
enum class FloatingLyricsAlignment(val label: String) {
    Start("靠左"),
    Center("居中"),
    End("靠右"),
}

/** 可调参数的取值范围与步长，编辑器与学生端都读这一份。 */
object FloatingLyricsLimits {
    const val TextSizeMinSp = 16f
    const val TextSizeMaxSp = 40f

    const val BackgroundAlphaMin = 0f
    const val BackgroundAlphaMax = 1f

    const val CornerRadiusMaxDp = 40f

    const val PaddingMinDp = 4f
    const val PaddingMaxDp = 32f

    const val MaxWidthMinFraction = 0.4f
    const val MaxWidthMaxFraction = 1f

    /** 上下文行数：0 表示只显示当前行，2 表示上下各一行的三行版。 */
    const val ContextLinesMax = 2

    /** 可选字重，与 M3 的 title/label 角色保持同一档差异。 */
    val FontWeights = listOf(400, 500, 600, 700)
}

/**
 * 悬浮歌词的样式。
 *
 * 只存数字与色值，不存 Compose 类型：编辑器、渲染器与持久化共用同一份模型，
 * 渲染时才换算成 sp/dp 与 Color。所有默认值都按「黑底下压得住、白字不刺眼」调过。
 */
@Serializable
data class FloatingLyricsStyle(
    val textSizeSp: Float = 26f,
    val fontWeight: Int = 600,
    /** 未唱部分的文字色。 */
    val textColorArgb: Long = 0xFFFFFFFF,
    /** 已唱部分的高亮色。 */
    val highlightColorArgb: Long = 0xFFD6C8FF,
    /** 底板不透明度，0 表示不要底板。 */
    val backgroundAlpha: Float = 0.32f,
    val backgroundArgb: Long = 0xFF141218,
    val cornerRadiusDp: Float = 22f,
    val horizontalPaddingDp: Float = 18f,
    val verticalPaddingDp: Float = 10f,
    /** 窗口最大宽度占可用宽度的比例。 */
    val maxWidthFraction: Float = 0.92f,
    /** 当前行上下各显示几行，0..2。 */
    val contextLines: Int = 1,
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

/** 悬浮歌词的整体设置：是否开启、样式与位置。 */
@Serializable
data class FloatingLyricsSettings(
    val enabled: Boolean = false,
    val style: FloatingLyricsStyle = FloatingLyricsStyle(),
    val placement: FloatingLyricsPlacement = FloatingLyricsPlacement(),
)
