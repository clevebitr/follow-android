package dev.follow.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import dev.follow.music.core.ImageThumbSmall
import dev.follow.music.core.imageUrlFor

/**
 * 封面共享变形：在 [source] 与 [target] 两个矩形之间插值绘制同一张封面。
 *
 * 内部按目标矩形布局，再通过画布平移与缩放映射到当前插值矩形，避免圆角被等比缩放拉扁；
 * 过渡过程中把小缩略图交叉淡入为原图，原图未加载时也不会跳变。
 * 播放页的胶囊展开与歌单详情的条目展开共用这一份实现。
 */
@Composable
fun ExpandCoverMorph(
    progress: () -> Float,
    source: Rect,
    target: Rect,
    sourceCornerRadiusPx: Float,
    targetCornerRadiusPx: Float,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    if (target.width <= 0f || target.height <= 0f || source.width <= 0f || source.height <= 0f) return

    val density = LocalDensity.current
    val targetWidthDp = with(density) { target.width.toDp() }
    val targetHeightDp = with(density) { target.height.toDp() }
    val high = MaterialTheme.colorScheme.surfaceContainerHigh
    val low = MaterialTheme.colorScheme.surfaceContainer
    val placeholder = remember(high, low) { Brush.linearGradient(listOf(high, low)) }
    val missing = coverUrl.isNullOrBlank()
    val smallUrl = remember(coverUrl) { imageUrlFor(coverUrl, ImageThumbSmall) }
    val originalUrl = remember(coverUrl) { imageUrlFor(coverUrl, null) }
    val clipPathMemo = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithContent {
                val p = progress().coerceIn(0f, 1f)
                val rect = lerpRect(source, target, p)
                val radius = sourceCornerRadiusPx + (targetCornerRadiusPx - sourceCornerRadiusPx) * p
                clipPathMemo.reset()
                clipPathMemo.addRoundRect(RoundRect(rect, CornerRadius(radius, radius)))
                val contentScope = this
                clipPath(clipPathMemo) {
                    translate(left = rect.left, top = rect.top) {
                        scale(
                            scaleX = rect.width / target.width,
                            scaleY = rect.height / target.height,
                            pivot = Offset.Zero,
                        ) {
                            with(contentScope) { drawContent() }
                        }
                    }
                }
            },
    ) {
        Box(modifier = Modifier.size(targetWidthDp, targetHeightDp)) {
            if (missing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(placeholder),
                )
            } else {
                AsyncImage(
                    model = smallUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - coverCrossfade(progress()) },
                )
                AsyncImage(
                    model = originalUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = coverCrossfade(progress()) },
                )
            }
        }
    }
}

/** 播放页用的封面变形入口：圆角以 dp 给出，内部换算成像素后复用 [ExpandCoverMorph]。 */
@Composable
internal fun PlayerCoverMorph(
    progress: () -> Float,
    source: Rect,
    target: Rect,
    coverUrl: String?,
    sourceCornerRadius: Dp,
    targetCornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    ExpandCoverMorph(
        progress = progress,
        source = source,
        target = target,
        sourceCornerRadiusPx = with(density) { sourceCornerRadius.toPx() },
        targetCornerRadiusPx = with(density) { targetCornerRadius.toPx() },
        coverUrl = coverUrl,
        modifier = modifier,
    )
}

private fun lerpRect(from: Rect, to: Rect, progress: Float): Rect = Rect(
    left = from.left + (to.left - from.left) * progress,
    top = from.top + (to.top - from.top) * progress,
    right = from.right + (to.right - from.right) * progress,
    bottom = from.bottom + (to.bottom - from.bottom) * progress,
)

private fun coverCrossfade(progress: Float): Float = smoothStep(0.35f, 0.75f, progress)

private fun smoothStep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
