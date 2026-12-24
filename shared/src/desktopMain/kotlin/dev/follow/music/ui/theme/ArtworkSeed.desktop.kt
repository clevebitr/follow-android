package dev.follow.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import dev.follow.music.core.AppLog
import dev.follow.music.core.ImageThumbMedium
import dev.follow.music.core.imageUrlFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import kotlin.math.abs

/** 取色日志使用的统一标签。 */
private const val Tag = "artwork"

/** 取色用的解码边长；分析前还会按步长抽样，解码大图只会增加耗时。 */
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

/**
 * 解码封面并分析调色板，返回种子色与背景色相。
 *
 * 解码与网络请求走 Coil 的共享图片加载器；颜色统计在后台线程按 4 位通道分桶抽样完成，
 * 不引入 Android 的 Palette 依赖。分析失败时返回回落颜色。
 */
private suspend fun extractArtworkPalette(url: String, fallbackSeed: Color): ArtworkPalette {
    val context = PlatformContext.INSTANCE
    val request = ImageRequest.Builder(context)
        // 取色只需要少量像素，请求缩略图即可，不下载原图。
        .data(imageUrlFor(url, ImageThumbMedium))
        .size(PaletteDecodeSize)
        .build()

    val decoded = runCatching {
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }.onFailure { AppLog.warn(Tag, "封面解码失败：${it.message}") }.getOrNull()
        ?: return ArtworkPalette(fallbackSeed, emptyList())

    val candidates = withContext(Dispatchers.Default) {
        runCatching { dominantColors(decoded) }
            .onFailure { AppLog.warn(Tag, "调色板生成失败：${it.message}") }
            .getOrDefault(emptyList())
    }

    // 种子色取出现最多且彩度足够的颜色，彩度不足时回退到品牌色。
    val seed = candidates.firstOrNull(::isVividEnough) ?: fallbackSeed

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
 * 把位图按通道高 4 位分桶，取每桶平均色并按「占比 × 彩度」排序。
 *
 * 步长保证最多抽样约 96×96 个像素，大图不会拖慢分析。
 */
private fun dominantColors(bitmap: Bitmap): List<Color> {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return emptyList()

    class Bucket {
        var count: Int = 0
        var red: Long = 0
        var green: Long = 0
        var blue: Long = 0
    }

    val step = maxOf(1, maxOf(width, height) / 96)
    val buckets = HashMap<Int, Bucket>()
    var y = 0
    while (y < height) {
        var x = 0
        while (x < width) {
            val argb = bitmap.getColor(x, y)
            val alpha = (argb ushr 24) and 0xFF
            // 跳过透明像素，否则透明区域会被统计成黑色。
            if (alpha >= 128) {
                val red = (argb shr 16) and 0xFF
                val green = (argb shr 8) and 0xFF
                val blue = argb and 0xFF
                val key = ((red shr 4) shl 8) or ((green shr 4) shl 4) or (blue shr 4)
                val bucket = buckets.getOrPut(key) { Bucket() }
                bucket.count += 1
                bucket.red += red
                bucket.green += green
                bucket.blue += blue
            }
            x += step
        }
        y += step
    }

    return buckets.values
        .map { bucket ->
            val count = bucket.count.coerceAtLeast(1)
            val color = Color(
                red = (bucket.red / count).toInt(),
                green = (bucket.green / count).toInt(),
                blue = (bucket.blue / count).toInt(),
            )
            color to count
        }
        // 占比高且彩度高的颜色更容易成为配色种子。
        .sortedByDescending { (color, count) -> count * (0.3f + saturationOf(color)) }
        .map { (color, _) -> color }
}

/** 返回颜色的饱和度（0..1）。 */
private fun saturationOf(color: Color): Float {
    val argb = color.toArgb()
    val red = (argb shr 16) and 0xFF
    val green = (argb shr 8) and 0xFF
    val blue = argb and 0xFF
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    return (max - min) / 255f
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
