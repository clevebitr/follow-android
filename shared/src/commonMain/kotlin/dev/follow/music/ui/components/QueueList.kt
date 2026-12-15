package dev.follow.music.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.follow.music.core.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 播放队列编辑器。
 *
 * 迷你面板与标签页面板共用一份：当前曲目固定在最上面（不可编辑），
 * 下面是待播顺序，每行可以上移、下移或从本次播放里屏蔽。
 *
 * 屏蔽只影响当前会话，不动曲库；被屏蔽的条目可以一键恢复。
 */
@Composable
fun QueueList(
    currentTrack: Track?,
    upcoming: List<Track>,
    hiddenCount: Int,
    onPlay: (Track) -> Unit,
    onMove: (Track, Int) -> Unit,
    onMoveCommitted: () -> Unit,
    onHide: (Track) -> Unit,
    onRestoreHidden: () -> Unit,
    modifier: Modifier = Modifier,
    onRegenerate: (() -> Unit)? = null,
    rowColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    maxRows: Int? = null,
) {
    val rows = when {
        maxRows == null -> upcoming
        else -> upcoming.take(maxRows)
    }

    var draggingId by remember { mutableStateOf<String?>(null) }
    // 拖动锚点按下时的槽位与累计位移，中途重排不改它们，
    // 行位置才不会因为逐格减偏移而累计误差。
    var dragAnchorIndex by remember { mutableIntStateOf(0) }
    var dragIndex by remember { mutableIntStateOf(0) }
    var dragTravelPx by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val rowHeight = QueueRowHeight
    val density = LocalDensity.current
    val rowHeightPx = with(density) { rowHeight.toPx() }
    val latestRows = rememberUpdatedState(rows)
    val latestMove = rememberUpdatedState(onMove)
    val latestCommit = rememberUpdatedState(onMoveCommitted)

    Column(modifier = modifier.fillMaxWidth()) {
        if (currentTrack != null) {
            QueueRowHeader(track = currentTrack, playing = true)
        }

        if (rows.isEmpty()) {
            Text(
                text = if (hiddenCount > 0) "队列里的曲目都被移除了" else "队列里没有下一首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 8.dp),
            )
        } else {
            // 行数由调用方截断，滚动交给外层容器：迷你面板不滚，面板页整页滚。
            // 行用绝对定位摆放，槽位变化时才做得到平滑让位。
            val slotById = rows.withIndex().associate { (index, track) -> track.id to index.toFloat() }
            val gapPx = with(density) { QueueRowGap.toPx() }
            val slotStepPx = rowHeightPx + gapPx

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight * rows.size + QueueRowGap * (rows.size - 1).coerceAtLeast(0)),
            ) {
                rows.forEachIndexed { index, track ->
                    key(track.id) {
                        val dragging = draggingId == track.id
                        val targetSlot = slotById[track.id] ?: index.toFloat()
                        // 其余行用弹簧滑到新槽位；拖动中的那行按锚点加累计位移直接摆放。
                        val animatedSlot by animateFloatAsState(
                            targetValue = targetSlot,
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 700f),
                            label = "queue-slot",
                        )

                        QueueRow(
                            index = index,
                            track = track,
                            rowHeight = rowHeight,
                            modifier = Modifier.offset {
                                val y = if (draggingId == track.id) {
                                    val last = latestRows.value.lastIndex.coerceAtLeast(0)
                                    (dragAnchorIndex * slotStepPx + dragTravelPx)
                                        .coerceIn(0f, last * slotStepPx)
                                } else {
                                    animatedSlot * slotStepPx
                                }
                                IntOffset(x = 0, y = y.roundToInt())
                            },
                            rowColor = rowColor,
                            dragging = dragging,
                            onDragStart = {
                                settleJob?.cancel()
                                settleJob = null
                                draggingId = track.id
                                dragAnchorIndex = index
                                dragIndex = index
                                dragTravelPx = 0f
                            },
                            onDragDelta = { delta ->
                                val current = latestRows.value
                                val lastIndex = current.lastIndex
                                if (lastIndex > 0) {
                                    dragTravelPx += delta
                                    // 拖到边界就把余量吃掉，反向拖动不必先走一段空程。
                                    dragTravelPx = dragTravelPx.coerceIn(
                                        -dragAnchorIndex * slotStepPx,
                                        (lastIndex - dragAnchorIndex) * slotStepPx,
                                    )
                                    // 越过半个槽位就换位，视觉与数据始终一致。
                                    val desired = (dragAnchorIndex + dragTravelPx / slotStepPx)
                                        .roundToInt()
                                        .coerceIn(0, lastIndex)
                                    while (dragIndex != desired) {
                                        val dir = if (desired > dragIndex) 1 else -1
                                        latestMove.value(track, dir)
                                        dragIndex += dir
                                    }
                                }
                            },
                            onDragEnd = {
                                if (draggingId != null) {
                                    // 提交必须紧跟松手：落回槽位的动画只是视觉收尾，
                                    // 中途切走页面会取消协程，不能把重排结果一起丢掉。
                                    latestCommit.value()
                                    val targetTravel = (dragIndex - dragAnchorIndex) * slotStepPx
                                    settleJob?.cancel()
                                    settleJob = scope.launch {
                                        animate(
                                            initialValue = dragTravelPx,
                                            targetValue = targetTravel,
                                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 700f),
                                        ) { value, _ -> dragTravelPx = value }
                                        draggingId = null
                                        dragTravelPx = 0f
                                    }
                                }
                            },
                            onHide = { onHide(track) },
                            onPlay = { onPlay(track) },
                        )
                    }
                }
            }
        }

        if (onRegenerate != null) {
            TextButton(onClick = onRegenerate, modifier = Modifier.padding(start = 4.dp)) {
                Text("按曲库重新生成")
            }
        }

        if (hiddenCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "已从队列移除 $hiddenCount 首",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onRestoreHidden) { Text("恢复") }
            }
        }
    }
}

/** 正在播放的那一行：只展示，不提供编辑。 */
@Composable
private fun QueueRowHeader(track: Track, playing: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            url = track.coverUrl,
            modifier = Modifier.size(44.dp),
            cornerRadius = FollowRadius.small,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = FollowTypeEmphasized.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (playing) "正在播放" else track.displayArtist,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    index: Int,
    track: Track,
    rowHeight: Dp,
    rowColor: Color,
    modifier: Modifier = Modifier,
    dragging: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onHide: () -> Unit,
    onPlay: () -> Unit,
) {
    Surface(
        onClick = onPlay,
        shape = RoundedCornerShape(FollowRadius.large),
        color = if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else rowColor,
        modifier = modifier
            .fillMaxWidth()
            .height(rowHeight)
            .zIndex(if (dragging) 1f else 0f)
            // 长按后上下拖动排序；指针输入按曲目 id 持有，重排不会打断手势。
            .pointerInput(track.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, drag ->
                        change.consume()
                        onDragDelta(drag.y)
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.width(18.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }

            Spacer(Modifier.width(6.dp))

            CoverArt(
                url = track.coverUrl,
                modifier = Modifier.size(40.dp),
                cornerRadius = FollowRadius.small,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track.displayArtist.ifBlank { "未知来源" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            QueueAction(
                icon = Icons.Rounded.DragHandle,
                contentDescription = "拖动排序",
                onClick = {},
            )
            QueueAction(
                icon = Icons.Rounded.VisibilityOff,
                contentDescription = "从队列移除",
                onClick = onHide,
            )
        }
    }
}

@Composable
private fun QueueAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(32.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
            },
        )
    }
}

/** 队列行高：拖动排序按行高换算格数，必须固定。 */
val QueueRowHeight: Dp = 68.dp

/** 行间留白；绝对定位换算槽位时要一起算进去。 */
val QueueRowGap: Dp = 2.dp

/** 迷你面板最多露三首，再多就换成整屏面板去看。 */
const val MiniQueueMaxRows = 3

/** 整屏面板最多渲染的待播条目：队列很长时不必一次铺完。 */
const val SheetQueueMaxRows = 60
