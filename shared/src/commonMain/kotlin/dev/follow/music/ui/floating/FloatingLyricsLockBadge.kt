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
 * 锁图标的尺寸与显示时长。
 *
 * 绘制与点击热区共用这份定义；点击判定由窗口手势负责（浮层上没有可点击控件），
 * 两边分别定义尺寸会导致点击区域对不上。
 */
object FloatingLyricsLockMetrics {

    /**
     * 图标直径与歌词字号的比例。
     *
     * 26sp 时约为 34dp，与迷你播放条胶囊（68dp）和其中封面（46dp）的比例接近。
     */
    private const val SizeToTextRatio = 1.3f

    /** 图标与歌词块之间的间隙。 */
    val Gap = 8.dp

    /** 点击热区在图标外扩的余量，保证不同尺寸下都留有足够的点击范围。 */
    val TouchMargin = 10.dp

    /** 点一下浮层后图标停留的时间。 */
    const val VisibleMs = 3_000L

    /** 锁定后图标继续显示已锁状态的时间，之后隐藏并恢复点击穿透。 */
    const val LockedMs = 1_200L

    /** 图标直径随字号变化，避免字号调大后图标显得过小。 */
    fun sizeFor(textSizeSp: Float): Dp = (textSizeSp * SizeToTextRatio).dp

    /** 歌词块右侧为小锁留出的固定宽度：出现与消失都不改变浮层宽度。 */
    fun gutterFor(textSizeSp: Float): Dp = sizeFor(textSizeSp) + Gap
}

/** 锁图标的显示状态：隐藏、被点击后显示、刚锁定。 */
enum class FloatingLyricsLockHint { Hidden, Touched, Locked }

/**
 * 浮层右侧的锁图标。
 *
 * 默认隐藏，点击浮层后显示，锁定时先以强调色显示再消失。
 * 它位于歌词块右侧并垂直居中，不覆盖歌词。
 * 颜色取自主题而不是歌词样式，因为它属于浮层控件，不应随文字颜色变化。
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
