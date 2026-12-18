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

/** 取色日志使用的统一标签。 */
private const val Tag = "artwork"

/** 取色用的解码边长；调色板内部还会缩小到约一百像素，解码大图只会增加耗时。 */
private const val PaletteDecodeSize = 320

/** 背景最多使用三个色相，更多色相会使配色显得杂乱。 */
private const val MaxSwatches = 3

/** 两个 swatch 的通道距离小于此值时视为同一种颜色，只保留先选中的颜色。 */
private const val NearColorDistance = 60

@Composable
actual fun rememberArtworkPalette(url: String?, fallbackSeed: Color): ArtworkPalette {
    // 不随 url 重置状态：换曲时先保留上一首的颜色，等新封面取色完成后再更新，
    // 避免中间短暂显示主题色。
    var palette by remember {
        mutableStateOf(ArtworkPaletteCache.find(url) ?: ArtworkPalette(fallbackSeed, emptyList()))
    }

    LaunchedEffect(url, fallbackSeed) {
        if (url.isNullOrBlank()) {
            palette = ArtworkPalette(fallbackSeed, emptyList())
            return@LaunchedEffect
        }
        val extracted = extractArtworkPalette(url, fallbackSeed)
        ArtworkPaletteCache.store(url, extracted)
        if (palette != extracted) palette = extracted
    }

    val current = palette
    if (!url.isNullOrBlank()) {
        ArtworkPaletteCache.find(url)?.let { return it }
    }
    return current
}

// 取色需用软件位图，硬件位图无法读取像素
// agents see: .agents/memories/codes/ui-Theme.md#封面取色为何总落在回落色
/**
 * 解码封面并分析调色板，返回种子色与背景色相。
 *
 * 调色板需要直接读取像素，因此必须解码为软件位图。Coil 在 Android 8 及以上默认
 * 使用 `HARDWARE` 配置，读取像素与缩放都会抛出异常，捕获后只能返回回落颜色，
 * 表现为背景始终是主题色。分析放在后台线程执行，避免阻塞播放页的入场动画。
 */
private suspend fun extractArtworkPalette(url: String, fallbackSeed: Color): ArtworkPalette {
    val context = AppContextHolder.context
    val request = ImageRequest.Builder(context)
        // 取色只需要约一百像素，请求缩略图即可，不下载原图。
        .data(imageUrlFor(url, ImageThumbMedium))
        .size(PaletteDecodeSize)
        .bitmapConfig(Bitmap.Config.ARGB_8888)
        .build()

    val decoded = runCatching {
        (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
    }.onFailure { AppLog.warn(Tag, "封面解码失败：${it.message}") }.getOrNull()
        ?: return ArtworkPalette(fallbackSeed, emptyList())

    // 内存缓存可能返回其他请求解出的硬件位图，此处再次检查并转换为软件位图。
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

    // 种子色沿用 Material 的挑选顺序，彩度不足时回退到品牌色。
    val seed = (palette.vibrantSwatch ?: palette.dominantSwatch ?: palette.mutedSwatch)
        ?.let { Color(it.rgb) }
        ?.takeIf(::isVividEnough)
        ?: fallbackSeed

    // 背景色相需要明显区分，颜色接近的 swatch 铺到屏幕上无法分辨。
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
 * 判断颜色是否具有足够彩度，接近灰白的封面会使动态配色变为无彩色。
 * 通道极差不小于 24 时视为可用，与 Material 对种子色谱度的要求一致。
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

/** 判断两个颜色的通道距离是否足够小，过近时视为同一颜色。 */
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

/** 将种子色格式化为日志中可读的十六进制字符串。 */
private fun seedHex(color: Color): String =
    color.toArgb().toUInt().toString(16).uppercase().padStart(8, '0')
