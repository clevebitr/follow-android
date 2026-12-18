package dev.follow.music.ui.player

import dev.follow.music.ui.components.trackTextTransition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.player.Playback
import dev.follow.music.player.RepeatMode
import dev.follow.music.ui.components.PlaybackSlider
import dev.follow.music.ui.components.PositionText
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.theme.FollowTypeEmphasized

/** 播放进度条，颜色与播放页前景色保持一致。 */
@Composable
private fun PlayerPlaybackSlider(
    durationMs: Long,
    scrubbingState: MutableState<Boolean>,
    scrubFractionState: MutableState<Float>,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    progressEnabled: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    PlaybackSlider(
        durationMs = durationMs,
        scrubbing = scrubbingState.value,
        scrubFraction = scrubFractionState.value,
        onScrub = onScrub,
        onScrubFinished = onScrubFinished,
        modifier = modifier,
        progressEnabled = progressEnabled,
        activeColor = playerForeground(),
        inactiveColor = playerForeground(0.28f),
        thumbColor = playerForeground(),
    )
}

/** 律动背景单独成组，开关切换时只重组这一小块。 */
@Composable
private fun PanelRhythm(
    isPlaying: Boolean,
    intensity: Float,
    maskShape: RoundedCornerShape,
    enabled: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled()) return
    ControlPanelStardustBackground(
        isPlaying = isPlaying,
        intensity = intensity,
        maskShape = maskShape,
        modifier = modifier,
    )
}

/** 底部控制区：曲目信息、队列入口、进度条与播放控制。 */
@Composable
internal fun Controls(
    modifier: Modifier = Modifier,
    trackInfo: PlayerTrackInfo,
    isPlaying: Boolean,
    isBuffering: Boolean,
    durationMs: Long,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    scrubbingState: MutableState<Boolean>,
    scrubFractionState: MutableState<Float>,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onToggleShuffle: () -> Unit,
    onOpenQueue: () -> Unit,
    rhythmEnabled: () -> Boolean,
    rhythmIntensity: Float,
    progressEnabled: () -> Boolean,
) {
    val panelShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 26.dp, bottomEnd = 26.dp)
    val panelColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
    val panelBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val layoutDirection = LocalLayoutDirection.current
    // 面板不能用带圆角的形状裁剪，否则星尘每次重绘都会生成一张软件蒙版。
    // 路径绘制底色描边，星尘用 DstIn 裁剪
    // agents see: .agents/memories/codes/ui-ControlPanelStardust.md#圆角裁剪会生成软件蒙版
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .drawWithCache {
                val panelPath = Path().apply {
                    addOutline(panelShape.createOutline(size, layoutDirection, this@drawWithCache))
                }
                val borderStroke = Stroke(width = 1.dp.toPx())
                onDrawWithContent {
                    drawPath(panelPath, panelColor)
                    drawContent()
                    drawPath(panelPath, panelBorderColor, style = borderStroke)
                }
            },
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PanelRhythm(
                isPlaying = isPlaying,
                intensity = rhythmIntensity,
                maskShape = panelShape,
                enabled = rhythmEnabled,
                modifier = Modifier.matchParentSize(),
            )
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(
                        targetState = trackInfo,
                        transitionSpec = { trackTextTransition().using(SizeTransform(clip = false)) },
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                        label = "player-controls-track-info",
                    ) { shown ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = shown.title.ifBlank { "未在播放" },
                                style = FollowTypeEmphasized.titleLarge,
                                color = playerForeground(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = shown.artist.ifBlank { "从链接导入开始" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = playerForeground(0.66f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // 队列入口与胶囊上的按钮打开同一个队列面板。
                    IconButton(onClick = onOpenQueue, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = "播放队列",
                            modifier = Modifier.size(22.dp),
                            tint = playerForeground(0.8f),
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PositionText(
                        color = playerForeground(0.7f),
                        modifier = Modifier.width(40.dp),
                        textAlign = TextAlign.End,
                    )

                    PlayerPlaybackSlider(
                        durationMs = durationMs,
                        scrubbingState = scrubbingState,
                        scrubFractionState = scrubFractionState,
                        onScrub = onScrub,
                        onScrubFinished = onScrubFinished,
                        progressEnabled = progressEnabled,
                        modifier = Modifier.weight(1f),
                    )

                    Text(
                        text = formatDuration(durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = playerForeground(0.7f),
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(40.dp),
                    )
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "随机",
                            modifier = Modifier.size(20.dp),
                            tint = if (shuffle) playerForeground() else playerForeground(0.55f),
                        )
                    }

                    IconButton(
                        onClick = { Playback.controller.previous() },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "上一首",
                            modifier = Modifier.size(32.dp),
                            tint = playerForeground(),
                        )
                    }

                    FilledIconButton(
                        onClick = { Playback.controller.togglePlayPause() },
                        modifier = Modifier.size(72.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = playerForeground(),
                            contentColor = MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.surface,
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "暂停" else "播放",
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = { Playback.controller.next() },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "下一首",
                            modifier = Modifier.size(32.dp),
                            tint = playerForeground(),
                        )
                    }

                    IconButton(
                        onClick = { Playback.controller.cycleRepeatMode() },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = if (repeatMode == RepeatMode.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "循环",
                            modifier = Modifier.size(20.dp),
                            tint = if (repeatMode == RepeatMode.Off) {
                                playerForeground(0.55f)
                            } else {
                                playerForeground()
                            },
                        )
                    }
                }
            }
        }
    }
}
