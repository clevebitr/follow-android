package dev.follow.music.ui.player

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
import androidx.compose.ui.graphics.Color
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

// 播放页从胶囊容器弹簧展开，收起反向缩回胶囊
// agents see: .agents/memories/codes/ui-PlayerScreen.md#胶囊展开与封面共享变形

/**
 * 播放页的容器展开层。
 *
 * 同一个圆角容器从胶囊外框弹簧扩到全屏/收回去：容器矩形与圆角按进度插值，
 * 底层画胶囊外壳与进度底色，中层是播放页内容（由调用方按进度处理背景透明度），
 * 到胶囊后再用 [slotActive] 的遮罩把胶囊普通元素从下方推入、当前页内容向上推出。
 * 所有变换只在绘制与图层块里读进度，逐帧不重组播放页。
 */
@Composable
internal fun PlayerExpandTransition(
    progress: () -> Float,
    sourceBounds: Rect?,
    sourceCornerRadiusPx: Float,
    active: Boolean,
    slotActive: Boolean,
    slotProgress: () -> Float,
    hideSlotFaceCover: Boolean,
    capsuleFace: @Composable (hideCover: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val source = sourceBounds
    val transitionActive = active && source != null
    val sourceWidthDp = with(density) { (source?.width ?: 1f).toDp() }
    val sourceHeightDp = with(density) { (source?.height ?: 1f).toDp() }
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val containerPath = remember { Path() }

    val rootModifier = if (transitionActive) {
        Modifier.drawWithContent {
            val p = progress()
            val rect = playerContainerRect(source!!, size.width, size.height, p)
            val radius = playerContainerRadius(sourceCornerRadiusPx, p)
            val alpha = p.coerceIn(0f, 1f)
            drawRect(Color.Black.copy(alpha = 0.24f * alpha))
            containerPath.reset()
            containerPath.addRoundRect(RoundRect(rect, CornerRadius(radius, radius)))
            drawPath(containerPath, baseColor)
            val contentScope = this
            clipPath(containerPath) {
                with(contentScope) { drawContent() }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(rootModifier),
    ) {
        // 第一层：播放页内容；元素切换阶段整体淡出。
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (slotActive) {
                            Modifier.graphicsLayer {
                                alpha = 1f - slotProgress().coerceIn(0f, 1f)
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                content()
            }
        }

        // 第二层：缩放完成后，胶囊完整外观（边框、进度、封面、文字与按钮）整体淡入。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (transitionActive && slotActive) {
                        Modifier.drawWithContent {
                            val p = progress()
                            val rect = playerContainerRect(source!!, size.width, size.height, p)
                            val contentScope = this
                            translate(left = rect.left, top = rect.top) {
                                scale(
                                    scaleX = rect.width / source.width,
                                    scaleY = rect.height / source.height,
                                    pivot = Offset.Zero,
                                ) {
                                    with(contentScope) { drawContent() }
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (transitionActive && slotActive) {
                Box(
                    modifier = Modifier
                        .size(sourceWidthDp, sourceHeightDp)
                        .graphicsLayer { alpha = slotProgress().coerceIn(0f, 1f) },
                ) {
                    capsuleFace(hideSlotFaceCover)
                }
            }
        }
    }
}

/**
 * 胶囊封面到播放页大封面的共享变形层。
 *
 * 整层按屏幕坐标裁剪圆角矩形，圆角在胶囊与目标圆角间插值；内部封面按目标矩形布局，
 * 再用画布平移/缩放映射到当前插值矩形，因此圆角不会被非等比缩放拉扁。
 * 途中把小缩略图交叉淡入为原图，避免原图未加载时先闪占位色。
 */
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
    if (target.width <= 0f || target.height <= 0f || source.width <= 0f || source.height <= 0f) return

    val density = LocalDensity.current
    val targetWidthDp = with(density) { target.width.toDp() }
    val targetHeightDp = with(density) { target.height.toDp() }
    val sourceRadiusPx = with(density) { sourceCornerRadius.toPx() }
    val targetRadiusPx = with(density) { targetCornerRadius.toPx() }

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
                val p = progress()
                val rect = lerpRect(source, target, p)
                val radius = sourceRadiusPx + (targetRadiusPx - sourceRadiusPx) * p.coerceIn(0f, 1f)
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

internal fun playerContainerRect(source: Rect, width: Float, height: Float, progress: Float): Rect = Rect(
    left = source.left * (1f - progress),
    top = source.top * (1f - progress),
    right = source.right + (width - source.right) * progress,
    bottom = source.bottom + (height - source.bottom) * progress,
)

internal fun playerContainerRadius(sourceRadiusPx: Float, progress: Float): Float =
    sourceRadiusPx * (1f - progress.coerceIn(0f, 1f))

private fun coverCrossfade(progress: Float): Float =
    smoothStep(0.35f, 0.75f, progress)

private fun lerpRect(from: Rect, to: Rect, progress: Float): Rect = Rect(
    left = from.left + (to.left - from.left) * progress,
    top = from.top + (to.top - from.top) * progress,
    right = from.right + (to.right - from.right) * progress,
    bottom = from.bottom + (to.bottom - from.bottom) * progress,
)

private fun smoothStep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
