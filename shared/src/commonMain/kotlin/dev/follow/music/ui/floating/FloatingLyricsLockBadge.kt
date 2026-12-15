package dev.follow.music.ui.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 锁图标的几何与时长。
 *
 * 绘制与点击热区共用这一份：图标的点击判定在窗口手势里（浮层没有可点控件），
 * 两边各写一套尺寸必然对不上，按不准就等于点不到。
 */
object FloatingLyricsLockMetrics {

    /**
     * 图标直径与歌词字号的比例。
     *
     * 26sp 时约 34dp：迷你播放条那枚胶囊是 68dp、里面封面 46dp，
     * 按同样的比例挂一颗小锁，浮层看起来才是「胶囊旁边的一个点」。
     */
    private const val SizeToTextRatio = 1.3f

    /** 图标与歌词块之间的间隙。 */
    val Gap = 8.dp

    /** 点击热区在图标外扩的余量：图标再大也要留一圈，手要按得准。 */
    val TouchMargin = 10.dp

    /** 点一下浮层后图标停留的时间。 */
    const val VisibleMs = 3_000L

    /** 锁定后图标继续显示「已锁」的时间，随后随点击穿透一起消失。 */
    const val LockedMs = 1_200L

    /** 图标直径，跟着字号走：调大字号时小锁不至于显得是个小点。 */
    fun sizeFor(textSizeSp: Float): Dp = (textSizeSp * SizeToTextRatio).dp

    /** 歌词块右侧为小锁留出的固定宽度：出现与消失都不改变浮层宽度。 */
    fun gutterFor(textSizeSp: Float): Dp = sizeFor(textSizeSp) + Gap
}

/** 锁图标此刻的展示意图：隐藏、被点出来、刚锁定。 */
enum class FloatingLyricsLockHint { Hidden, Touched, Locked }

/**
 * 浮层右侧的小锁。
 *
 * 平时不出现：点一下浮层才浮出来，锁定时先用强调色亮一下再消失。
 * 它挂在歌词块右侧、竖直居中，像感叹号的那个点，而不是压在歌词上。
 * 颜色取自主题而不是歌词样式：它是浮层自己的控件，不该跟着文字色一起变。
 */
@Composable
fun FloatingLyricsLockBadge(
    hint: FloatingLyricsLockHint,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val locked = hint == FloatingLyricsLockHint.Locked
    val glyph = if (locked) MaterialTheme.colorScheme.primary else Color.White
    val scrim = Color.Black.copy(alpha = if (locked) 0.72f else 0.5f)

    Box(
        modifier = modifier
            .size(size)
            .background(scrim, CircleShape)
            .padding(size * 0.2f),
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = glyph.copy(alpha = if (locked) 1f else 0.86f),
            modifier = Modifier.fillMaxSize(),
        )
    }
}
