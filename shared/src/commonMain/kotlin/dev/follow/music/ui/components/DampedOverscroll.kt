package dev.follow.music.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

/**
 * 带阻尼的两端越界回弹效果。
 *
 * 滚动容器越过首尾界限时，把剩余位移换算成逐渐衰减的位移量写入 [offsetY]，
 * 调用方据此平移内容；松手后用弹簧回落到原位，不把越界位移继续交给滚动容器。
 */
internal class DampedOverscrollEffect(
    private val maxOffsetPx: Float,
) : OverscrollEffect {

    private var rawPull = 0f

    var offsetY by mutableFloatStateOf(0f)
        private set

    override val isInProgress: Boolean
        get() = rawPull != 0f || offsetY != 0f

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        if (delta.y == 0f) return performScroll(delta)
        // 已有越界位移时先用反向拖动收回，收回后剩余的位移再交还滚动容器。
        if (rawPull != 0f) {
            val next = rawPull + delta.y
            val crossedZero = (rawPull > 0f && next <= 0f) || (rawPull < 0f && next >= 0f)
            if (!crossedZero) {
                rawPull = next
                offsetY = resistance(next)
                return Offset(0f, delta.y)
            }
            val consumedByBounce = -rawPull
            rawPull = 0f
            offsetY = 0f
            val consumed = performScroll(Offset(delta.x, delta.y - consumedByBounce))
            return Offset(consumed.x, consumedByBounce + consumed.y)
        }
        val consumed = performScroll(delta)
        val remainingY = delta.y - consumed.y
        if (abs(remainingY) < 0.5f) return consumed
        rawPull += remainingY
        offsetY = resistance(rawPull)
        return Offset(consumed.x, consumed.y + remainingY)
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        if (rawPull == 0f && offsetY == 0f) {
            performFling(velocity)
            return
        }
        animate(
            initialValue = rawPull,
            targetValue = 0f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        ) { value, _ ->
            rawPull = value
            offsetY = resistance(value)
        }
        rawPull = 0f
        offsetY = 0f
    }

    /** 越界位移按双曲线阻力收敛，越拉越沉，终点不超过 [maxOffsetPx]。 */
    private fun resistance(raw: Float): Float =
        maxOffsetPx * (raw / (abs(raw) + maxOffsetPx * 1.25f))

    companion object {
        /** 静止容器的越界动画提供空效果，避免与父级分页同时回弹。 */
        val None: OverscrollEffect = object : OverscrollEffect {
            override val isInProgress: Boolean = false

            override fun applyToScroll(
                delta: Offset,
                source: NestedScrollSource,
                performScroll: (Offset) -> Offset,
            ): Offset = performScroll(delta)

            override suspend fun applyToFling(
                velocity: Velocity,
                performFling: suspend (Velocity) -> Velocity,
            ) {
                performFling(velocity)
            }
        }
    }
}
