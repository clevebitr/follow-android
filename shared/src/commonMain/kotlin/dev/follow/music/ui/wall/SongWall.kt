package dev.follow.music.ui.wall

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.follow.music.core.Track
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.theme.FollowTypeEmphasized
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// 偏移与缩放统一用「格」为单位，否则捏合时整面墙会跳位
// agents see: .agents/memories/codes/ui-SongWall.md#歌曲墙的缩放锚定
/**
 * 歌曲墙：可无限拖动、可双指缩放的封面网格。
 *
 * 移植自 Follow 桌面版的墙面思路——同一批封面按行列取模重复铺满，
 * 往任何方向拖都有内容，松手后按速度惯性滑行。
 *
 * 位置单位统一用「格」而不是像素：缩放时格子密度变化，但锚定的格子不变，
 * 因此捏合过程不会让墙面整体跳位。
 */
@Composable
fun SongWall(
    tracks: List<Track>,
    activeTrackId: String?,
    onPlay: (Track) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Text("曲库为空，先导入一首", color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭")
            }
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val density = LocalDensity.current
        val gap = 3.dp
        val baseCellDp = (maxWidth - gap * 2) / 3
        val baseCellPx = with(density) { baseCellDp.toPx() }
        val gapPx = with(density) { gap.toPx() }

        var zoom by remember { mutableFloatStateOf(1f) }
        val stridePx = (baseCellPx + gapPx) * zoom
        val viewportWidthPx = constraints.maxWidth.toFloat()
        val viewportHeightPx = constraints.maxHeight.toFloat()

        // 偏移量以「格」为单位，缩放时不需要换算既有偏移。
        val offsetX = remember { Animatable(0f) }
        val offsetY = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val decay = remember { exponentialDecay<Float>(frictionMultiplier = 1.6f) }
        var flingVelocity by remember { mutableStateOf(Offset.Zero) }

        val visible by remember(stridePx, viewportWidthPx, viewportHeightPx) {
            derivedStateOf {
                val cellsPerScreenX = viewportWidthPx / stridePx
                val cellsPerScreenY = viewportHeightPx / stridePx
                val firstCol = floor(-offsetX.value).toInt() - 1
                val firstRow = floor(-offsetY.value).toInt() - 1
                WallRange(
                    firstColumn = firstCol,
                    lastColumn = firstCol + ceil(cellsPerScreenX).toInt() + 2,
                    firstRow = firstRow,
                    lastRow = firstRow + ceil(cellsPerScreenY).toInt() + 2,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                // 双指缩放：以两指中点为锚，缩放中保持该位置对应的格子不动。
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val zoomChange = event.calculateZoom()
                            if (event.changes.size >= 2 && zoomChange != 1f) {
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val oldStride = stridePx
                                val nextZoom = (zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                if (nextZoom != zoom) {
                                    val anchorCellX = offsetX.value + centroid.x / oldStride
                                    val anchorCellY = offsetY.value + centroid.y / oldStride
                                    zoom = nextZoom
                                    val newStride = (baseCellPx + gapPx) * nextZoom
                                    scope.launch { offsetX.snapTo(anchorCellX - centroid.x / newStride) }
                                    scope.launch { offsetY.snapTo(anchorCellY - centroid.y / newStride) }
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                // 单指拖动与惯性。
                .pointerInput(stridePx) {
                    detectDragGestures(
                        onDragStart = {
                            scope.launch { offsetX.stop() }
                            scope.launch { offsetY.stop() }
                            flingVelocity = Offset.Zero
                        },
                        onDragEnd = {
                            val vx = flingVelocity.x / stridePx
                            val vy = flingVelocity.y / stridePx
                            if (vx != 0f) scope.launch { offsetX.animateDecay(vx, decay) }
                            if (vy != 0f) scope.launch { offsetY.animateDecay(vy, decay) }
                            flingVelocity = Offset.Zero
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        flingVelocity = dragAmount * 40f
                        scope.launch { offsetX.snapTo(offsetX.value + dragAmount.x / stridePx) }
                        scope.launch { offsetY.snapTo(offsetY.value + dragAmount.y / stridePx) }
                    }
                },
        ) {
            for (column in visible.firstColumn..visible.lastColumn) {
                for (row in visible.firstRow..visible.lastRow) {
                    val track = tracks[indexFor(column, row, tracks.size)]

                    key(column, row) {
                        WallTile(
                            track = track,
                            active = track.id == activeTrackId,
                            onClick = { onPlay(track) },
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = ((column + offsetX.value) * stridePx).roundToInt(),
                                        y = ((row + offsetY.value) * stridePx).roundToInt(),
                                    )
                                }
                                .size(baseCellDp * zoom),
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.statusBarsPadding().padding(start = 18.dp, top = 18.dp)) {
            Text(
                text = "SONGS",
                style = FollowTypeEmphasized.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${tracks.size} TRACKS · 双指缩放",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ZoomIn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = " ${(zoom * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp),
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun WallTile(
    track: Track,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        CoverArt(url = track.coverUrl, modifier = Modifier.fillMaxSize(), cornerRadius = 8.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.5f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.78f),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (active) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.dp, Color.White, shape),
            )
        }
    }
}

private data class WallRange(
    val firstColumn: Int,
    val lastColumn: Int,
    val firstRow: Int,
    val lastRow: Int,
)

/** 行列到曲目的映射：错开的乘数让相邻磁贴尽量不重复。 */
private fun indexFor(column: Int, row: Int, size: Int): Int {
    val raw = column * 5 + row * 11 + column * row * 3
    val wrapped = raw % size
    return if (wrapped < 0) wrapped + size else wrapped
}

private const val MIN_ZOOM = 0.55f
private const val MAX_ZOOM = 2.2f
