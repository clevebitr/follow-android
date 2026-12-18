package dev.follow.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.lyrics.LyricStyle
import dev.follow.music.ui.lyrics.rememberLyricFontFamily
import dev.follow.music.ui.theme.FollowRadius
import androidx.compose.ui.unit.IntSize
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.ContentTransform

/** 歌词句间切换：时间前进时旧句向上滑出、新句从下方滑入，后退时方向相反。 */
private fun lyricSwapTransition(forward: Boolean): ContentTransform {
    val enter = slideInVertically(animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) {
        height -> if (forward) height / 2 else -height / 2
    } + fadeIn(tween(160))
    val exit = slideOutVertically(animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) {
        height -> if (forward) -height / 2 else height / 2
    } + fadeOut(tween(120))
    return enter togetherWith exit
}

/** 与换句滑入滑出使用同一动画参数的尺寸过渡，两处歌词换句共用。 */
private fun lyricSwapSizeTransform(): SizeTransform {
    val size = spring<IntSize>(dampingRatio = 0.9f, stiffness = 420f)
    return SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> size })
}

/** 长按调整进度时气泡中的一句歌词。 */
internal data class ScrubLyricLine(
    val index: Int,
    val text: String,
    val translation: String?,
    val active: Boolean,
    val past: Boolean,
)

/** 气泡显示的三句歌词窗口，当前句居中，前后各一句作为上下文。 */
internal data class ScrubLyricWindow(
    val currentIndex: Int,
    val lines: List<ScrubLyricLine>,
)

/**
 * 长按调整进度时的提示气泡。
 *
 * 布局与胶囊同宽并在两侧内缩 12dp。歌词沿用歌词页的排版与层次：
 * 当前句加粗并使用主色，前后句按距离降低透明度、缩小并轻微模糊，长句自动折行。
 * 换句按时间方向滑入滑出，气泡高度使用弹簧过渡，底部固定在胶囊上方。
 */
@Composable
internal fun ScrubBubble(
    window: ScrubLyricWindow,
    timeText: String,
    canceled: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
            alpha = if (canceled) 0.62f else 0.96f,
        ),
        border = BorderStroke(
            1.dp,
            if (canceled) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            },
        ),
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (window.lines.isEmpty()) {
                Text(
                    text = "暂无歌词",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                AnimatedContent(
                    targetState = window,
                    transitionSpec = {
                        lyricSwapTransition(targetState.currentIndex >= initialState.currentIndex)
                            .using(lyricSwapSizeTransform())
                    },
                    label = "scrub-lyric",
                    modifier = Modifier.graphicsLayer {
                        alpha = if (canceled) 0.5f else 1f
                    },
                ) { target ->
                    ScrubLyricColumn(lines = target.lines)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                )
                if (canceled) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "松开取消",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/** 气泡中的歌词窗口，字体、字重、译文与明暗层次均取自 [LyricStyle]。 */
@Composable
private fun ScrubLyricColumn(lines: List<ScrubLyricLine>) {
    val fontFamily = rememberLyricFontFamily()
    val style = remember(fontFamily) { LyricStyle.Default.copy(fontFamily = fontFamily) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ScrubLyricGap),
    ) {
        lines.forEach { line ->
            val alpha = when {
                line.active -> 1f
                line.past -> style.pastAlpha
                else -> style.futureAlpha
            }
            val blur = if (line.active) 0.dp else style.inactiveBlur
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        this.alpha = alpha
                        val scale = if (line.active) 1f else style.inactiveScale
                        scaleX = scale
                        scaleY = scale
                        translationY = if (line.active) -2.dp.toPx() else 0f
                    }
                    .then(if (blur > 0.dp) Modifier.blur(blur) else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = line.text,
                    style = TextStyle(
                        fontFamily = style.fontFamily,
                        fontSize = style.fontSize,
                        lineHeight = style.lineHeight,
                        fontWeight = if (line.active) style.activeWeight else style.inactiveWeight,
                    ),
                    color = if (line.active) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                line.translation?.let { translation ->
                    Spacer(Modifier.height(style.translationGap))
                    Text(
                        text = translation,
                        style = TextStyle(
                            fontFamily = style.fontFamily,
                            fontSize = style.translationFontSize,
                            lineHeight = style.translationLineHeight,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 长按调整进度时上滑取消的阈值。 */
internal val ScrubCancelThreshold: Dp = 48.dp

/** 进度气泡与胶囊之间的间距。 */
internal val ScrubBubbleGap: Dp = 10.dp

/** 气泡中相邻歌词之间的距离，比歌词页略小，避免气泡过高。 */
internal val ScrubLyricGap: Dp = 10.dp
