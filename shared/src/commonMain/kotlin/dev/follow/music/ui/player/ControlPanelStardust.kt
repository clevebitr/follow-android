package dev.follow.music.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.follow.music.core.MusicRhythm
import dev.follow.music.core.MusicRhythmSnapshot
import dev.follow.music.ui.theme.EmphasizedEasing
import dev.follow.music.ui.theme.FluidColors
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.rememberFluidColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

// 粒子仅在绘制阶段读状态，30fps 刷新
// agents see: .agents/memories/codes/ui-ControlPanelStardust.md#性能约束
/**
 * 控制面板的星尘粒子背景。
 *
 * 粒子布局与三种颜色由当前封面取色生成：同一张封面每次生成相同的星尘，换曲后种子变化。
 * 每颗粒子有独立的上升速度、横向漂移、摆动与闪烁相位，因此粒子呈漂浮效果，而非整层缩放；
 * 低频能量只给每颗粒子少量沿自身方向的位移，节拍脉冲会提亮并轻微放大光晕。
 *
 * 光晕使用预生成的径向渐变画刷（中心亮、边缘透明），每颗粒子调用一次 drawCircle，
 * 不再使用同心圆叠加。全部绘制在 Compose Canvas 中完成（Skia GPU 硬件加速），
 * 时间与律动只在绘制阶段读取，按 30fps 更新，不触发重组；暂停后亮度回落后停止更新。
 */
@Composable
internal fun ControlPanelStardustBackground(
    isPlaying: Boolean,
    intensity: Float,
    modifier: Modifier = Modifier,
    maskShape: Shape = RectangleShape,
) {
    val layoutDirection = LocalLayoutDirection.current
    val colors = rememberFluidColors(LocalArtworkPalette.current)
    val palette = remember(colors) { StardustPalette.of(colors) }
    val particles = remember(palette.seed) { seedStardustParticles(palette.seed) }
    val motion = remember { StardustMotion() }
    val maskErasePath = remember { MaskErasePath() }
    val layerPaint = remember { Paint() }
    val strength = 0.35f + 0.65f * intensity.coerceIn(0f, 1f)

    // 渐显只更新透明度，不触发重组
    // agents see: .agents/memories/codes/ui-ControlPanelStardust.md#由无到有的渐显
    // 过渡结束后重新显示时从透明渐显到不透明：按 30fps 更新透明度，只在绘制阶段读取；关闭或离开组合时直接消失，没有退场动画。
    val revealState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val steps = (StardustRevealMs / PlayingTickMs).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            delay(PlayingTickMs)
            val t = step / steps.toFloat()
            revealState.floatValue = EmphasizedEasing.transform(t)
        }
        revealState.floatValue = 1f
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                delay(PlayingTickMs)
                motion.advance(PlayingDtSeconds, active = true)
            }
        } else {
            // 暂停后继续更新最多若干次，让律动数值回落到零，随后停止更新。
            for (tick in 0 until PausedDecayTicks) {
                if (motion.isSettled()) break
                delay(PausedTickMs)
                motion.advance(PausedDtSeconds, active = false)
            }
            motion.settle()
        }
    }

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        val reveal = revealState.floatValue
        if (reveal <= 0.002f) return@Canvas
        val hasMask = maskShape !== RectangleShape
        val canvas = drawContext.canvas
        // 光晕会超出画布范围，先按画布矩形裁剪；矩形裁剪不生成软件蒙版。
        canvas.save()
        canvas.clipRect(Rect(0f, 0f, width, height))
        if (hasMask) {
            // 显式开启图层：后续用 Clear 清除圆角外的区域，避免清除到父级画布上的面板底色与背景。
            // 形状裁剪会为每帧重绘生成软件蒙版，因此不使用 shape/clipPath。
            canvas.saveLayer(Rect(0f, 0f, width, height), layerPaint)
        }

        val time = motion.time
        val level = motion.level
        val bass = motion.bass
        val mid = motion.mid
        val high = motion.high
        val pulse = motion.pulse
        val highPulse = motion.highPulse
        val centerX = width * 0.5f
        val centerY = height * 0.5f
        val minDimension = minOf(width, height)

        // 两层大范围柔光作为背景，同样使用径向渐变，边缘完全透明。
        drawSoftGlow(
            brush = palette.glows[0],
            centerX = centerX - width * 0.24f + sin(time * 0.28f) * width * 0.08f,
            centerY = centerY + cos(time * 0.22f) * height * 0.12f,
            radius = width * 0.62f,
            alpha = (0.16f + level * 0.16f) * strength * reveal,
        )
        drawSoftGlow(
            brush = palette.glows[1],
            centerX = centerX + width * 0.26f + cos(time * 0.24f) * width * 0.07f,
            centerY = centerY + sin(time * 0.3f) * height * 0.1f,
            radius = width * 0.5f,
            alpha = (0.12f + bass * 0.16f) * strength * reveal,
        )

        // 不同频段驱动不同颜色组：低频推动位移与光晕，中频加快漂移与摆动，高频提亮闪烁。
        val rhythmAlpha = 0.24f + 0.5f * level + 0.35f * pulse + 0.2f * highPulse
        val radiusBoost = 0.7f + level * 0.45f + pulse * 0.4f
        val bassPushBase = bass * strength * minDimension * 0.06f
        val midPushBase = mid * strength * minDimension * 0.02f

        particles.forEach { particle ->
            val bandEnergy = when (particle.colorIndex) {
                0 -> bass
                1 -> mid
                else -> high
            }
            val sparkle = if (particle.colorIndex == 2) highPulse else 0f
            val driftBoost = 1f + mid * 0.55f * particle.bandReactivity
            // 每颗粒子独立上升并摆动，在边缘淡出后从另一侧进入，避免位置突然跳变。
            val xNorm = wrap01(
                particle.baseX +
                    particle.velocityX * time * driftBoost +
                    sin(time * (particle.wobbleSpeed + mid * 0.8f * particle.bandReactivity) + particle.phase) *
                    particle.wobbleAmp * (1f + mid * 0.6f),
            )
            val yNorm = wrap01(
                particle.baseY +
                    particle.velocityY * time * driftBoost +
                    cos(
                        time * (particle.wobbleSpeed * 0.9f + mid * 0.7f * particle.bandReactivity) +
                            particle.phase * 1.3f,
                    ) * particle.wobbleAmp * 0.75f * (1f + mid * 0.5f),
            )
            val edgeFade = (minOf(xNorm, 1f - xNorm, yNorm, 1f - yNorm) / EdgeFadeWidth)
                .coerceIn(0f, 1f)
            if (edgeFade <= 0.01f) return@forEach

            val twinkle = 0.62f + 0.38f * sin(
                time * (particle.twinkleSpeed + high * 2.2f * particle.bandReactivity) + particle.twinklePhase,
            )
            val bandAlpha = rhythmAlpha + bandEnergy * 0.32f + sparkle * 0.3f
            val alpha = (particle.alpha * twinkle * edgeFade * bandAlpha * strength * reveal).coerceIn(0f, 0.95f)
            if (alpha <= 0.01f) return@forEach

            // 低频与中频只给粒子少量沿自身方向的位移，各粒子独立响应，不整体缩放画布。
            val push = (bassPushBase + midPushBase) * particle.reactivity * (0.6f + bandEnergy * 0.8f)
            val x = xNorm * width + cos(particle.pushAngle) * push
            val y = yNorm * height + sin(particle.pushAngle) * push
            val glowRadius = particle.glowScale * minDimension * (radiusBoost + bandEnergy * 0.28f + sparkle * 0.22f)

            drawSoftGlow(
                brush = palette.glows[particle.colorIndex],
                centerX = x,
                centerY = y,
                radius = glowRadius,
                alpha = alpha,
            )
        }

        // DstIn 只作用于绘制几何覆盖的像素，用圆角路径无法清除路径外的部分；
        // 因此改为构造面板外部区域的路径，用 Clear 清除。
        if (hasMask) {
            val erasePath = maskErasePath.obtain(size, maskShape, layoutDirection, this)
            drawPath(erasePath, Color.Black, blendMode = BlendMode.Clear)
            canvas.restore()
        }
        canvas.restore()
    }
}

/** 面板外部区域的缓存路径：尺寸与形状不变时只构造一次。 */
private class MaskErasePath {
    private val path = Path()
    private var width = -1f
    private var height = -1f
    private var shape: Shape? = null

    fun obtain(
        size: Size,
        maskShape: Shape,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        if (width != size.width || height != size.height || shape !== maskShape) {
            width = size.width
            height = size.height
            shape = maskShape
            val inside = Path().apply {
                addOutline(maskShape.createOutline(size, layoutDirection, density))
            }
            val full = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
            path.reset()
            path.op(full, inside, PathOperation.Difference)
        }
        return path
    }
}

/** 用预生成的径向渐变画刷绘制一团柔光；画刷以原点为单位圆，通过画布变换移动到目标位置与大小。 */
private fun DrawScope.drawSoftGlow(
    brush: Brush,
    centerX: Float,
    centerY: Float,
    radius: Float,
    alpha: Float,
) {
    if (alpha <= 0.004f || radius <= 0.5f) return
    withTransform({
        translate(centerX, centerY)
        scale(radius, radius, pivot = Offset.Zero)
    }) {
        drawCircle(brush = brush, radius = 1f, center = Offset.Zero, alpha = alpha)
    }
}

private fun wrap01(value: Float): Float = value - floor(value)

/** 粒子池：全部参数由封面配色生成的种子决定，同一封面下布局保持不变。 */
private data class StardustParticle(
    val baseX: Float,
    val baseY: Float,
    val velocityX: Float,
    val velocityY: Float,
    val wobbleAmp: Float,
    val wobbleSpeed: Float,
    val phase: Float,
    val twinkleSpeed: Float,
    val twinklePhase: Float,
    val glowScale: Float,
    val alpha: Float,
    val colorIndex: Int,
    val reactivity: Float,
    val bandReactivity: Float,
    val pushAngle: Float,
)

private class StardustPalette(
    val glows: List<Brush>,
    val seed: Int,
) {
    companion object {
        fun of(colors: FluidColors): StardustPalette {
            val list = listOf(colors.lead, colors.accent, colors.base)
            val seed = list.fold(17) { acc, color ->
                val packed = (channel(color.red) shl 16) or (channel(color.green) shl 8) or channel(color.blue)
                acc * 31 + packed
            }
            val glows = list.map { color ->
                val core = lerp(color, Color.White, 0.55f)
                Brush.radialGradient(
                    0f to core.copy(alpha = 1f),
                    0.28f to color.copy(alpha = 0.72f),
                    0.62f to color.copy(alpha = 0.22f),
                    1f to color.copy(alpha = 0f),
                    center = Offset.Zero,
                    radius = 1f,
                )
            }
            return StardustPalette(glows = glows, seed = seed)
        }

        private fun channel(value: Float): Int = (value * 255f).toInt().coerceIn(0, 255)
    }
}

private fun seedStardustParticles(seed: Int): List<StardustParticle> {
    val random = Random(seed)
    return List(StardustParticleCount) {
        val colorRoll = random.nextFloat()
        val colorIndex = when {
            colorRoll < 0.45f -> 0
            colorRoll < 0.8f -> 1
            else -> 2
        }
        StardustParticle(
            baseX = random.nextFloat(),
            baseY = random.nextFloat(),
            velocityX = (random.nextFloat() * 2f - 1f) * 0.022f,
            velocityY = -(0.012f + random.nextFloat() * 0.024f),
            wobbleAmp = 0.008f + random.nextFloat() * 0.018f,
            wobbleSpeed = 0.5f + random.nextFloat() * 1.1f,
            phase = random.nextFloat() * TwoPi,
            twinkleSpeed = 0.7f + random.nextFloat() * 1.9f,
            twinklePhase = random.nextFloat() * TwoPi,
            glowScale = 0.014f + random.nextFloat() * 0.026f,
            alpha = 0.5f + random.nextFloat() * 0.45f,
            colorIndex = colorIndex,
            reactivity = 0.4f + random.nextFloat() * 1.1f,
            bandReactivity = 0.6f + random.nextFloat() * 0.8f,
            pushAngle = random.nextFloat() * TwoPi,
        )
    }
}

/** 界面侧的律动平滑处理：对音频线程约 50Hz 的更新再平滑一次，避免数值跳变。 */
private class StardustMotion {
    var time by mutableFloatStateOf(0f)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var bass by mutableFloatStateOf(0f)
        private set
    var pulse by mutableFloatStateOf(0f)
        private set
    var mid by mutableFloatStateOf(0f)
        private set
    var high by mutableFloatStateOf(0f)
        private set
    var highPulse by mutableFloatStateOf(0f)
        private set

    private var smoothLevel = 0f
    private var smoothBass = 0f
    private var smoothMid = 0f
    private var smoothHigh = 0f
    private var smoothPulse = 0f
    private var smoothHighPulse = 0f

    fun advance(dt: Float, active: Boolean) {
        time += dt
        val snapshot = if (active) MusicRhythm.snapshot else MusicRhythmSnapshotZero
        smoothLevel = approach(smoothLevel, snapshot.level, dt, attack = 0.06f, release = 0.24f)
        smoothBass = approach(smoothBass, snapshot.bass, dt, attack = 0.05f, release = 0.22f)
        smoothMid = approach(smoothMid, snapshot.mid, dt, attack = 0.07f, release = 0.26f)
        smoothHigh = approach(smoothHigh, snapshot.high, dt, attack = 0.04f, release = 0.16f)
        smoothPulse = approach(smoothPulse, snapshot.pulse, dt, attack = 0.03f, release = 0.16f)
        smoothHighPulse = approach(smoothHighPulse, snapshot.highPulse, dt, attack = 0.03f, release = 0.12f)
        level = smoothLevel
        bass = smoothBass
        mid = smoothMid
        high = smoothHigh
        pulse = smoothPulse
        highPulse = smoothHighPulse
    }

    fun isSettled(): Boolean =
        smoothLevel < 0.004f && smoothBass < 0.004f && smoothMid < 0.004f &&
            smoothHigh < 0.004f && smoothPulse < 0.004f && smoothHighPulse < 0.004f

    fun settle() {
        smoothLevel = 0f
        smoothBass = 0f
        smoothMid = 0f
        smoothHigh = 0f
        smoothPulse = 0f
        smoothHighPulse = 0f
        level = 0f
        bass = 0f
        mid = 0f
        high = 0f
        pulse = 0f
        highPulse = 0f
    }

    private fun approach(current: Float, target: Float, dt: Float, attack: Float, release: Float): Float {
        val timeConstant = if (target > current) attack else release
        val factor = (1.0 - exp(-dt / timeConstant)).toFloat().coerceIn(0f, 1f)
        return current + (target - current) * factor
    }
}

private val MusicRhythmSnapshotZero = MusicRhythmSnapshot()

private const val StardustParticleCount = 42
private const val EdgeFadeWidth = 0.07f
private const val PlayingTickMs = 32L
private const val PausedTickMs = 64L
private const val PausedDecayTicks = 12
private const val PlayingDtSeconds = 0.032f
private const val PausedDtSeconds = 0.064f
private const val TwoPi = (PI * 2.0).toFloat()

/** 粒子背景从透明到完全显示的时长；比控件入场时间更长，使出现过程更平缓。 */
private const val StardustRevealMs = 860L
