package dev.follow.music.ui.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.player.Playback
import dev.follow.music.player.RepeatMode
import dev.follow.music.ui.player.ControlPanelStardustBackground
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.components.PositionText
import dev.follow.music.ui.components.rememberPlaybackFraction
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.QueuePanel
import dev.follow.music.ui.state.openQueuePanel
import dev.follow.music.ui.theme.FollowRadius
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 桌面端底部播放条。
 *
 * 左侧是封面、曲目信息与音乐律动柱，中间是播放控制与进度条，右侧是循环模式、队列与播放面板开关。
 * 进度条使用自绘的紧凑控件，避免 Material 滑块的最小高度把进度条挤到播放条底部。
 */
@Composable
internal fun DesktopPlaybackBar(
    state: FollowAppState,
    displayPlayback: DesktopPlaybackDisplay,
    trackDisplay: DesktopTrackDisplay?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPlaying by remember(state) {
        state.playback.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsState(state.playback.value.isPlaying)
    val isBuffering by remember(state) {
        state.playback.map { it.isBuffering }.distinctUntilChanged()
    }.collectAsState(state.playback.value.isBuffering)
    val playWhenReady by remember(state) {
        state.playback.map { it.playWhenReady }.distinctUntilChanged()
    }.collectAsState(state.playback.value.playWhenReady)
    val durationMs by remember(state) {
        state.playback.map { it.durationMs }.distinctUntilChanged()
    }.collectAsState(state.playback.value.durationMs)
    val repeatMode by remember(state) {
        state.playback.map { it.repeatMode }.distinctUntilChanged()
    }.collectAsState(state.playback.value.repeatMode)

    val title = trackDisplay?.title ?: displayPlayback.title
    val artist = trackDisplay?.artist ?: displayPlayback.artist
    val coverUrl = trackDisplay?.coverUrl ?: displayPlayback.coverUrl
    val hasTrack = displayPlayback.trackId != null || trackDisplay != null

    // 底色保持不透明：只有顶部圆角外侧能看到下方内容，栏内不透明。
    val barShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    Surface(
        modifier = modifier.height(DesktopPlaybackBarHeight),
        shape = barShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (state.appearance.panelRhythmEnabled) {
                ControlPanelStardustBackground(
                    isPlaying = isPlaying,
                    intensity = state.appearance.panelRhythmStrength,
                    maskShape = barShape,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            Row(
                modifier = Modifier
                    .width(240.dp)
                    .clip(RoundedCornerShape(FollowRadius.medium))
                    .clickable(enabled = hasTrack, onClick = onToggleExpand)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    url = coverUrl,
                    modifier = Modifier.size(56.dp),
                    cornerRadius = FollowRadius.small,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "未在播放" },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(16.dp))

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = { Playback.controller.previous() }) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "上一首",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    FilledIconButton(
                        onClick = { Playback.controller.togglePlayPause() },
                        enabled = hasTrack,
                        modifier = Modifier.size(44.dp),
                    ) {
                        when {
                            isBuffering && playWhenReady -> CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            isPlaying -> Icon(Icons.Rounded.Pause, contentDescription = "暂停")
                            else -> Icon(Icons.Rounded.PlayArrow, contentDescription = "播放")
                        }
                    }
                    IconButton(onClick = { Playback.controller.next() }) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "下一首",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PositionText(
                        modifier = Modifier.width(42.dp),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    DesktopProgressBar(
                        durationMs = durationMs,
                        modifier = Modifier.weight(1f).height(24.dp),
                    )
                    Text(
                        text = formatDuration(durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(42.dp),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Row(
                modifier = Modifier.width(220.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { Playback.controller.cycleRepeatMode() }) {
                    Icon(
                        imageVector = when (repeatMode) {
                            RepeatMode.One -> Icons.Rounded.RepeatOne
                            else -> Icons.Rounded.Repeat
                        },
                        contentDescription = when (repeatMode) {
                            RepeatMode.Off -> "不循环"
                            RepeatMode.All -> "列表循环"
                            RepeatMode.One -> "单曲循环"
                        },
                        tint = if (repeatMode == RepeatMode.Off) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
                IconButton(onClick = { state.openQueuePanel(QueuePanel.Sheet) }) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = "播放队列",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onToggleExpand, enabled = hasTrack) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
                        contentDescription = if (expanded) "收起播放面板" else "展开播放面板",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            }
        }
    }
}

/**
 * 紧凑进度条：支持点击与拖动跳转。
 *
 * 轨道 4dp，滑块 12dp，总高 24dp；拖动时以本地比例预览，松手后写回播放器。
 */
@Composable
private fun DesktopProgressBar(
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    val liveFraction = rememberPlaybackFraction(durationMs)
    val fraction = if (scrubbing) scrubFraction else liveFraction
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L && size.width > 0) {
                        val target = (offset.x / size.width).coerceIn(0f, 1f)
                        Playback.controller.seekTo((durationMs * target).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectDragGestures(
                    onDragStart = { offset ->
                        if (durationMs > 0L && size.width > 0) {
                            scrubbing = true
                            scrubFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        }
                    },
                    onDrag = { change, _ ->
                        if (scrubbing && size.width > 0) {
                            scrubFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                            change.consume()
                        }
                    },
                    onDragEnd = {
                        if (scrubbing) {
                            if (durationMs > 0L) {
                                Playback.controller.seekTo((durationMs * scrubFraction).toLong())
                            }
                            scrubbing = false
                        }
                    },
                    onDragCancel = { scrubbing = false },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val trackHeight = 4.dp.toPx()
            val thumbRadius = 6.dp.toPx()
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width * fraction.coerceIn(0f, 1f), trackHeight),
                cornerRadius = corner,
            )
            val thumbX = (size.width * fraction.coerceIn(0f, 1f))
                .coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
            drawCircle(
                color = activeColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
            )
        }
    }
}
