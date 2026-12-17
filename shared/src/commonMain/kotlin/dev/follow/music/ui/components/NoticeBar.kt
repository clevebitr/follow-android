package dev.follow.music.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.CapsuleShape

// 应用内提示只用胶囊条，不引入 M3 Snackbar
// agents see: .agents/memories/codes/ui-App.md#应用内提示只用胶囊条
/**
 * 应用内的一次性提示。
 *
 * 外形与迷你播放条、导航栏一致，由圆点和一行文案组成，显示在底部控件上方。
 * [message] 为空时不显示，不提供操作按钮，不影响系统通知栏。
 */
@Composable
fun NoticeBar(
    message: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = slideInVertically(animationSpec = tween(180)) { height -> height / 2 } + fadeIn(tween(140)),
        exit = slideOutVertically(animationSpec = tween(140)) { height -> height / 2 } + fadeOut(tween(120)),
        modifier = modifier,
    ) {
        Surface(
            shape = CapsuleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 3.dp,
            modifier = Modifier
                // 限宽必须在 fillMaxWidth 之前，否则提示条会被拉伸到整屏宽度。
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(color = MaterialTheme.colorScheme.primary, shape = CircleShape),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
