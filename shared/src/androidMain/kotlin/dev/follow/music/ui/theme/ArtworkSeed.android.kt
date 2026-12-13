package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import dev.follow.music.platform.AppContextHolder

@Composable
actual fun rememberArtworkSeedColor(url: String?, fallback: Color): Color {
    var seed by remember(url) { mutableStateOf(fallback) }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            seed = fallback
            return@LaunchedEffect
        }

        val bitmap = runCatching {
            val context = AppContextHolder.context
            val request = ImageRequest.Builder(context)
                .data(url)
                .build()
            val result = context.imageLoader.execute(request)
            (result as? SuccessResult)?.image?.toBitmap()
        }.getOrNull() ?: return@LaunchedEffect

        // 调色板要遍历整张位图，放后台算，避免换曲时卡住播放页的入场动画。
        val palette = withContext(Dispatchers.Default) {
            runCatching { Palette.from(bitmap).generate() }.getOrNull()
        } ?: return@LaunchedEffect

        val picked = palette.vibrantSwatch
            ?: palette.dominantSwatch
            ?: palette.mutedSwatch
            ?: return@LaunchedEffect

        val candidate = Color(picked.rgb)
        seed = if (isVividEnough(candidate)) candidate else fallback
    }

    return seed
}

/**
 * 近乎灰白的封面会让动态配色退化成无彩色，此时改用品牌色，
 * 与 Material 关于「种子色应有足够彩度」的建议一致。
 */
private fun isVividEnough(color: Color): Boolean {
    val argb = color.toArgb()
    val red = (argb shr 16) and 0xFF
    val green = (argb shr 8) and 0xFF
    val blue = argb and 0xFF
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    return max - min >= 24
}
