package dev.follow.music.ui.lyrics

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 歌词页排版参数。
 *
 * 正文字号取 26sp，略高于 M3 的 headline-small（24sp），保证 360dp 宽的手机上长句可读；
 * 当前行通过字重、缩放与透明度区分层级，不叠加阴影，避免与封面模糊层混淆。
 */
data class LyricStyle(
    /** 为空时由歌词页注入内置的 Noto Sans SC 可变字体；显式指定时使用调用方传入的值。 */
    val fontFamily: FontFamily? = null,
    val fontSize: TextUnit = 26.sp,
    val lineHeight: TextUnit = 38.sp,
    val translationFontSize: TextUnit = 15.sp,
    val translationLineHeight: TextUnit = 22.sp,
    /** 和声或对唱副行的字号与行高：比正文小一号，显示在主行下方。 */
    val backingFontSize: TextUnit = 18.sp,
    val backingLineHeight: TextUnit = 26.sp,
    /** 主行与副行之间的间距。 */
    val backingGap: Dp = 4.dp,
    /** 对唱歌手小标签的字号与行高。 */
    val speakerFontSize: TextUnit = 13.sp,
    val speakerLineHeight: TextUnit = 18.sp,
    /** 小标签与主行之间的间距。 */
    val speakerGap: Dp = 6.dp,
    /** 副行左侧缩进比例：行宽按 (1 - 该比例) 计算并右对齐。 */
    val backingIndentFraction: Float = 0.15f,
    val lineGap: Dp = 22.dp,
    val translationGap: Dp = 6.dp,
    /** 当前行在歌词区域内的纵向位置，0 为顶部，1 为底部。 */
    val alignFraction: Float = 0.34f,
    val activeWeight: FontWeight = FontWeight.Bold,
    val inactiveWeight: FontWeight = FontWeight.Medium,
    val pastAlpha: Float = 0.44f,
    val futureAlpha: Float = 0.24f,
    val inactiveScale: Float = 0.965f,
    /** 暂停时非当前行放大到接近当前行的比例，继续播放后恢复为 [inactiveScale]。 */
    val pausedInactiveScale: Float = 0.985f,
    val inactiveBlur: Dp = 3.dp,
    /** 逐字擦色的边缘羽化宽度。 */
    val featherWidth: Dp = 12.dp,
    /** 手动拖动歌词时的透明度，拖动期间取消模糊以便看清。 */
    val scrubbingAlpha: Float = 0.62f,
    /** 手动拖动结束后恢复自动跟随的等待时间。 */
    val resumeFollowDelayMs: Long = 1_000L,
) {
    companion object {
        val Default = LyricStyle()
    }
}
