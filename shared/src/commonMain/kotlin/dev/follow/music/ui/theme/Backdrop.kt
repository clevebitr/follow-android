package dev.follow.music.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.follow.music.core.ImageThumbLarge
import dev.follow.music.core.imageUrlFor
import dev.follow.music.ui.components.scrimBrush
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * 页面背景。
 *
 * 两档实现互斥：
 *  - [BackdropStyle.Static]：封面缩小取样后放大模糊，再覆盖一层不透明度较高的遮罩；
 *  - [BackdropStyle.Fluid]：不用封面图，直接画一层由封面色相驱动的流动色场。
 *
 * 性能上有几条硬约束：
 *  1. 带 `Modifier.blur` 的图层必须静止 —— 缩放或位移会让 RenderEffect 每帧重新求值；
 *  2. 光斑的柔边用径向渐变画出来，不套 `Modifier.blur`，之后只改绘制参数；
 *  3. 驱动量不跟随帧时钟，按固定间隔跳跃更新，慢速流动不需要每帧重绘。
 */
// 流体档不用封面图，模糊层必须静止、位移交给光斑
// agents see: .agents/memories/codes/ui-Theme.md#流体背景的三条约束
@Composable
fun FollowBackdrop(
    style: BackdropStyle,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    scrim: Color = MaterialTheme.colorScheme.surface,
    paused: () -> Boolean = { false },
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val surface = MaterialTheme.colorScheme.surface
    val fluid = style == BackdropStyle.Fluid
    val dark = currentIsDarkTheme
    val field = if (fluid) rememberFluidField(rememberFluidColors(LocalArtworkPalette.current), paused) else null
    val scrimShader = remember(scrim, fluid, dark) {
        when {
            fluid -> fluidScrimBrush(scrim, dark)
            dark -> scrimBrush(scrim)
            else -> lightScrimBrush(scrim)
        }
    }

    Box(modifier = modifier.fillMaxSize().background(surface)) {
        when {
            field != null -> FluidBackdrop(field = field, surface = surface, dark = dark, scrim = scrimShader)

            !coverUrl.isNullOrBlank() -> {
                val request = remember(coverUrl) {
                    ImageRequest.Builder(context)
                        .data(imageUrlFor(coverUrl, ImageThumbLarge))
                        // 只取缩略图：模糊会把细节抹掉，没必要为大图付采样与显存。
                        .size(BackdropDefaults.SampleSize)
                        .crossfade(false)
                        .build()
                }

                // 静态档模糊背景按半分辨率离屏求值再放大铺满：模糊半径折半后观感一致，
                // 但 RenderEffect 只处理四分之一的像素量；全屏模糊不再拖慢播放页动画。
                // agents see: .agents/memories/codes/ui-Theme.md#静态模糊背景与换曲换色时机
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.5f)
                        .graphicsLayer {
                            scaleX = 2f
                            scaleY = 2f
                            transformOrigin = TransformOrigin(0f, 0f)
                        },
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(BackdropDefaults.StaticBlur / 2f),
                    )
                }
            }
        }

        if (field == null) {
            // 静态档与无封面时的遮罩单独成层：不然整屏渐变会跟着内容逐帧重画；
            // 流体档的遮罩已画在它自己的层里。
            Box(modifier = Modifier.fillMaxSize().graphicsLayer().background(scrimShader))
        }

        content()
    }
}

/**
 * 流体背景：一层由封面色相驱动的流动色场。
 *
 * 底色是三色的竖向过渡，再叠三团大而低对比的柔光：
 * 半径都超过屏幕宽度，相互重叠后才连成一片，而不是三个孤立的光斑。
 * 颜色来自封面取色，因此无论配色的来源设置是封面、系统还是预制方案，
 * 背景始终呼应正在播放的这首曲子。
 *
 * 三层色场在一个画布里画完，逐帧只有几条 `drawCircle`；
 * 触发频率由 [BackdropDefaults.DriftTickMs] 控制，不跟屏幕刷新率挂钩。
 *
 * 色场自带 `graphicsLayer`：色场是整屏的大面积渐变，不缓存成层就会在每次根绘制时
 * 跟着歌词重画一遍；成层后只有相位变化的那十几帧才重画，其余帧只是一次贴图合成。
 * 渐变画刷在 `drawWithCache` 里按颜色预生成，每跳只改位移，不重建着色器。
 */
@Composable
private fun BoxScope.FluidBackdrop(
    field: FluidField,
    surface: Color,
    dark: Boolean,
    scrim: Brush,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawWithCache {
                val baseBrush = fluidBaseBrush(field.colors, surface, dark)
                val blobBrushes = fluidBlobBrushes(field.colors)
                onDrawWithContent {
                    drawContent()
                    drawFluidField(field = field, baseBrush = baseBrush, blobBrushes = blobBrushes)
                    drawRect(brush = scrim)
                }
            },
    )
}

// 分区色场复用流体场并遮罩收边
// agents see: .agents/memories/codes/ui-Theme.md#整窗环境色场与滚动衔接
/**
 * 应用环境色场：铺在整窗底层的流体背景，高度由调用方给定。
 *
 * 与播放页的流体背景共用同一套色场与柔光，区别在底色过渡与收边：
 * 播放页的底色是「基底 -> surface -> 次色」两段，中段几处折点落在同一高度，
 * 在只占上部一条的色场里会显出一道横向色带；这里改为整段单向过渡，
 * 上沿满强度、下沿用 DstIn 遮罩单调淡出到透明。宽度铺满整窗，无须两侧收边。
 *
 * 性能上沿用流体档的全部约束：位置按 80ms 一跳推进、画刷在 drawWithCache 里预生成、
 * 成层后每跳只重画这一层。色场本身是柔和的渐变，按半分辨率绘制再放大两倍，
 * 每跳的填充像素量只有整窗的四分之一，与静态模糊背景的做法一致。
 * 调用方用 [paused] 在整窗被别的全屏页盖住时停掉推进；
 * [alpha] 只在绘制阶段读取，不触发重组。
 */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    paused: () -> Boolean = { false },
    alpha: () -> Float = { 1f },
) {
    val surface = MaterialTheme.colorScheme.surface
    val dark = currentIsDarkTheme
    val field = rememberFluidField(rememberFluidColors(LocalArtworkPalette.current), paused)
    val scrim = remember(surface, dark) { ambientScrimBrush(surface, dark) }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize(0.5f)
                .graphicsLayer {
                    this.alpha = alpha()
                    scaleX = 2f
                    scaleY = 2f
                    transformOrigin = TransformOrigin(0f, 0f)
                    // 下沿的 DstIn 遮罩只作用于这层色场，不牵连同层之外的界面。
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithCache {
                    val baseBrush = ambientBaseBrush(field.colors, dark)
                    val blobBrushes = fluidBlobBrushes(field.colors)
                    val bottomMask = Brush.verticalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawFluidField(field = field, baseBrush = baseBrush, blobBrushes = blobBrushes)
                        drawRect(brush = scrim)
                        drawRect(brush = bottomMask, blendMode = BlendMode.DstIn)
                    }
                },
        )
    }
}

/**
 * 环境色场的底色过渡：整段单向，不在中途落回 `surface`。
 *
 * 播放页那版底色在 45% 处经过一次 `surface`，遮罩也在同一位置换段：
 * 整屏时看不出来，裁到画面上部一条后几处折点叠齐，会显出一道横向色带。
 */
private fun ambientBaseBrush(colors: FluidColors, dark: Boolean): Brush = Brush.verticalGradient(
    0f to colors.base.copy(alpha = if (dark) 0.55f else 0.22f),
    1f to colors.accent.copy(alpha = if (dark) 0.40f else 0.16f),
)

/** 环境色场的遮罩：整段线性加厚，不设中段折点。 */
private fun ambientScrimBrush(surface: Color, dark: Boolean): Brush = Brush.verticalGradient(
    0f to surface.copy(alpha = if (dark) 0.14f else 0.55f),
    1f to surface.copy(alpha = if (dark) 0.75f else 0.90f),
)

/** 色场的底层竖向过渡；浅色档整体压淡，否则按深色观感调过的底色会发灰。 */
private fun fluidBaseBrush(colors: FluidColors, surface: Color, dark: Boolean): Brush =
    if (dark) {
        Brush.verticalGradient(
            0f to colors.base.copy(alpha = 0.55f),
            0.45f to surface,
            1f to colors.accent.copy(alpha = 0.45f),
        )
    } else {
        Brush.verticalGradient(
            0f to colors.base.copy(alpha = 0.22f),
            0.45f to surface,
            1f to colors.accent.copy(alpha = 0.18f),
        )
    }

/** 三团柔光的单位圆径向渐变画刷：画布矩阵负责位移与尺寸，每跳不重建 Shader。 */
private fun fluidBlobBrushes(colors: FluidColors): List<Brush> = FluidBlobSpecs.map { blob ->
    val blobColor = colors.of(blob.slot).copy(alpha = blob.alpha)
    Brush.radialGradient(
        0f to blobColor,
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f,
    )
}

/** 画出底层色场与三团柔光；相位在绘制期读取，换相位不重建画刷。 */
private fun DrawScope.drawFluidField(
    field: FluidField,
    baseBrush: Brush,
    blobBrushes: List<Brush>,
) {
    drawRect(brush = baseBrush)

    val travel = field.phase * 2f * PI.toFloat()
    FluidBlobSpecs.forEachIndexed { index, blob ->
        val t = (sin(travel + blob.phaseOffset) + 1f) / 2f
        val centerX = (blob.fromX + (blob.toX - blob.fromX) * t) * size.width
        val centerY = (blob.fromY + (blob.toY - blob.fromY) * t) * size.height
        val radius = size.width * blob.radiusFraction
        withTransform({
            translate(centerX, centerY)
            scale(radius, radius, pivot = Offset.Zero)
        }) {
            drawCircle(
                brush = blobBrushes[index],
                radius = 1f,
                center = Offset.Zero,
            )
        }
    }
}

/** 一团柔光的参数：取哪个槽位的颜色、相位与漂移路径都按屏幕比例给。 */
private data class FluidBlobSpec(
    val slot: FluidSlot,
    val alpha: Float,
    val phaseOffset: Float,
    val radiusFraction: Float,
    val fromX: Float,
    val fromY: Float,
    val toX: Float,
    val toY: Float,
)

/**
 * 三团柔光的固定几何。
 *
 * 只描述形状与相位，颜色在绘制期从 [FluidField] 取，
 * 这样换曲插值不需要重建整组参数。
 */
private val FluidBlobSpecs = listOf(
    FluidBlobSpec(
        slot = FluidSlot.Lead,
        alpha = 0.40f,
        phaseOffset = 0f,
        radiusFraction = 0.65f,
        fromX = -0.2f,
        fromY = -0.05f,
        toX = 0.8f,
        toY = 0.55f,
    ),
    FluidBlobSpec(
        slot = FluidSlot.Accent,
        alpha = 0.32f,
        phaseOffset = 2.1f,
        radiusFraction = 0.6f,
        fromX = 0.9f,
        fromY = 0.9f,
        toX = 0.05f,
        toY = 0.3f,
    ),
    FluidBlobSpec(
        slot = FluidSlot.Base,
        alpha = 0.26f,
        phaseOffset = 4.2f,
        radiusFraction = 0.52f,
        fromX = 0.45f,
        fromY = 1.1f,
        toX = 0.65f,
        toY = 0.35f,
    ),
)

/**
 * 流体背景的驱动量：相位与配色。
 *
 * 刻意不用 `InfiniteTransition`：它每帧推进一次状态，等于强迫整帧重绘。
 * 色场本来就慢，这里按 80 毫秒一跳同时推进相位与换曲插值，
 * 每秒只重绘十几次，观感几乎无差，换曲时也不会额外多出一段满帧动画。
 */
private class FluidField(initial: FluidColors) {
    var phase by mutableFloatStateOf(0f)
    var colors by mutableStateOf(initial)

    private var from = initial
    private var target = initial
    private var blend = 1f

    /** 目标配色变了就从当前可见色重新起步，避免插值到一半又跳回旧起点。 */
    fun retarget(next: FluidColors) {
        if (next == target) return
        from = colors
        target = next
        blend = 0f
    }

    /** 推进一跳到期的插值；走完之后不再写状态，空闲帧不产生重绘。 */
    fun advanceColor() {
        if (blend >= 1f) return
        blend = (blend + BackdropDefaults.ColorFadeStep).coerceAtMost(1f)
        colors = lerpFluidColors(from, target, blend)
    }
}

@Composable
private fun rememberFluidField(target: FluidColors, paused: () -> Boolean): FluidField {
    val field = remember { FluidField(target) }
    val latest = rememberUpdatedState(target)
    val latestPaused = rememberUpdatedState(paused)

    LaunchedEffect(Unit) {
        var phase = 0f
        while (true) {
            delay(BackdropDefaults.DriftTickMs)
            // 过渡动画期间不写相位：每次状态写入都会触发一次语义树检查，
            // 慢速流动停半秒肉眼无感，展开渲染时间却要留给容器与面板弹簧。
            if (latestPaused.value()) continue
            phase = (phase + BackdropDefaults.DriftTickMs / BackdropDefaults.DriftDurationMs.toFloat()) % 1f
            field.phase = phase
            field.retarget(latest.value)
            field.advanceColor()
        }
    }

    return field
}

/** 浅色档的静态遮罩：比深色版厚得多，把封面压成淡底色才托得住深色文字。 */
private fun lightScrimBrush(base: Color): Brush = Brush.verticalGradient(
    0f to base.copy(alpha = 0.72f),
    0.42f to base.copy(alpha = 0.82f),
    1f to base.copy(alpha = 0.94f),
)

/**
 * 流体模式下的遮罩：比静态版本薄得多，否则色场会被抹平。
 *
 * 浅色档例外：光斑明度按深色主题调过，薄遮罩托不住深色文字与图标，必须加厚。
 */
private fun fluidScrimBrush(surface: Color, dark: Boolean): Brush = if (dark) {
    Brush.verticalGradient(
        0f to surface.copy(alpha = 0.16f),
        0.45f to surface.copy(alpha = 0.34f),
        0.8f to surface.copy(alpha = 0.62f),
        1f to surface.copy(alpha = 0.78f),
    )
} else {
    Brush.verticalGradient(
        0f to surface.copy(alpha = 0.60f),
        0.45f to surface.copy(alpha = 0.70f),
        0.8f to surface.copy(alpha = 0.84f),
        1f to surface.copy(alpha = 0.92f),
    )
}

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

    /** 换曲时的配色过渡时长，按 tick 折算成一跳的推进量。 */
    const val ColorFadeMs = 720

    /** 每一跳推进的插值比例；与相位共用同一条时间线，不额外开动画。 */
    val ColorFadeStep: Float = DriftTickMs / ColorFadeMs.toFloat()
}
