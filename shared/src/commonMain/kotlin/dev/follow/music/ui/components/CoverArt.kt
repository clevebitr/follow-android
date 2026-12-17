package dev.follow.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.follow.music.core.ImageThumbSmall
import dev.follow.music.core.imageUrlFor
import dev.follow.music.ui.theme.FollowRadius

/**
 * 封面图。缺少图片时显示主题色斜向渐变，不显示灰色占位块。
 *
 * 形状与渐变都会被记住，列表滚动时同一张封面重组不会创建新的绘制对象。
 * 默认请求小缩略图；需要查看大图时传 `thumbnailSizePx = null` 获取原图。
 */
@Composable
fun CoverArt(
    url: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = FollowRadius.medium,
    thumbnailSizePx: Int? = ImageThumbSmall,
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val high = MaterialTheme.colorScheme.surfaceContainerHigh
    val low = MaterialTheme.colorScheme.surfaceContainer
    val placeholder = remember(high, low) { Brush.linearGradient(listOf(high, low)) }
    val missing = url.isNullOrBlank()
    val requestUrl = remember(url, thumbnailSizePx) { imageUrlFor(url, thumbnailSizePx) }
    val background = if (missing) {
        modifier.clip(shape).background(placeholder)
    } else {
        modifier.clip(shape)
    }

    Box(modifier = background) {
        if (!missing) {
            AsyncImage(
                model = requestUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 毫秒转 `m:ss`，用于进度与时长。 */
fun formatDuration(millis: Long): String {
    if (millis <= 0L) return "--:--"
    val totalSeconds = millis / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}

/** 纵向渐变遮罩，用于封面模糊层，保证文字对比度符合 M3 要求。 */
fun scrimBrush(base: Color): Brush = Brush.verticalGradient(
    0f to base.copy(alpha = 0.30f),
    0.42f to base.copy(alpha = 0.66f),
    1f to base.copy(alpha = 0.94f),
)

/** 嵌套容器的内圆角取外圆角减去内边距，避免内外圆角不匹配。 */
fun innerRadius(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(0.dp)
