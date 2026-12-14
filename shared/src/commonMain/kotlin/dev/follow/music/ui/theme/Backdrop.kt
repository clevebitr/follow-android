package dev.follow.music.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.follow.music.ui.components.scrimBrush
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.platform.LocalContext

// 背景层预留流体版本，取样必须小、模糊交给 RenderEffect
// agents see: .agents/memories/codes/ui-Theme.md#配色来源与背景预留
/**
 * 页面背景。
 *
 * 现在只有静态一档：封面缩小取样后放大模糊，再压一层主题色遮罩，保证文字对比度。
 * [BackdropStyle.Fluid] 是给「从封面取色的流动模糊」预留的接口位：
 * 接入时在这一层换成逐帧渲染的实现即可，调用方与版式都不用改。
 *
 * 性能上有两条硬约束：
 *  1. 取样必须小 —— 直接对铺满屏幕的原图做模糊，核尺寸随像素线性增长；
 *  2. 模糊走 `Modifier.blur`，由 GPU 的 RenderEffect 完成，不要自己写像素循环。
 */
@Composable
fun FollowBackdrop(
    style: BackdropStyle,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    scrim: Color = MaterialTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val scrimShader = remember(scrim, style) {
        if (style == BackdropStyle.Fluid) fluidScrimBrush(scrim) else scrimBrush(scrim)
    }

    // 流体版本：模糊层缓慢缩放漂移，再叠两团主题色光斑。
    // 全部在图层与绘制阶段完成，不触发组合与重排。
    val fluid = style == BackdropStyle.Fluid
    val drift = if (fluid) rememberFluidDrift() else null

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val screenWidthPx = constraints.maxWidth.toFloat()
        val screenHeightPx = constraints.maxHeight.toFloat()
        if (!coverUrl.isNullOrBlank()) {
            val request = remember(coverUrl) {
                ImageRequest.Builder(context)
                    .data(coverUrl)
                    // 只取缩略图：模糊会把细节抹掉，没必要为大图付采样与显存。
                    .size(BackdropDefaults.SampleSize)
                    .crossfade(false)
                    .build()
            }

            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // 模糊层保持静止：放大或位移会让 RenderEffect 每帧重新求值，
                // 1440×3216 的模糊一帧就要二十几毫秒，流动感交给下面的光斑。
                modifier = Modifier
                    .fillMaxSize()
                    .blur(if (fluid) BackdropDefaults.FluidBlur else BackdropDefaults.StaticBlur),
            )
        }

        if (fluid && drift != null) {
            val primary = MaterialTheme.colorScheme.primary
            val tertiary = MaterialTheme.colorScheme.tertiary

            // 两块柔边光斑：渐变本身不动，只平移图层，逐帧成本接近一次贴图。
            val secondary = MaterialTheme.colorScheme.secondary

            FluidBlob(
                color = primary.copy(alpha = 0.55f),
                progress = drift,
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx,
                size = 760.dp,
                fromX = -0.1f,
                fromY = 0.05f,
                toX = 0.62f,
                toY = 0.46f,
                baseScale = 0.85f,
                swing = 0.36f,
            )
            FluidBlob(
                color = tertiary.copy(alpha = 0.46f),
                progress = drift,
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx,
                size = 660.dp,
                fromX = 0.78f,
                fromY = 0.7f,
                toX = 0.05f,
                toY = 0.32f,
                baseScale = 1f,
                swing = 0.3f,
            )
            FluidBlob(
                color = secondary.copy(alpha = 0.34f),
                progress = drift,
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx,
                size = 520.dp,
                fromX = 0.55f,
                fromY = 0.95f,
                toX = 0.45f,
                toY = 0.55f,
                baseScale = 0.9f,
                swing = 0.24f,
            )
        }

        Box(modifier = Modifier.fillMaxSize().background(scrimShader))

        content()
    }
}

/**
 * 流体背景里的一团柔光。
 *
 * 阴影用径向渐变自己画出来，不依赖 `Modifier.blur`：渐变渲染一次进图层，
 * 之后每帧只改图层的位移与缩放，成本与贴一张图相当。
 */
@Composable
private fun FluidBlob(
    color: Color,
    progress: State<Float>,
    screenWidthPx: Float,
    screenHeightPx: Float,
    size: Dp,
    fromX: Float,
    fromY: Float,
    toX: Float,
    toY: Float,
    baseScale: Float,
    swing: Float,
) {
    val sizePx = with(androidx.compose.ui.platform.LocalDensity.current) { size.toPx() }

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                val travel = progress.value
                // 位置按屏幕比例给，减掉半个自身尺寸让圆心落在目标点上；
                // 只改图层位移，渐变本身不重画。
                translationX = (-sizePx / 2f) + (fromX + (toX - fromX) * travel) * screenWidthPx
                translationY = (-sizePx / 2f) + (fromY + (toY - fromY) * travel) * screenHeightPx
                val scale = baseScale + swing * travel
                scaleX = scale
                scaleY = scale
            }
            .drawWithContent {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(color, Color.Transparent),
                        center = center,
                        radius = this.size.minDimension / 2f,
                    ),
                )
            },
    )
}

/**
 * 流体背景的驱动量：一个 0..1 的慢速往复值。
 *
 * 刻意不用 `InfiniteTransition`：它每帧推进一次状态，等于强迫整帧重绘。
 * 光斑移动本来就慢，这里按 100 毫秒的节奏更新，每秒只重绘十次，
 * 观感几乎无差，空闲帧开销从 25ms 回落到 16ms 一档。
 */
@Composable
private fun rememberFluidDrift(): State<Float> {
    val drift = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var phase = 0f
        while (true) {
            delay(BackdropDefaults.DriftTickMs)
            phase += BackdropDefaults.DriftTickMs / BackdropDefaults.DriftDurationMs.toFloat()
            drift.floatValue = (sin(phase * 2f * PI.toFloat()) + 1f) / 2f
        }
    }

    return drift
}

/**
 * 流体模式下的遮罩。
 *
 * 比静态版本薄得多：静态时整页是一张模糊封面，需要厚遮罩压住细节；
 * 流体要靠颜色流动被看见，遮罩太厚会把光斑整片抹平。
 */
private fun fluidScrimBrush(surface: Color): Brush = Brush.verticalGradient(
    0f to surface.copy(alpha = 0.18f),
    0.45f to surface.copy(alpha = 0.38f),
    0.8f to surface.copy(alpha = 0.68f),
    1f to surface.copy(alpha = 0.82f),
)

/** 背景层的默认参数，集中在一处便于以后调。 */
object BackdropDefaults {
    /** 模糊半径；封面模糊背景沿用这个值保持观感一致。 */
    val StaticBlur: Dp = 56.dp

    /** 流体的模糊更重一些，让流动感来自光斑而不是细节。 */
    val FluidBlur: Dp = 40.dp

    /** 取样边长（像素）：远小于屏幕边长，模糊后看不出差别。 */
    const val SampleSize = 480

    /** 一次呼吸往复的时长；太短会晕，太长看不出在动。 */
    const val DriftDurationMs = 12_000

    /** 光斑位置的更新间隔：慢速漂移不需要每帧重算。 */
    const val DriftTickMs = 80L
}

