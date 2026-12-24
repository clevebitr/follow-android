package dev.follow.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import dev.follow.music.ui.desktop.LocalDesktopLayout

/** 悬停底色的不透明度。 */
private const val HoverHighlightAlpha = 0.08f

/** 按下时相对悬停底加深的倍数，对应 M3 状态层的 0.10 不透明度。 */
private const val PressedHighlightFactor = 1.25f

/** 悬停底色淡入淡出的时长。 */
private const val HoverHighlightFadeMs = 140

/**
 * 带圆角悬停底的点击修饰符。
 *
 * Material 涟漪的悬停层按节点矩形绘制，没有跟随组件形状裁切；桌面端改为在内容后方
 * 按 [shape] 画一层圆角底，悬停、焦点与按下共用同一层，按压反馈不受裁切影响。
 * 封面等不透明子内容会挡住底层底色时，传 [overlay] 改画在内容上方。
 * Android 端没有指针悬停，保留默认涟漪。
 */
@Composable
fun Modifier.roundedHoverClickable(
    shape: Shape,
    enabled: Boolean = true,
    role: Role? = null,
    onClickLabel: String? = null,
    overlay: Boolean = false,
    onClick: () -> Unit,
): Modifier {
    if (!LocalDesktopLayout.current) {
        return this.clickable(
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
    }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val progress by animateFloatAsState(
        targetValue = when {
            !enabled -> 0f
            pressed -> PressedHighlightFactor
            // clickable 不再提供默认 indication，焦点反馈由这层底色承担。
            hovered || focused -> 1f
            else -> 0f
        },
        animationSpec = tween(durationMillis = HoverHighlightFadeMs),
        label = "rounded-hover",
    )
    val highlight = MaterialTheme.colorScheme.onSurface
    val highlightModifier = if (overlay) {
        Modifier.drawWithContent {
            drawContent()
            drawRoundedHighlight(shape, highlight, progress)
        }
    } else {
        Modifier.drawBehind {
            drawRoundedHighlight(shape, highlight, progress)
        }
    }
    return this
        .then(highlightModifier)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
}

private fun DrawScope.drawRoundedHighlight(shape: Shape, color: Color, progress: Float) {
    if (progress <= 0f) return
    drawOutline(
        outline = shape.createOutline(size, layoutDirection, this),
        color = color,
        alpha = progress * HoverHighlightAlpha,
    )
}
