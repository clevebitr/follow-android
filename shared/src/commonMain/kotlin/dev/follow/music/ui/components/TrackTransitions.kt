package dev.follow.music.ui.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import dev.follow.music.ui.theme.FollowMotion

/** 切歌时封面过渡：淡入并轻微放大，胶囊与播放页共用同一节奏。 */
internal fun trackCoverTransition(): ContentTransform {
    val enter = fadeIn(
        animationSpec = tween(durationMillis = 280, delayMillis = 40, easing = FastOutSlowInEasing),
    ) + scaleIn(
        initialScale = 0.94f,
        animationSpec = spring(
            dampingRatio = FollowMotion.DEFAULT_SPATIAL_DAMPING,
            stiffness = FollowMotion.DEFAULT_SPATIAL_STIFFNESS,
        ),
    )
    val exit = fadeOut(
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
    )
    return enter togetherWith exit
}

/** 切歌时曲名与艺人文字的淡入淡出过渡，胶囊与播放页共用同一节奏。 */
internal fun trackTextTransition(): ContentTransform {
    val enter = fadeIn(
        animationSpec = tween(durationMillis = 240, delayMillis = 60, easing = FastOutSlowInEasing),
    )
    val exit = fadeOut(
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
    )
    return enter togetherWith exit
}
