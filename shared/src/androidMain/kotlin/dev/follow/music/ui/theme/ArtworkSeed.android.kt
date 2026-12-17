package dev.follow.music.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.bitmapConfig
import coil3.toBitmap
import dev.follow.music.core.AppLog
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.imageUrlFor
import dev.follow.music.platform.AppContextHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** 日志里的统一标签，取色失败与结果都记在这一条线下。 */
private const val Tag = "artwork"

/** 取色用的解码边长：调色板内部还会再缩到百来像素，解大图只是浪费解码时间。 */
private const val PaletteDecodeSize = 320

/** 背景最多用三个色相，再多色场就花了。 */
private const val MaxSwatches = 3

/** 两个 swatch 的通道距离小于此值时视为同一色，只保留先选中的那个。 */
private const val NearColorDistance = 60

@Composable
actual fun rememberArtworkPalette(url: String?, fallbackSeed: Color): ArtworkPalette {
    // 不按 url 重置：换曲时先保留上一首的颜色，等新封面取完再过渡，
    // 否则中间会闪一下主题色。
    var palette by remember { mutableStateOf(ArtworkPalette(fallbackSeed, emptyList())) }

    LaunchedEffect(url, fallbackSeed) {
        palette = if (url.isNullOrBlank()) {
            ArtworkPalette(fallbackSeed, emptyList())
        } else {
            extractArtworkPalette(url, fallbackSeed)
        }
    }

    return palette
}

// 取色必须解软件位图，HARDWARE 位图读不了像素
// agents see: .agents/memories/codes/ui-Theme.md#封面取色为何总落在回落色
/**
 * 一次解码 + 一次调色板分析，产出种子色与背景色相。
 *
 * 调色板要直接读像素，所以解码必须指定软件位图：coil 在 Android 8 以上的
 * 默认配置是 `HARDWARE`，而 hardware bitmap 的 `getPixels` 与缩图都会抛异常，
 * 被 catch 捕获后就只剩下一套回落色 —— 表现是背景永远是主题色。
 *
 * 分析放后台线程：调色板要遍历整张位图，留在主线程会卡住播放页的入场动画。
 */
private suspend fun extractArtworkPalette(url: String, fallbackSeed: Color): ArtworkPalette {
    val context = AppContextHolder.context
    val request = ImageRequest.Builder(context)
        // 取色只要百来像素，请求缩略图即可，不下载原图。
        .data(imageUrlFor(url, ImageThumbMedium))
        .size(PaletteDecodeSize)
        .bitmapConfig(Bitmap.Config.ARGB_8888)
        .build()

    val decoded = runCatching {
        (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
    }.onFailure { AppLog.warn(Tag, "封面解码失败：${it.message}") }.getOrNull()
        ?: return ArtworkPalette(fallbackSeed, emptyList())

    // 内存缓存可能把别的请求解出的 hardware 位图交回来，这里再检查一次。
    val software = if (decoded.config == Bitmap.Config.HARDWARE) {
        decoded.copy(Bitmap.Config.ARGB_8888, false)
    } else {
        decoded
    } ?: return ArtworkPalette(fallbackSeed, emptyList())

    val palette = withContext(Dispatchers.Default) {
        runCatching { Palette.from(software).generate() }
            .onFailure { AppLog.warn(Tag, "调色板生成失败：${it.message}") }
            .getOrNull()
    } ?: return ArtworkPalette(fallbackSeed, emptyList())

    val candidates = listOfNotNull(
        palette.vibrantSwatch,
        palette.lightVibrantSwatch,
        palette.dominantSwatch,
        palette.mutedSwatch,
        palette.darkMutedSwatch,
        palette.darkVibrantSwatch,
        palette.lightMutedSwatch,
    ).map { Color(it.rgb) }

    // 种子色沿用 Material 的挑选顺序，只在彩度不足时回落到品牌色。
    val seed = (palette.vibrantSwatch ?: palette.dominantSwatch ?: palette.mutedSwatch)
        ?.let { Color(it.rgb) }
        ?.takeIf(::isVividEnough)
        ?: fallbackSeed

    // 背景色相要彼此拉得开：贴在一起的两个 swatch 铺到屏幕上会混在一起。
    val swatches = mutableListOf<Color>()
    for (candidate in candidates) {
        if (swatches.size == MaxSwatches) break
        if (!isVividEnough(candidate)) continue
        if (swatches.any { it.isNear(candidate) }) continue
        swatches += candidate
    }

    return ArtworkPalette(seed = seed, swatches = swatches.toList()).also {
        AppLog.info(Tag, "取色完成：色相 ${swatches.size} 个，种子 #${seedHex(seed)}")
    }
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

/** 两个颜色的通道距离是否足够近；近到分不出色相差异时只留一个。 */
private fun Color.isNear(other: Color): Boolean {
    val first = toArgb()
    val second = other.toArgb()
    val distance = channelDistance(first, second, 16) +
        channelDistance(first, second, 8) +
        channelDistance(first, second, 0)
    return distance < NearColorDistance
}

private fun channelDistance(first: Int, second: Int, shift: Int): Int =
    abs(((first shr shift) and 0xFF) - ((second shr shift) and 0xFF))

/** 日志里把种子色写成可对照的十六进制。 */
private fun seedHex(color: Color): String =
    color.toArgb().toUInt().toString(16).uppercase().padStart(8, '0')
