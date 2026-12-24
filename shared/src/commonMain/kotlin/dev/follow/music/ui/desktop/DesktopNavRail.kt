package dev.follow.music.ui.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.components.tabIndexOf
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowMotion

/** 导航栏中的一项。 */
private data class RailEntry(
    val screen: Screen,
    val label: String,
    val icon: ImageVector,
)

/**
 * 桌面端左侧导航栏。
 *
 * 整体是一条竖向胶囊，内部每项也是胶囊形按钮；选中项使用次级容器底色与放大图标。
 * 歌单详情与悬浮歌词样式沿用所属分区的高亮。
 */
@Composable
internal fun DesktopNavRail(
    current: Screen,
    onSelect: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    linkSlot: @Composable () -> Unit = {},
) {
    val items = rememberNavEntries()
    val currentIndex = tabIndexOf(current)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(
                start = 10.dp,
                end = 2.dp,
                top = 14.dp,
                bottom = DesktopPlaybackBarHeight + 14.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.86f),
            shape = CapsuleShape,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxHeight().width(76.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 12.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Follow",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                items.forEachIndexed { index, entry ->
                    RailItem(
                        entry = entry,
                        selected = index == currentIndex,
                        onClick = { onSelect(entry.screen) },
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    linkSlot()
                }
            }
        }
    }
}

@Composable
private fun rememberNavEntries(): List<RailEntry> = listOf(
    RailEntry(Screen.Library, "曲库", Icons.Rounded.LibraryMusic),
    RailEntry(Screen.Trends, "趋势", Icons.Rounded.LocalFireDepartment),
    RailEntry(Screen.Stats, "统计", Icons.Rounded.Insights),
    RailEntry(Screen.Settings, "设置", Icons.Rounded.Settings),
)

@Composable
private fun RailItem(
    entry: RailEntry,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val container by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
        label = "rail-container",
    )
    val content by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
        label = "rail-content",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.1f else 1f,
        animationSpec = spring(
            dampingRatio = FollowMotion.FAST_SPATIAL_DAMPING,
            stiffness = FollowMotion.FAST_SPATIAL_STIFFNESS,
        ),
        label = "rail-icon",
    )

    Column(
        modifier = Modifier
            .width(64.dp)
            .height(62.dp)
            .clip(CapsuleShape)
            .background(container)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = entry.label,
            tint = content,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
