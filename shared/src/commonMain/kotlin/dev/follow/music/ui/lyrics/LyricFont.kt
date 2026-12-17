package dev.follow.music.ui.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import followmusic.shared.generated.resources.Res
import followmusic.shared.generated.resources.noto_sans_sc_variable
import org.jetbrains.compose.resources.Font

/**
 * 歌词页自带的可变字族。
 *
 * 系统字体在部分机型上对中文 Medium / Bold 的支持不一致，歌词页因此内置 Noto Sans SC 可变字体，
 * 按 wght 轴取档：只声明实际用到的 400 / 500 / 600 / 700，避免字体合成出不受控的假粗体。
 * 资源仅由歌词页使用，应用其余界面继续沿用系统字体。
 */
// 歌词页字重由内置可变字体的 wght 轴控制，不再重复绘制仿粗体
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#内置可变字体与字重
@Composable
internal fun rememberLyricFontFamily(): FontFamily {
    val normal = Font(
        resource = Res.font.noto_sans_sc_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    )
    val medium = Font(
        resource = Res.font.noto_sans_sc_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    )
    val semiBold = Font(
        resource = Res.font.noto_sans_sc_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    )
    val bold = Font(
        resource = Res.font.noto_sans_sc_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    )
    return remember(normal, medium, semiBold, bold) {
        FontFamily(normal, medium, semiBold, bold)
    }
}
