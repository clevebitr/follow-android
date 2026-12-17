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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.follow.music.core.ImageThumbSmall
import dev.follow.music.core.imageUrlFor

/** 迷你胶囊外壳与描边的比例；过渡层复用同一组数值保证交接不跳。 */
internal const val CapsuleBezelAlpha = 0.72f
internal const val CapsuleBorderAlpha = 0.32f

// 播放页从胶囊容器弹簧展开，收起反向缩回胶囊
// agents see: .agents/memories/codes/ui-PlayerScreen.md#胶囊展开与封面共享变形

/**
 * 播放页的容器展开层。
 *
 * 同一个圆角容器从胶囊外框弹簧扩到全屏/收回去：容器矩形与圆角按进度插值，
 * 贴到胶囊时同步画包边与描边，外层向全屏展开时一起收窄淡出；不画进度底色。
 * 收回到胶囊后立刻把画面交回真实迷你胶囊，不再在覆盖层上继续停留。
 * 所有变换只在绘制阶段读进度，逐帧不重组播放页。
 */
// 过渡状态与矩形只在绘制/图层阶段读，翻转不触发重组
// agents see: .agents/memories/codes/ui-PlayerScreen.md#切歌时封面与曲名的过渡
@Composable
internal fun PlayerExpandTransition(
    progress: () -> Float,
    sourceBounds: () -> Rect?,
    sourceCornerRadiusPx: Float,
    active: () -> Boolean,
    /** 胶囊外壳包边宽度；随容器进度一起收到零，保证交接时边框连续。 */
    sourceBezelPx: Float = 0f,
    /** 本轮展开是否应当从胶囊起步；为真而胶囊矩形未到时先隐藏内容，避免整页先闪一帧。 */
    expectSource: Boolean = false,
    /** 收起已经基本落到胶囊：本层让位给真实迷你胶囊，避免最后一帧内容跳变。 */
    yieldToCapsule: () -> Boolean = { false },
    /** 冷启动先暗中组合并测量播放页，此时不绘制，也不遮住还没入场的真实胶囊。 */
    preparing: () -> Boolean = { false },
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val bezelColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val borderPx = with(LocalDensity.current) { 1.dp.toPx() }
    val containerPath = remember { Path() }
    val innerPath = remember { Path() }
    val ringPath = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxSize()
            // 过渡状态只在绘制阶段读：胶囊矩形上报与过渡开关翻转都不触发这里重新组合。
            .drawWithContent {
                if (preparing()) return@drawWithContent
                val source = sourceBounds()
                when {
                    active() && source != null -> {
                        if (yieldToCapsule()) return@drawWithContent
                        val p = progress().coerceIn(0f, 1f)
                        val rect = playerContainerRect(source, size.width, size.height, p)
                        val radius = playerContainerRadius(sourceCornerRadiusPx, p)
                        val shell = 1f - p
                        val bezel = sourceBezelPx * shell
                        val innerRect = rect.deflate(bezel)
                        val innerRadius = (radius - bezel).coerceAtLeast(0f)
                        drawRect(Color.Black.copy(alpha = 0.24f * p))
                        innerPath.reset()
                        innerPath.addRoundRect(RoundRect(innerRect, CornerRadius(innerRadius, innerRadius)))
                        drawPath(innerPath, baseColor)
                        // 外层包边与描边随容器展开收窄淡出；贴到胶囊时与真实迷你胶囊同一套外观。
                        // 包边只描外圈，不整屏铺一层半透明再被盖住，展开时少一次全屏填充。
                        if (shell > 0.001f) {
                            if (bezel > 0.001f) {
                                val halfBezel = bezel / 2f
                                val ringRect = rect.deflate(halfBezel)
                                val ringRadius = (radius - halfBezel).coerceAtLeast(0f)
                                ringPath.reset()
                                ringPath.addRoundRect(
                                    RoundRect(ringRect, CornerRadius(ringRadius, ringRadius)),
                                )
                                drawPath(
                                    path = ringPath,
                                    color = bezelColor.copy(alpha = CapsuleBezelAlpha * shell),
                                    style = Stroke(width = bezel),
                                )
                            }
                            containerPath.reset()
                            containerPath.addRoundRect(
                                RoundRect(rect, CornerRadius(radius, radius)),
                            )
                            drawPath(
                                path = containerPath,
                                color = borderColor.copy(alpha = CapsuleBorderAlpha * shell),
                                style = Stroke(width = borderPx),
                            )
                        }
                        val contentScope = this
                        clipPath(innerPath) {
                            with(contentScope) { drawContent() }
                        }
                    }

                    // 已开始展开但胶囊矩形还没回来：先让真实胶囊留在原地，本层暂不绘制，
                    // 否则第一帧会把整页内容直接铺出来，看起来像展开动画闪没了。
                    active() && expectSource -> Unit

                    else -> drawContent()
                }
            },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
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
                val p = progress().coerceIn(0f, 1f)
                val rect = lerpRect(source, target, p)
                val radius = sourceRadiusPx + (targetRadiusPx - sourceRadiusPx) * p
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

internal fun playerContainerRect(source: Rect, width: Float, height: Float, progress: Float): Rect {
    // 弹簧在目标处会过冲：夹回 0..1，容器与封面都不会越过胶囊或屏幕边界。
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        left = source.left * (1f - p),
        top = source.top * (1f - p),
        right = source.right + (width - source.right) * p,
        bottom = source.bottom + (height - source.bottom) * p,
    )
}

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
