package dev.follow.music.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import dev.follow.music.player.Playback
import kotlinx.coroutines.delay

/**
 * 播放进度的读取入口。
 *
 * 进度每秒变多次，只有真正需要画进度的组件才订阅它：
 * 订阅点越靠下，重组的范围越小，顶层界面不会因为一个数字整棵树重画。
 */
@Composable
fun rememberPlaybackFraction(durationMs: Long): Float {
    val progress by Playback.controller.progress.collectAsState()
    if (durationMs <= 0L) return 0f
    return (progress.positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/** 胶囊进度底色的不透明度；迷你胶囊与落地显影共用同一档。 */
internal const val CapsuleProgressFillAlpha = 0.26f

/**
 * 胶囊进度底色：把播放进度直接画成整个控件的背景，填充到当前播放位置。
 *
 * 两个约束：
 *  1. 进度只读在绘制阶段，八分之一秒一次的进度变化只重画，不重组、不重排；
 *  2. 颜色要压暗（外面传进来时就带透明），控件与封面画在它之上，仍是主角。
 *
 * 形状由调用方用 `Modifier.clip(...)` 给出，这里只负责填一块矩形。
 * @param reveal 入场擦除的可见比例，按宽度自左向右揭开；默认整块可见。
 */
@Composable
fun CapsuleProgressBackground(
    durationMs: Long,
    color: Color,
    modifier: Modifier = Modifier,
    /** 长按调整时的预览进度；非空时盖过实时进度，不随播放推进。 */
    scrubFraction: Float? = null,
    /** 取消态下把预览色压淡，提示松手不会生效。 */
    scrubDimmed: Boolean = false,
    reveal: () -> Float = { 1f },
) {
    val visible = LocalTabContentVisible.current
    val fraction = produceState(initialValue = 0f, key1 = durationMs, key2 = visible) {
        // 重新可见时先对齐当前播放位置，避免沿用隐藏前的旧值闪一帧。
        value = fractionOf(Playback.controller.progress.value.positionMs, durationMs)
        if (!visible) {
            // 分区被播放页盖住或不在当前页时不订阅进度，避免圆角拖动层持续重绘。
            return@produceState
        }
        Playback.controller.progress.collect { progress ->
            value = fractionOf(progress.positionMs, durationMs)
        }
    }

    Spacer(
        modifier = modifier.drawBehind {
            val shown = reveal().coerceIn(0f, 1f)
            if (shown <= 0f) return@drawBehind
            val width = size.width * (scrubFraction ?: fraction.value)
            if (width <= 0f) return@drawBehind
            val fill = if (scrubFraction != null && scrubDimmed) {
                color.copy(alpha = color.alpha * 0.35f)
            } else {
                color
            }
            clipRect(right = size.width * shown) {
                drawRect(color = fill, size = Size(width, size.height))
            }
        },
    )
}

/**
 * 位置文本。
 *
 * 只在整秒边界刷新，并强制等宽数字：否则「1:09 → 1:10」会把整行时间推动，
 * 这种位移比数字自身的更改进更显眼。
 */
@Composable
fun PositionText(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    style: TextStyle = MaterialTheme.typography.labelSmall,
    textAlign: TextAlign? = null,
) {
    val position by produceState(0L) {
        while (true) {
            value = Playback.controller.progress.value.positionMs
            delay(POSITION_LABEL_INTERVAL_MS - (value % POSITION_LABEL_INTERVAL_MS))
        }
    }

    Text(
        text = formatDuration(position),
        style = style.copy(fontFeatureSettings = style.fontFeatureSettings ?: "tnum"),
        color = color,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** 播放页的进度条。拖动期间以本地值为准，松手后才写回播放器。 */
@Composable
fun PlaybackSlider(
    durationMs: Long,
    scrubbing: Boolean,
    scrubFraction: Float,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    thumbColor: Color = MaterialTheme.colorScheme.primary,
) {
    val liveFraction = rememberPlaybackFraction(durationMs)
    val value = if (scrubbing) scrubFraction else liveFraction

    Slider(
        value = value,
        onValueChange = onScrub,
        onValueChangeFinished = onScrubFinished,
        enabled = durationMs > 0L,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = thumbColor,
            activeTrackColor = activeColor,
            inactiveTrackColor = inactiveColor,
        ),
    )
}

private const val POSITION_LABEL_INTERVAL_MS = 1_000L

private fun fractionOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
