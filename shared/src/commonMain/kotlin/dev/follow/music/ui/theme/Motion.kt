package dev.follow.music.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

/**
 * Material 3 Expressive 的弹簧参数。
 *
 * spatial 用于位移与尺寸变化，阻尼小于 1，允许回弹；effects 用于颜色与透明度变化，
 * 阻尼固定为 1.0，不产生回弹。数值取自 Material 3 Expressive motion tokens，不随屏幕尺寸调整。
 */
object FollowMotion {
    /** 默认空间弹簧：阻尼 0.8、刚度 380。 */
    const val DEFAULT_SPATIAL_DAMPING = 0.8f
    const val DEFAULT_SPATIAL_STIFFNESS = 380f

    /** 快速空间弹簧：阻尼 0.6、刚度 800，用于点击后的即时反馈。 */
    const val FAST_SPATIAL_DAMPING = 0.6f
    const val FAST_SPATIAL_STIFFNESS = 800f

    /** 慢速空间弹簧：阻尼 0.8、刚度 200，用于大面积的页面切换。 */
    const val SLOW_SPATIAL_DAMPING = 0.8f
    const val SLOW_SPATIAL_STIFFNESS = 200f

    /** 效果弹簧的刚度取值：默认 1600、快速 3800、慢速 800；阻尼均为 1.0。 */
    const val DEFAULT_EFFECTS_STIFFNESS = 1600f
    const val FAST_EFFECTS_STIFFNESS = 3800f
    const val SLOW_EFFECTS_STIFFNESS = 800f

    val defaultSpatial: FiniteAnimationSpec<Float> = spring(
        dampingRatio = DEFAULT_SPATIAL_DAMPING,
        stiffness = DEFAULT_SPATIAL_STIFFNESS,
    )

    val fastSpatial: FiniteAnimationSpec<Float> = spring(
        dampingRatio = FAST_SPATIAL_DAMPING,
        stiffness = FAST_SPATIAL_STIFFNESS,
    )

    val slowSpatial: FiniteAnimationSpec<Float> = spring(
        dampingRatio = SLOW_SPATIAL_DAMPING,
        stiffness = SLOW_SPATIAL_STIFFNESS,
    )

    val defaultEffects: FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = DEFAULT_EFFECTS_STIFFNESS,
    )

    val slowEffects: FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = SLOW_EFFECTS_STIFFNESS,
    )
}

/** 位移使用的弹簧，供页面切换与磁贴平移复用。 */
val OffsetSpringSpec: FiniteAnimationSpec<Offset> = spring(
    dampingRatio = FollowMotion.DEFAULT_SPATIAL_DAMPING,
    stiffness = FollowMotion.DEFAULT_SPATIAL_STIFFNESS,
)

/** 尺寸使用的弹簧，供封面与磁贴的展开收起复用。 */
val SizeSpringSpec: FiniteAnimationSpec<IntSize> = spring(
    dampingRatio = FollowMotion.DEFAULT_SPATIAL_DAMPING,
    stiffness = FollowMotion.DEFAULT_SPATIAL_STIFFNESS,
)

/** Material 3 的 emphasized 缓动曲线，用于弹簧无法表达的一次性过渡。 */
val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
