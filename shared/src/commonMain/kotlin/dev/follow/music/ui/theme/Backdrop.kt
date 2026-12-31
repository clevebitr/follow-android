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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.follow.music.core.ImageThumbLarge
import dev.follow.music.core.MusicRhythm
import dev.follow.music.core.MusicRhythmSmoother
import dev.follow.music.core.imageUrlFor
import dev.follow.music.ui.components.scrimBrush
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * 页面背景，按 [BackdropStyle] 在两种实现中互斥选择。
 *
 * [BackdropStyle.Static] 使用缩小取样的封面放大模糊，再覆盖不透明度较高的遮罩；
 * [BackdropStyle.Fluid] 不使用封面图，绘制由封面色相驱动的流动色场。
 *
 * 性能约束如下：
 *  1. 使用 `Modifier.blur` 的图层必须保持静止，缩放或位移会让 RenderEffect 每帧重新计算；
 *  2. 光斑的柔边用径向渐变绘制，不使用 `Modifier.blur`，之后只修改绘制参数；
 *  3. 驱动量不跟随帧时钟，按固定间隔更新，慢速流动不需要每帧重绘；
 *  4. 光晕律动与漂移共用同一更新节拍，只修改半径与透明度，不重建画刷。
 */
// 流体档不用封面图，模糊层保持静止
// agents see: .agents/memories/codes/ui-Theme.md#流体背景的三条约束
@Composable
fun FollowBackdrop(
    style: BackdropStyle,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    scrim: Color = MaterialTheme.colorScheme.surface,
    paused: () -> Boolean = { false },
    rhythmEnabled: () -> Boolean = { false },
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalPlatformContext.current
    val surface = MaterialTheme.colorScheme.surface
    val fluid = style == BackdropStyle.Fluid
    val dark = currentIsDarkTheme
    val fluidColors = if (fluid) rememberFluidColors(LocalArtworkPalette.current) else null
    val field = if (fluidColors != null) rememberFluidField(fluidColors, paused, rhythmEnabled) else null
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
                        // 请求缩略图并限制尺寸，模糊后看不出细节差异，大图只会增加采样与显存开销。
                        .size(BackdropDefaults.SampleSize)
                        .crossfade(false)
                        .build()
                }

                // 静态档模糊层按半分辨率离屏计算再放大铺满，模糊半径折半后观感一致，
                // RenderEffect 处理的像素量降为四分之一，全屏模糊不再拖慢播放页动画。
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
            // 静态档和无封面时的遮罩单独成层，避免整屏渐变随内容逐帧重绘；
            // 流体档的遮罩已在流体图层内绘制。
            Box(modifier = Modifier.fillMaxSize().graphicsLayer().background(scrimShader))
        }

        content()
    }
}

/**
 * 流体背景：由封面色相驱动的流动色场。
 *
 * 底色为三色的竖向过渡，叠加三团低对比柔光；柔光半径都超过屏幕宽度，重叠后连成一片。
 * 颜色取自封面，所以无论配色来源如何设置，背景都与当前曲目对应。
 * 三团柔光在同一个画布中绘制，更新间隔由 [BackdropDefaults.DriftTickMs] 控制，不跟随屏幕刷新率。
 *
 * 自带 `graphicsLayer` 用于缓存整屏渐变；画刷在 `drawWithCache` 中按颜色预生成，
 * 每次更新只修改位移，不重建着色器。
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
 * 应用环境色场：铺在整窗底层的流体背景，高度由调用方通过 [modifier] 给定。
 *
 * 与播放页的流体背景共用同一套色场与柔光，区别在底色过渡与收边。
 * 播放页底色在中段经过 `surface` 且遮罩同步换段；只裁出画面上部一条时折点重合会显出横向色带。
 * 这里改为整段单向过渡：上沿保持完整强度，下沿用 DstIn 遮罩逐渐淡出到透明，宽度铺满整窗。
 *
 * 性能沿用流体档约束：位置按 [BackdropDefaults.DriftTickMs] 更新，画刷在 `drawWithCache` 中预生成；
 * 色场按半分辨率绘制再放大两倍，每次填充像素量为整窗的四分之一。
 * 调用方在整窗被其他全屏页覆盖时通过 [paused] 停止推进；[alpha] 只在绘制阶段读取，不触发重组。
 */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    paused: () -> Boolean = { false },
    rhythmEnabled: () -> Boolean = { false },
    alpha: () -> Float = { 1f },
) {
    val surface = MaterialTheme.colorScheme.surface
    val dark = currentIsDarkTheme
    val field = rememberFluidField(rememberFluidColors(LocalArtworkPalette.current), paused, rhythmEnabled)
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
                    // 下沿的 DstIn 遮罩只作用于这层色场，不影响该层之外的界面。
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
 * 环境色场的底色过渡：整段单向变化，中途不经过 `surface`。
 *
 * 播放页版本在中段经过 `surface` 且遮罩同步换段，只取画面上部一条时会显出横向色带。
 */
private fun ambientBaseBrush(colors: FluidColors, dark: Boolean): Brush = Brush.verticalGradient(
    0f to colors.base.copy(alpha = if (dark) 0.55f else 0.22f),
    1f to colors.accent.copy(alpha = if (dark) 0.40f else 0.16f),
)

/** 环境色场的遮罩：整段线性增加不透明度，不设中段折点。 */
private fun ambientScrimBrush(surface: Color, dark: Boolean): Brush = Brush.verticalGradient(
    0f to surface.copy(alpha = if (dark) 0.14f else 0.55f),
    1f to surface.copy(alpha = if (dark) 0.75f else 0.90f),
)

/** 色场的底层竖向过渡；浅色档整体降低不透明度，否则按深色档设置的底色会发灰。 */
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

/** 三团柔光的单位圆径向渐变画刷；位移与尺寸由画布矩阵处理，每次更新不重建 Shader。 */
private fun fluidBlobBrushes(colors: FluidColors): List<Brush> = FluidBlobSpecs.map { blob ->
    Brush.radialGradient(
        0f to colors.of(blob.slot),
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f,
    )
}

// 光晕律动与漂移共用节拍且只改半径透明度
// agents see: .agents/memories/codes/ui-Theme.md#光晕律动
/** 绘制底层色场与三团柔光；相位与律动在绘制阶段读取，变化不重建画刷。 */
private fun DrawScope.drawFluidField(
    field: FluidField,
    baseBrush: Brush,
    blobBrushes: List<Brush>,
) {
    drawRect(brush = baseBrush)

    val travel = field.phase * 2f * PI.toFloat()
    val level = field.level
    FluidBlobSpecs.forEachIndexed { index, blob ->
        val t = (sin(travel + blob.phaseOffset) + 1f) / 2f
        val centerX = (blob.fromX + (blob.toX - blob.fromX) * t) * size.width
        val centerY = (blob.fromY + (blob.toY - blob.fromY) * t) * size.height
        // 三团光晕分别跟随低、中、高频，幅度保持很小，只改变半径与透明度，不做位置抖动。
        val energy = when (index) {
            0 -> field.bass
            1 -> field.mid
            else -> field.high
        }
        val pulse = when (index) {
            0 -> field.pulse
            1 -> 0f
            else -> field.highPulse
        }
        val radiusScale = 1f + level * 0.04f + energy * 0.06f + pulse * 0.03f
        val alpha = (blob.alpha + level * 0.06f + energy * 0.10f + pulse * 0.05f).coerceIn(0f, 0.92f)
        val radius = size.width * blob.radiusFraction * radiusScale
        withTransform({
            translate(centerX, centerY)
            scale(radius, radius, pivot = Offset.Zero)
        }) {
            drawCircle(
                brush = blobBrushes[index],
                radius = 1f,
                center = Offset.Zero,
                alpha = alpha,
            )
        }
    }
}

/** 单团柔光的参数：颜色槽位、不透明度、相位与按屏幕比例给出的漂移路径。 */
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
 * 三团柔光的固定几何参数。
 *
 * 只记录形状与相位，颜色在绘制阶段从 [FluidField] 读取，
 * 因此换曲插值时无需重建这组参数。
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
 * 流体背景的驱动量：相位、配色与光晕律动。
 *
 * 不使用 `InfiniteTransition`，因为它每帧推进状态会导致整帧重绘。
 * 色场变化缓慢，这里按 [BackdropDefaults.DriftTickMs] 的间隔同时推进相位、换曲插值与律动，
 * 每秒只重绘十几次，观感差异很小，换曲时也不会多出一段满帧动画。
 */
private class FluidField(initial: FluidColors) {
    var phase by mutableFloatStateOf(0f)
    var colors by mutableStateOf(initial)
    var level by mutableFloatStateOf(0f)
        private set
    var bass by mutableFloatStateOf(0f)
        private set
    var mid by mutableFloatStateOf(0f)
        private set
    var high by mutableFloatStateOf(0f)
        private set
    var pulse by mutableFloatStateOf(0f)
        private set
    var highPulse by mutableFloatStateOf(0f)
        private set

    private val smoother = MusicRhythmSmoother()
    private var rhythmActive = false
    private var from = initial
    private var target = initial
    private var blend = 1f

    /** 目标配色变化时从当前可见色开始插值，避免插值中途跳回旧起点。 */
    fun retarget(next: FluidColors) {
        if (next == target) return
        from = colors
        target = next
        blend = 0f
    }

    /** 推进一次配色插值；到达目标后不再写入状态，空闲帧不产生重绘。 */
    fun advanceColor() {
        if (blend >= 1f) return
        blend = (blend + BackdropDefaults.ColorFadeStep).coerceAtMost(1f)
        colors = lerpFluidColors(from, target, blend)
    }

    /** 按漂移节拍推进光晕律动；关闭后回落到零并停止写入律动状态。 */
    fun advanceRhythm(dtSeconds: Float, enabled: Boolean) {
        if (enabled) {
            smoother.update(dtSeconds, MusicRhythm.snapshot)
            rhythmActive = true
        } else if (rhythmActive) {
            smoother.decay(dtSeconds)
            if (smoother.isSettled) {
                smoother.reset()
                rhythmActive = false
            }
        } else {
            return
        }
        level = smoother.level
        bass = smoother.bass
        mid = smoother.mid
        high = smoother.high
        pulse = smoother.pulse
        highPulse = smoother.highPulse
    }
}

@Composable
private fun rememberFluidField(
    target: FluidColors,
    paused: () -> Boolean,
    rhythmEnabled: () -> Boolean,
): FluidField {
    val field = remember { FluidField(target) }
    val latest = rememberUpdatedState(target)
    val latestPaused = rememberUpdatedState(paused)
    val latestRhythmEnabled = rememberUpdatedState(rhythmEnabled)

    LaunchedEffect(Unit) {
        var phase = 0f
        while (true) {
            delay(BackdropDefaults.DriftTickMs)
            // 暂停时不写相位：每次写入状态都会触发一次语义树检查，
            // 慢速流动停顿片刻不易察觉，渲染时间需要留给容器与面板动画。
            if (latestPaused.value()) continue
            phase = (phase + BackdropDefaults.DriftTickMs / BackdropDefaults.DriftDurationMs.toFloat()) % 1f
            field.phase = phase
            field.retarget(latest.value)
            field.advanceColor()
            field.advanceRhythm(BackdropDefaults.DriftTickMs / 1000f, latestRhythmEnabled.value())
        }
    }

    return field
}

/** 浅色档的静态遮罩：比深色档更厚，用于降低封面亮度以保证深色文字可读。 */
private fun lightScrimBrush(base: Color): Brush = Brush.verticalGradient(
    0f to base.copy(alpha = 0.72f),
    0.42f to base.copy(alpha = 0.82f),
    1f to base.copy(alpha = 0.94f),
)

/**
 * 流体背景的遮罩，比静态档薄，否则色场会被抹平。
 *
 * 浅色档例外：光斑明度按深色主题设定，薄遮罩无法保证深色文字与图标可读，需要加厚。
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

/** 背景层的默认参数。 */
object BackdropDefaults {
    /** 静态档的模糊半径。 */
    val StaticBlur: Dp = 56.dp

    /** 取样边长（像素），远小于屏幕边长，模糊后看不出差异。 */
    const val SampleSize = 480

    /** 一次相位循环的时长；太短会显得晃动过快，太长不容易看出移动。 */
    const val DriftDurationMs = 12_000

    /** 色场位置的更新间隔，慢速流动不需要每帧重新计算。 */
    const val DriftTickMs = 80L

    /** 换曲时的配色过渡时长，用于折算每一跳的推进比例。 */
    const val ColorFadeMs = 720

    /** 每一跳推进的插值比例；与相位共用同一时间线，不额外启动动画。 */
    val ColorFadeStep: Float = DriftTickMs / ColorFadeMs.toFloat()
}
