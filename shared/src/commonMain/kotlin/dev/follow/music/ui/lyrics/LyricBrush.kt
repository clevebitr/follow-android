package dev.follow.music.ui.lyrics

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 歌词擦色渐变：在实色终点前保持纯色，随后渐隐到透明。
 *
 * 胶囊预览与播放页歌词的羽化方向不同，由调用方换算实色终点与渐隐终点；
 * 透明端沿用原色相，避免插值到透明黑后颜色发灰。
 */
internal fun sweepBrush(
    solidEndPx: Float,
    fadeEndPx: Float,
    color: Color,
    widthPx: Float,
): Brush {
    val width = widthPx.coerceAtLeast(1f)
    val solidStop = (solidEndPx / width).coerceIn(0f, 1f)
    val fadeStop = (fadeEndPx / width).coerceIn(0f, 1f)
    val transparent = color.copy(alpha = 0f)
    return when {
        fadeStop <= solidStop + 1e-4f -> Brush.horizontalGradient(
            0f to color,
            1f to color,
            endX = width,
        )

        solidStop <= 0f -> Brush.horizontalGradient(
            0f to color,
            fadeStop to transparent,
            endX = width,
        )

        else -> Brush.horizontalGradient(
            0f to color,
            solidStop to color,
            fadeStop to transparent,
            endX = width,
        )
    }
}
