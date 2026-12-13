package dev.follow.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/** 迷你播放条顶部的细进度线，进度变化只重画自身。 */
@Composable
fun ProgressLine(
    durationMs: Long,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = Color.Transparent,
    thickness: Dp = 2.dp,
) {
    val fraction = rememberPlaybackFraction(durationMs)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(thickness),
    ) {
        if (trackColor != Color.Transparent) {
            drawRect(color = trackColor, size = Size(size.width, size.height))
        }
        val width = size.width * fraction
        if (width > 0f) {
            drawRect(color = color, size = Size(width, size.height))
        }
    }
}

/**
 * 位置文本。
 *
 * 只在整秒边界刷新，并强制等宽数字：否则「1:09 → 1:10」会让整行时间左右抖动，
 * 与秒表一样的跳动感比数字本身跳动更显眼。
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
