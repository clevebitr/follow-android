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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import dev.follow.music.core.MusicRhythm
import dev.follow.music.ui.theme.FluidColors
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.rememberFluidColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// 粒子只在绘制阶段读状态、30fps 限帧、暂停后停刷
// agents see: .agents/memories/codes/ui-ControlPanelStardust.md#性能约束
/**
 * 控制面板的星尘粒子背景。
 *
 * 粒子布局与三色取自当前封面取色：同一张封面每次生成同一套星尘，换曲后种子变化。
 * 律动数据来自音频处理器实时发布的 [MusicRhythm] 快照：整体响度控制亮度与半径，
 * 低频能量推动粒子扩散，起拍脉冲额外提亮。
 *
 * 性能约定：
 *  - 绘制走 Compose Canvas（Skia GPU 硬件加速），不生成位图、不用 Modifier.blur；
 *  - 时间与律动只放在 draw 阶段读取的状态里，30fps 一跳，不触发重组；
 *  - 暂停后只跑几拍把亮度收回去就停掉协程，面板保持静止，不耗电；
 *  - 粒子与配色在记忆化里预分配，逐帧只做算术与几次 drawCircle。
 */
@Composable
internal fun ControlPanelStardustBackground(
    isPlaying: Boolean,
    intensity: Float,
    modifier: Modifier = Modifier,
) {
    val colors = rememberFluidColors(LocalArtworkPalette.current)
    val palette = remember(colors) { StardustPalette.of(colors) }
    val particles = remember(palette.seed) { seedStardustParticles(palette.seed) }
    val motion = remember { StardustMotion() }
    val strength = 0.35f + 0.65f * intensity.coerceIn(0f, 1f)

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                delay(PlayingTickMs)
                motion.advance(PlayingDtSeconds, active = true)
            }
        } else {
            // 暂停后最多再刷几拍把律动收回去，随后完全停掉。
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

        val time = motion.time
        val level = motion.level
        val bass = motion.bass
        val pulse = motion.pulse
        val centerX = width * 0.5f
        val centerY = height * 0.52f
        val minDimension = minOf(width, height)
        val spread = 1f + (bass * 0.16f + pulse * 0.12f) * strength
        val glow = (0.26f + level * 0.46f + pulse * 0.34f) * strength

        // 两团大而淡的柔光垫底，让星尘像浮在磨砂玻璃里而不是贴上去。
        drawCircle(
            color = palette.colors[0].copy(alpha = 0.10f * strength * (0.5f + level)),
            radius = width * 0.55f,
            center = Offset(
                x = centerX - width * 0.22f + sin(time * 0.35f) * width * 0.06f,
                y = centerY,
            ),
        )
        drawCircle(
            color = palette.colors[1].copy(alpha = 0.08f * strength * (0.4f + bass)),
            radius = width * 0.45f,
            center = Offset(
                x = centerX + width * 0.24f,
                y = centerY + cos(time * 0.3f) * height * 0.14f,
            ),
        )

        particles.forEach { particle ->
            val driftX = sin(time * particle.driftSpeedX + particle.phase) * particle.driftAmp
            val driftY = cos(time * particle.driftSpeedY + particle.phase * 1.37f) * particle.driftAmp * 0.7f
            val x = centerX + (particle.x - 0.5f) * width * spread + driftX * width
            val y = centerY + (particle.y - 0.5f) * height * spread + driftY * height
            if (x < -8f || x > width + 8f || y < -8f || y > height + 8f) return@forEach

            val twinkle = 0.7f + 0.3f * sin(time * particle.twinkleSpeed + particle.twinklePhase)
            val alpha = (particle.alpha * twinkle * (0.2f + glow * 0.8f)).coerceIn(0f, 0.92f)
            if (alpha <= 0.01f) return@forEach

            val radius = particle.radius * minDimension *
                (0.82f + level * 0.5f + pulse * 0.4f) * (0.85f + strength * 0.25f)
            val color = palette.colors[particle.colorIndex]
            // 三层同心圆叠出柔光：外晕、内晕、亮核，都是硬件加速的 drawCircle。
            drawCircle(color = color.copy(alpha = alpha * 0.22f), radius = radius * 3.2f, center = Offset(x, y))
            drawCircle(color = color.copy(alpha = alpha * 0.45f), radius = radius * 1.9f, center = Offset(x, y))
            drawCircle(
                color = palette.cores[particle.colorIndex].copy(alpha = alpha * 0.9f),
                radius = radius,
                center = Offset(x, y),
            )
        }
    }
}

/** 粒子池：全部参数由封面配色派生的种子决定，同封面布局稳定。 */
private data class StardustParticle(
    val x: Float,
    val y: Float,
    val radius: Float,
    val alpha: Float,
    val colorIndex: Int,
    val phase: Float,
    val driftSpeedX: Float,
    val driftSpeedY: Float,
    val driftAmp: Float,
    val twinkleSpeed: Float,
    val twinklePhase: Float,
)

private class StardustPalette(
    val colors: List<Color>,
    val cores: List<Color>,
    val seed: Int,
) {
    companion object {
        fun of(colors: FluidColors): StardustPalette {
            val list = listOf(colors.lead, colors.accent, colors.base)
            val seed = list.fold(17) { acc, color ->
                val packed = (channel(color.red) shl 16) or (channel(color.green) shl 8) or channel(color.blue)
                acc * 31 + packed
            }
            return StardustPalette(
                colors = list,
                cores = list.map { lerp(it, Color.White, 0.45f) },
                seed = seed,
            )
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
            x = random.nextFloat(),
            y = random.nextFloat(),
            radius = 0.004f + random.nextFloat() * 0.010f,
            alpha = 0.3f + random.nextFloat() * 0.45f,
            colorIndex = colorIndex,
            phase = random.nextFloat() * TwoPi,
            driftSpeedX = 0.15f + random.nextFloat() * 0.35f,
            driftSpeedY = 0.12f + random.nextFloat() * 0.3f,
            driftAmp = 0.006f + random.nextFloat() * 0.018f,
            twinkleSpeed = 0.6f + random.nextFloat() * 1.8f,
            twinklePhase = random.nextFloat() * TwoPi,
        )
    }
}

/** 律动包络：界面侧再平滑一次，避免音频线程的 50Hz 更新带来跳变。 */
private class StardustMotion {
    var time by mutableFloatStateOf(0f)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var bass by mutableFloatStateOf(0f)
        private set
    var pulse by mutableFloatStateOf(0f)
        private set

    private var smoothLevel = 0f
    private var smoothBass = 0f
    private var smoothPulse = 0f

    fun advance(dt: Float, active: Boolean) {
        time += dt
        val snapshot = if (active) MusicRhythm.snapshot else MusicRhythmSnapshotZero
        smoothLevel = approach(smoothLevel, snapshot.level, dt, attack = 0.06f, release = 0.24f)
        smoothBass = approach(smoothBass, snapshot.bass, dt, attack = 0.05f, release = 0.22f)
        smoothPulse = approach(smoothPulse, snapshot.pulse, dt, attack = 0.03f, release = 0.16f)
        level = smoothLevel
        bass = smoothBass
        pulse = smoothPulse
    }

    fun isSettled(): Boolean =
        smoothLevel < 0.004f && smoothBass < 0.004f && smoothPulse < 0.004f

    fun settle() {
        smoothLevel = 0f
        smoothBass = 0f
        smoothPulse = 0f
        level = 0f
        bass = 0f
        pulse = 0f
    }

    private fun approach(current: Float, target: Float, dt: Float, attack: Float, release: Float): Float {
        val timeConstant = if (target > current) attack else release
        val factor = (1.0 - exp(-dt / timeConstant)).toFloat().coerceIn(0f, 1f)
        return current + (target - current) * factor
    }
}

private val MusicRhythmSnapshotZero = dev.follow.music.core.MusicRhythmSnapshot()

private const val StardustParticleCount = 42
private const val PlayingTickMs = 32L
private const val PausedTickMs = 64L
private const val PausedDecayTicks = 12
private const val PlayingDtSeconds = 0.032f
private const val PausedDtSeconds = 0.064f
private const val TwoPi = (PI * 2.0).toFloat()
