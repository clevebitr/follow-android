package dev.follow.music.ui.lyrics

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.follow.music.ui.theme.FollowFontFamily

/**
 * 歌词页排版参数。
 *
 * 字号取 M3 Expressive headline-small（24sp）与 title-large（22sp）之间偏上的一档，
 * 保证 360dp 宽的手机上一行长句仍能读；当前行靠字重、字号比例与透明度拉开层级，
 * 不叠加阴影，避免与封面模糊背景糊在一起。
 */
data class LyricStyle(
    val fontFamily: FontFamily = FollowFontFamily,
    val fontSize: TextUnit = 26.sp,
    val lineHeight: TextUnit = 38.sp,
    val translationFontSize: TextUnit = 15.sp,
    val translationLineHeight: TextUnit = 22.sp,
    val lineGap: Dp = 22.dp,
    val translationGap: Dp = 6.dp,
    /** 当前行在歌词区域内的纵向位置，0 为顶部，1 为底部。 */
    val alignFraction: Float = 0.34f,
    val activeWeight: FontWeight = FontWeight.Bold,
    val inactiveWeight: FontWeight = FontWeight.Medium,
    val pastAlpha: Float = 0.44f,
    val futureAlpha: Float = 0.24f,
    val inactiveScale: Float = 0.965f,
    val inactiveBlur: Dp = 3.dp,
    /** 逐字擦色的边缘羽化宽度。 */
    val featherWidth: Dp = 12.dp,
    /** 手动拖动歌词时的透明度，拖动期间取消模糊以便看清。 */
    val scrubbingAlpha: Float = 0.62f,
    /** 手动拖动结束后恢复自动跟随的等待时间。 */
    val resumeFollowDelayMs: Long = 4_000L,
) {
    companion object {
        val Default = LyricStyle()
    }
}
