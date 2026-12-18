package dev.follow.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.state.Screen
import dev.follow.music.ui.theme.CapsuleShape
import dev.follow.music.ui.theme.FollowMotion
import dev.follow.music.ui.theme.FollowShapes
import dev.follow.music.ui.theme.LocalWindowSize

internal fun tabIndexOf(screen: Screen): Int = when (screen) {
    // 歌单是曲库的下级页面，导航高亮跟随曲库分区。
    is Screen.Library, is Screen.PlaylistDetail -> 0
    is Screen.Trends -> 1
    is Screen.Stats -> 2
    is Screen.Settings -> 3
    else -> 0
}

/**
 * 悬浮胶囊导航。
 *
 * 四个入口平分宽度，图标在上、文字在下，选中时只改变颜色与底色。歌单并入曲库，不单独列出。
 * 不设置宽度动画，切换时不会挤开相邻项，也不会逐帧重排整条导航。
 */
@Composable
internal fun FloatingNavBar(
    current: Screen,
    onSelect: (Screen) -> Unit,
) {
    val items = listOf(
        NavEntry(Screen.Library, "曲库", Icons.Rounded.LibraryMusic),
        NavEntry(Screen.Trends, "趋势", Icons.Rounded.LocalFireDepartment),
        NavEntry(Screen.Stats, "统计", Icons.Rounded.Insights),
        NavEntry(Screen.Settings, "设置", Icons.Rounded.Settings),
    )
    val currentIndex = tabIndexOf(current)
    val window = LocalWindowSize.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CapsuleShape,
        shadowElevation = 2.dp,
        modifier = Modifier
            .widthIn(max = window.barsMaxWidth)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, entry ->
                NavItem(
                    entry = entry,
                    selected = index == currentIndex,
                    onClick = { onSelect(entry.screen) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private data class NavEntry(
    val screen: Screen,
    val label: String,
    val icon: ImageVector,
)

@Composable
private fun NavItem(
    entry: NavEntry,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
        label = "nav-container",
    )
    val content by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = FollowMotion.DEFAULT_EFFECTS_STIFFNESS),
        label = "nav-content",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.1f else 1f,
        animationSpec = spring(dampingRatio = FollowMotion.FAST_SPATIAL_DAMPING, stiffness = FollowMotion.FAST_SPATIAL_STIFFNESS),
        label = "nav-icon",
    )

    Column(
        modifier = modifier
            .height(58.dp)
            .clip(FollowShapes.extraLarge)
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
        Spacer(Modifier.height(3.dp))
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1,
        )
    }
}
