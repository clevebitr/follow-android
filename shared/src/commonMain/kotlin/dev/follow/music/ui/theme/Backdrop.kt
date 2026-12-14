package dev.follow.music.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.follow.music.ui.components.scrimBrush
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * 页面背景。
 *
 * 两档实现互斥：
 *  - [BackdropStyle.Static]：封面缩小取样后放大模糊，再压一层厚遮罩；
 *  - [BackdropStyle.Fluid]：完全不使用封面图，自己画一层由封面取色生成的流动色场。
 *
 * 性能上有几条硬约束：
 *  1. 带 `Modifier.blur` 的图层必须静止 —— 缩放或位移会让 RenderEffect 每帧重新求值；
 *  2. 光斑的柔边用径向渐变画出来，不套 `Modifier.blur`，之后每帧只改图层位移；
 *  3. 驱动量不跟随帧时钟，按固定间隔跳跃更新，慢速流动不需要每帧重绘。
 */
// 流体档不用封面图，模糊层必须静止、位移交给图层
// agents see: .agents/memories/codes/ui-Theme.md#流体背景的三条约束
@Composable
fun FollowBackdrop(
    style: BackdropStyle,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    scrim: Color = MaterialTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val fluid = style == BackdropStyle.Fluid
    val progress = if (fluid) rememberFluidProgress() else null
    val scrimShader = remember(scrim, fluid) {
        if (fluid) fluidScrimBrush(scrim) else scrimBrush(scrim)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        when {
            fluid && progress != null -> FluidBackdrop(
                progress = progress,
                widthPx = widthPx,
                heightPx = heightPx,
            )

            !coverUrl.isNullOrBlank() -> {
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
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(BackdropDefaults.StaticBlur),
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(scrimShader))

        content()
    }
}

/**
 * 流体背景：一层流动的色场，与封面图无关。
 *
 * 底色是主题色的竖向过渡（主题本身由封面取色生成），再叠三团大而低对比的柔光：
 * 半径都超过屏幕宽度，相互重叠后才连成一片，而不是三个孤立的光斑。
 *
 * 三层色场在一个画布里画完，逐帧只有几条 `drawCircle`；
 * 触发频率由 [BackdropDefaults.DriftTickMs] 控制，不跟屏幕刷新率挂钩。
 */
@Composable
private fun BoxScope.FluidBackdrop(
    progress: State<Float>,
    widthPx: Float,
    heightPx: Float,
) {
    val scheme = MaterialTheme.colorScheme
    val blobs = remember(scheme) {
        listOf(
            FluidBlobSpec(
                color = scheme.primary.copy(alpha = 0.42f),
                phaseOffset = 0f,
                radiusFraction = 0.65f,
                fromX = -0.2f,
                fromY = -0.05f,
                toX = 0.8f,
                toY = 0.55f,
            ),
            FluidBlobSpec(
                color = scheme.tertiary.copy(alpha = 0.34f),
                phaseOffset = 2.1f,
                radiusFraction = 0.6f,
                fromX = 0.9f,
                fromY = 0.9f,
                toX = 0.05f,
                toY = 0.3f,
            ),
            FluidBlobSpec(
                color = scheme.secondary.copy(alpha = 0.28f),
                phaseOffset = 4.2f,
                radiusFraction = 0.52f,
                fromX = 0.45f,
                fromY = 1.1f,
                toX = 0.65f,
                toY = 0.35f,
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()

                drawRect(
                    brush = Brush.verticalGradient(
                        0f to scheme.primaryContainer,
                        0.45f to scheme.surface,
                        1f to scheme.tertiaryContainer.copy(alpha = 0.85f),
                    ),
                )

                val travel = progress.value * 2f * PI.toFloat()
                for (blob in blobs) {
                    val t = (sin(travel + blob.phaseOffset) + 1f) / 2f
                    val center = Offset(
                        x = (blob.fromX + (blob.toX - blob.fromX) * t) * size.width,
                        y = (blob.fromY + (blob.toY - blob.fromY) * t) * size.height,
                    )
                    val radius = size.width * blob.radiusFraction
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(blob.color, Color.Transparent),
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                }
            },
    )
}

/** 一团柔光的参数：颜色、相位与漂移路径都按屏幕比例给。 */
private data class FluidBlobSpec(
    val color: Color,
    val phaseOffset: Float,
    val radiusFraction: Float,
    val fromX: Float,
    val fromY: Float,
    val toX: Float,
    val toY: Float,
)

/**
 * 流体背景的驱动量：0..1 的相位循环。
 *
 * 刻意不用 `InfiniteTransition`：它每帧推进一次状态，等于强迫整帧重绘。
 * 色场本来就慢，这里按 80 毫秒一跳更新，每秒只重绘十几次，观感几乎无差。
 */
@Composable
private fun rememberFluidProgress(): State<Float> {
    val progress = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var phase = 0f
        while (true) {
            delay(BackdropDefaults.DriftTickMs)
            phase += BackdropDefaults.DriftTickMs / BackdropDefaults.DriftDurationMs.toFloat()
            progress.floatValue = phase % 1f
        }
    }

    return progress
}

/** 流体模式下的遮罩：比静态版本薄得多，否则色场会被抹平。 */
private fun fluidScrimBrush(surface: Color): Brush = Brush.verticalGradient(
    0f to surface.copy(alpha = 0.16f),
    0.45f to surface.copy(alpha = 0.34f),
    0.8f to surface.copy(alpha = 0.62f),
    1f to surface.copy(alpha = 0.78f),
)

/** 背景层的默认参数，集中在一处便于以后调。 */
object BackdropDefaults {
    /** 静态档的模糊半径。 */
    val StaticBlur: Dp = 56.dp

    /** 取样边长（像素）：远小于屏幕边长，模糊后看不出差别。 */
    const val SampleSize = 480

    /** 一次相位循环的时长；太短会晕，太长看不出在动。 */
    const val DriftDurationMs = 12_000

    /** 色场位置的更新间隔：慢速流动不需要每帧重算。 */
    const val DriftTickMs = 80L
}
