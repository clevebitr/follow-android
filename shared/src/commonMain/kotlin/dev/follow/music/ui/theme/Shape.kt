package dev.follow.music.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * M3 Expressive 圆角标度共十档：0 / 4 / 8 / 12 / 16 / 20 / 28 / 32 / 48 / full。
 *
 * 嵌套容器不得复用外层的圆角值，内圆角须等于外圆角减去内边距，否则转角处会显得失衡。
 */
object FollowRadius {
    val none = 0.dp
    val extraSmall = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val largeIncreased = 20.dp
    val extraLarge = 28.dp
    val extraLargeIncreased = 32.dp
    val extraExtraLarge = 48.dp
}

val FollowShapes = Shapes(
    extraSmall = RoundedCornerShape(FollowRadius.extraSmall),
    small = RoundedCornerShape(FollowRadius.small),
    medium = RoundedCornerShape(FollowRadius.medium),
    large = RoundedCornerShape(FollowRadius.large),
    extraLarge = RoundedCornerShape(FollowRadius.extraLarge),
)

/** 全圆角容器，等价于 M3 的 corner-full 档。 */
val CapsuleShape = RoundedCornerShape(percent = 50)
