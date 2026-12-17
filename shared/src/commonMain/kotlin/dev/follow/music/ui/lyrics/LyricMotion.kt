package dev.follow.music.ui.lyrics

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 歌词滚动与行缩放的弹簧参数和错峰延迟，规则对齐 AMLL 的 spring / stagger 实现。
 */

/** 弹簧规格：对应 Compose `spring(stiffness, dampingRatio)`。 */
internal class LyricSpringSpec(val stiffness: Float, val dampingRatio: Float)

/** 行缩放的弹簧：mass 2、damping 25、stiffness 100 折算到单位质量。 */
internal val LyricScaleSpringSpec = LyricSpringSpec(
    stiffness = 50f,
    dampingRatio = 25f / (2f * sqrt(200f)),
)

/**
 * 纵向滚动弹簧策略。
 *
 * Seek 与间奏用临界阻尼慢弹簧且不回弹；曲末用中速；正常播放按当前行与上一行的
 * 时间间隔在 150~195 刚度之间调节，阻尼比固定略过阻尼（1.06），比旧参数稍慢。
 */
internal fun lyricScrollSpringSpec(
    isSeek: Boolean,
    isInterlude: Boolean,
    intervalMs: Long?,
    isEndOfSong: Boolean = false,
): LyricSpringSpec {
    if (isSeek || isInterlude) return LyricSpringSpec(68f, 1f)
    if (isEndOfSong) return LyricSpringSpec(130f, 1.06f)
    if (intervalMs == null) return LyricSpringSpec(68f, 1f)

    val clamped = intervalMs.coerceIn(100L, 800L)
    var ratio = 1f - (clamped - 100L) / 700f
    ratio = ratio.coerceAtLeast(0f).pow(0.2f)
    val stiffness = 150f + ratio * 45f
    return LyricSpringSpec(stiffness, 1.06f)
}

/**
 * 单行的阶梯式启动延迟（毫秒）。
 *
 * 复刻 AMLL 的累加规则：从最上面的行往下逐行累加 0.05s，焦点行之后每行把步长除以 1.05，
 * 被视口上沿裁掉的行不参与累加。只用于自动跟随的滚动，拖动期间不延迟；
 * 行缩放不吃这个延迟，否则暂停/继续会一行一行地缩。
 */
internal fun staggerDelayMs(
    rowIndex: Int,
    activeRowIndex: Int,
    rowTopsPx: List<Float>,
    rowHeightsPx: List<Float>,
    scrollTargetPx: Float,
    topSpacerPx: Float,
): Long {
    if (rowIndex <= 0) return 0L

    var delayMs = 0f
    var baseDelayMs = 50f
    val limit = minOf(rowIndex, rowTopsPx.size, rowHeightsPx.size)

    for (index in 0 until limit) {
        val bottomOnScreen = topSpacerPx + rowTopsPx[index] + rowHeightsPx[index] - scrollTargetPx
        if (bottomOnScreen >= 0f) {
            delayMs += baseDelayMs
            if (index >= activeRowIndex) baseDelayMs /= 1.05f
        }
    }
    return delayMs.roundToLong()
}

/**
 * 一次算出每一行的阶梯延迟，避免逐行调用 [staggerDelayMs] 造成平方级遍历。
 *
 * 累加顺序与逐行计算完全一致：从顶部往下，被视口上沿裁掉的行不计入，
 * 焦点行之后每计入一行把步长除以 1.05。
 */
internal fun staggerDelaysMs(
    rowCount: Int,
    activeRowIndex: Int,
    rowTopsPx: List<Float>,
    rowHeightsPx: List<Float>,
    scrollTargetPx: Float,
    topSpacerPx: Float,
): LongArray {
    val delays = LongArray(rowCount)
    if (rowCount <= 0) return delays

    var delayMs = 0f
    var baseDelayMs = 50f
    val limit = minOf(rowCount, rowTopsPx.size, rowHeightsPx.size)
    for (rowIndex in 0 until rowCount) {
        delays[rowIndex] = delayMs.roundToLong()
        if (rowIndex >= limit) continue
        val bottomOnScreen =
            topSpacerPx + rowTopsPx[rowIndex] + rowHeightsPx[rowIndex] - scrollTargetPx
        if (bottomOnScreen >= 0f) {
            delayMs += baseDelayMs
            if (rowIndex >= activeRowIndex) baseDelayMs /= 1.05f
        }
    }
    return delays
}

// 逐行弹簧须保留速度并按延迟入队
// agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#逐行位置弹簧与入场动效
/**
 * 单行歌词位置弹簧，规则移植自 AMLL 的 `Spring`。
 *
 * 与 Compose `Animatable` 的关键差异：目标更新时保留当前速度按新目标重建解，
 * 带延迟的目标先入队、延迟到期才切换，期间的旧目标运动不被打断。
 * 换行抖动因此不会把正在缓动的行截停成从零加速。
 */
internal class LyricSpring(
    initialPosition: Float,
    initialSpec: LyricSpringSpec,
) {
    var position: Float = initialPosition
        private set
    var velocity: Float = 0f
        private set

    private var targetPosition: Float = initialPosition
    private var spec: LyricSpringSpec = initialSpec
    private var solverTimeSec: Float = 0f
    private var solverFrom: Float = initialPosition
    private var solverVelocity: Float = 0f
    private var queuedTarget: Float? = null
    private var queuedDelaySec: Float = 0f
    private var clampAtTarget: Boolean = false
    private var maxVelocity: Float = Float.POSITIVE_INFINITY

    // 解析解系数只在目标、初始状态或弹簧规格变化时重算；
    // 播放推进时弹簧只累加时间，逐帧重复开方与求指数没有意义。
    private var solverMode: Int = MODE_CRITICAL
    private var solverOmega: Float = 0f
    private var displacement: Float = 0f
    private var initialVelocity: Float = 0f
    private var decayRate: Float = 0f
    private var omegaD: Float = 0f
    private var coefficientA: Float = 0f
    private var coefficientB: Float = 0f
    private var velocityCoefficientA: Float = 0f
    private var velocityCoefficientB: Float = 0f
    private var rate1: Float = 0f
    private var rate2: Float = 0f

    init {
        resetSolver()
    }

    /** 直接落到指定位置，同时清空目标、速度与延迟队列。 */
    fun snapTo(newPosition: Float) {
        position = newPosition
        velocity = 0f
        targetPosition = newPosition
        queuedTarget = null
        queuedDelaySec = 0f
        clampAtTarget = false
        maxVelocity = Float.POSITIVE_INFINITY
        resetSolver()
    }

    /** 换弹簧参数时保留当前位置与速度重建解，并丢弃尚未到期的旧目标。 */
    fun updateParams(newSpec: LyricSpringSpec) {
        if (newSpec.stiffness == spec.stiffness && newSpec.dampingRatio == spec.dampingRatio) return
        spec = newSpec
        queuedTarget = null
        queuedDelaySec = 0f
        resetSolver()
    }

    /**
     * 设置新目标；[delayMs] 大于 0 时先入队，到期后接替旧目标。
     *
     * [clampAtTarget] 为真时不允许越过目标；[maxVelocity] 限制最大滚动速度（px/s）。
     * 大跳转带速度时欠阻尼弹簧会冲过目标并越出几千像素，速度限位配合临界阻尼让长距离滚动
     * 先匀速后指数减速，既不冲过头也不瞬停。目标与当前目标一致时仍会收紧现有速度。
     */
    fun setTargetPosition(
        targetPosition: Float,
        delayMs: Long = 0L,
        clampAtTarget: Boolean = false,
        maxVelocity: Float = Float.POSITIVE_INFINITY,
    ) {
        this.clampAtTarget = clampAtTarget
        this.maxVelocity = maxVelocity
        if (queuedTarget == null && abs(this.targetPosition - targetPosition) < 0.001f) {
            limitVelocity(targetPosition)
            // 限速修改了速度时同时重建解析解，否则下一帧仍按旧初速推进。
            resetSolver()
            return
        }
        if (delayMs > 0L) {
            queuedTarget = targetPosition
            queuedDelaySec = delayMs / 1000f
            return
        }
        queuedTarget = null
        queuedDelaySec = 0f
        this.targetPosition = targetPosition
        limitVelocity(targetPosition)
        resetSolver()
    }

    /** 把现有速度压到当前距离与速度限位允许的上限内，不改变位置。 */
    private fun limitVelocity(target: Float) {
        if (abs(velocity) < 0.001f) return
        val remaining = abs(target - position)
        var limit = maxVelocity
        if (clampAtTarget) {
            limit = minOf(limit, sqrt(spec.stiffness) * remaining)
        }
        if (abs(velocity) > limit) {
            velocity = if (velocity > 0f) limit else -limit
        }
    }

    /** 推进一帧；单帧步长由调用方钳制。 */
    fun update(deltaSec: Float) {
        if (deltaSec <= 0f) return

        // 已停在旧目标、只在等延迟到期的行不重复求解析解，只推进队列倒计时。
        if (queuedTarget != null && isRestingAtTarget()) {
            advanceQueuedTarget(deltaSec)
            if (arrived()) {
                position = targetPosition
                velocity = 0f
                resetSolver()
            }
            return
        }

        solverTimeSec += deltaSec
        var nextPosition = solverFrom
        var nextVelocity = solverVelocity
        val timeSec = solverTimeSec
        if (timeSec > 0f) {
            if (displacement == 0f && initialVelocity == 0f) {
                nextPosition = targetPosition
                nextVelocity = 0f
            } else {
                when (solverMode) {
                    MODE_UNDERDAMPED -> {
                        val decay = exp(decayRate * timeSec)
                        val angle = omegaD * timeSec
                        val cosValue = cos(angle)
                        val sinValue = sin(angle)
                        nextPosition = targetPosition +
                            decay * (coefficientA * cosValue + coefficientB * sinValue)
                        nextVelocity = decay *
                            (velocityCoefficientA * cosValue - velocityCoefficientB * sinValue)
                    }

                    MODE_CRITICAL -> {
                        val decay = exp(decayRate * timeSec)
                        nextPosition = targetPosition +
                            decay * (coefficientA + coefficientB * timeSec)
                        nextVelocity = decay *
                            (velocityCoefficientA + velocityCoefficientB * timeSec)
                    }

                    else -> {
                        val exp1 = exp(rate1 * timeSec)
                        val exp2 = exp(rate2 * timeSec)
                        nextPosition = targetPosition + coefficientA * exp1 + coefficientB * exp2
                        nextVelocity = coefficientA * rate1 * exp1 + coefficientB * rate2 * exp2
                    }
                }
            }
        }

        val from = position
        val speedLimit = if (clampAtTarget) {
            minOf(maxVelocity, solverOmega * abs(targetPosition - from))
        } else {
            maxVelocity
        }
        val stepLimit = speedLimit * deltaSec
        when {
            abs(nextPosition - from) > stepLimit -> {
                val direction = if (nextPosition > from) 1f else -1f
                val step = stepLimit.coerceAtLeast(0f)
                position = applyStepLimit(from, direction, step)
                velocity = direction * speedLimit
                resetSolver()
            }
            clampAtTarget && (from - targetPosition) * (nextPosition - targetPosition) < 0f -> {
                position = targetPosition
                velocity = 0f
                resetSolver()
            }
            else -> {
                position = nextPosition
                velocity = nextVelocity
            }
        }

        if (queuedTarget != null) advanceQueuedTarget(deltaSec)

        if (arrived()) {
            position = targetPosition
            velocity = 0f
            resetSolver()
        }
    }

    /** 当前位置与速度是否都已在目标上且静止；用于跳过延迟等待期的重复求值。 */
    private fun isRestingAtTarget(): Boolean =
        abs(targetPosition - position) < 0.001f &&
            abs(velocity) < 0.001f &&
            displacement == 0f &&
            initialVelocity == 0f

    /** 推进排队目标的延迟；到期后切换目标并重建解析解。 */
    private fun advanceQueuedTarget(deltaSec: Float) {
        val queued = queuedTarget ?: return
        queuedDelaySec -= deltaSec
        if (queuedDelaySec > 0f) return
        queuedTarget = null
        queuedDelaySec = 0f
        targetPosition = queued
        resetSolver()
    }

    private fun applyStepLimit(from: Float, direction: Float, step: Float): Float {
        val candidate = from + direction * step
        if (!clampAtTarget) return candidate
        val remaining = (targetPosition - from) * direction
        return if (remaining <= step) targetPosition else candidate
    }

    /** 是否已停在目标且没有任何排队目标。 */
    fun arrived(): Boolean =
        queuedTarget == null &&
            abs(targetPosition - position) < 0.01f &&
            abs(velocity) < 0.01f

    private fun resetSolver() {
        solverTimeSec = 0f
        solverFrom = position
        solverVelocity = velocity
        displacement = solverFrom - targetPosition
        initialVelocity = solverVelocity
        val omega = sqrt(spec.stiffness.coerceAtLeast(0.0001f))
        solverOmega = omega
        if (displacement == 0f && initialVelocity == 0f) {
            solverMode = MODE_CRITICAL
            decayRate = -omega
            coefficientA = 0f
            coefficientB = 0f
            velocityCoefficientA = 0f
            velocityCoefficientB = 0f
            return
        }

        val zeta = spec.dampingRatio
        when {
            zeta < 1f - 1e-4f -> {
                solverMode = MODE_UNDERDAMPED
                val omegaDamping = omega * sqrt(1f - zeta * zeta)
                omegaD = omegaDamping
                decayRate = -zeta * omega
                coefficientA = displacement
                coefficientB = (initialVelocity + zeta * omega * displacement) / omegaDamping
                velocityCoefficientA = initialVelocity
                velocityCoefficientB =
                    (zeta * omega * initialVelocity + omega * omega * displacement) /
                        omegaDamping
            }

            zeta <= 1f + 1e-4f -> {
                solverMode = MODE_CRITICAL
                decayRate = -omega
                coefficientA = displacement
                val combined = initialVelocity + omega * displacement
                coefficientB = combined
                velocityCoefficientA = initialVelocity
                velocityCoefficientB = -omega * combined
            }

            else -> {
                solverMode = MODE_OVERDAMPED
                val spread = omega * sqrt(zeta * zeta - 1f)
                rate1 = -zeta * omega + spread
                rate2 = -zeta * omega - spread
                coefficientA = (initialVelocity - rate2 * displacement) / (rate1 - rate2)
                coefficientB = displacement - coefficientA
            }
        }
    }

    private companion object {
        const val MODE_UNDERDAMPED = 0
        const val MODE_CRITICAL = 1
        const val MODE_OVERDAMPED = 2
    }
}

/** 单位质量弹簧的位移解；阻尼比小于 1 走欠阻尼，等于 1 走临界阻尼，大于 1 走过阻尼。 */
internal fun solveSpring(
    from: Float,
    velocity: Float,
    to: Float,
    spec: LyricSpringSpec,
    timeSec: Float,
): Float {
    val displacement = from - to
    if (timeSec <= 0f) return from
    if (displacement == 0f && velocity == 0f) return to
    val omega0 = sqrt(spec.stiffness.coerceAtLeast(0.0001f))
    val zeta = spec.dampingRatio
    return when {
        zeta < 1f - 1e-4f -> {
            val decay = exp(-zeta * omega0 * timeSec)
            val omegaD = omega0 * sqrt(1f - zeta * zeta)
            val cosPart = displacement * cos(omegaD * timeSec)
            val sinPart = (velocity + zeta * omega0 * displacement) / omegaD *
                sin(omegaD * timeSec)
            to + decay * (cosPart + sinPart)
        }

        zeta <= 1f + 1e-4f -> {
            val decay = exp(-omega0 * timeSec)
            to + decay * (displacement + (velocity + omega0 * displacement) * timeSec)
        }

        else -> {
            val spread = omega0 * sqrt(zeta * zeta - 1f)
            val r1 = -zeta * omega0 + spread
            val r2 = -zeta * omega0 - spread
            val c1 = (velocity - r2 * displacement) / (r1 - r2)
            val c2 = displacement - c1
            to + c1 * exp(r1 * timeSec) + c2 * exp(r2 * timeSec)
        }
    }
}

/** 上述位移解的导数，即瞬时速度。 */
internal fun solveSpringVelocity(
    from: Float,
    velocity: Float,
    to: Float,
    spec: LyricSpringSpec,
    timeSec: Float,
): Float {
    val displacement = from - to
    if (timeSec <= 0f) return velocity
    if (displacement == 0f && velocity == 0f) return 0f
    val omega0 = sqrt(spec.stiffness.coerceAtLeast(0.0001f))
    val zeta = spec.dampingRatio
    return when {
        zeta < 1f - 1e-4f -> {
            val decay = exp(-zeta * omega0 * timeSec)
            val omegaD = omega0 * sqrt(1f - zeta * zeta)
            val cosPart = velocity * cos(omegaD * timeSec)
            val sinPart = (zeta * omega0 * velocity + omega0 * omega0 * displacement) / omegaD *
                sin(omegaD * timeSec)
            decay * (cosPart - sinPart)
        }

        zeta <= 1f + 1e-4f -> {
            val decay = exp(-omega0 * timeSec)
            val coefficient = velocity + omega0 * displacement
            decay * (velocity - omega0 * coefficient * timeSec)
        }

        else -> {
            val spread = omega0 * sqrt(zeta * zeta - 1f)
            val r1 = -zeta * omega0 + spread
            val r2 = -zeta * omega0 - spread
            val c1 = (velocity - r2 * displacement) / (r1 - r2)
            val c2 = displacement - c1
            c1 * r1 * exp(r1 * timeSec) + c2 * r2 * exp(r2 * timeSec)
        }
    }
}
