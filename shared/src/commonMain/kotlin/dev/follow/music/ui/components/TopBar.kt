package dev.follow.music.ui.components

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.text.style.TextOverflow

/**
 * 分区页顶栏的折叠状态。
 *
 * 封装 Material3 的实验性滚动行为，界面侧只持有稳定的连接对象，
 * 避免每个页面重复声明 opt-in，也避免实验性类型出现在业务代码中。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
class FollowTopBarState internal constructor(
    internal val behavior: TopAppBarScrollBehavior,
) {
    /** 供可滚动内容传给 `Modifier.nestedScroll(...)`。 */
    val nestedScrollConnection: NestedScrollConnection
        get() = behavior.nestedScrollConnection
}

/** 每个分区页面各自持有折叠状态；离开后返回时会重新创建，处于展开状态。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberFollowTopBarState(): FollowTopBarState {
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    return remember(behavior) { FollowTopBarState(behavior) }
}

// 分区顶栏随滚动折叠，副标题不放入顶栏
// agents see: .agents/memories/codes/ui-App.md#折叠顶栏与副标题
/**
 * 大标题顶栏。
 *
 * 静止时标题较大并随内容显示在页面顶部，向上滚动后变为普通顶栏，
 * 即 M3 的 large top app bar 加 exitUntilCollapsed 滚动行为。
 * 标题字号与位移的插值由组件内部处理，这里只提供文本，不覆盖字号，
 * 否则会与内部过渡冲突。
 *
 * 副标题不放在顶栏中：折叠后两行文字在 64dp 高度内显示效果较差，
 * 因此由各页面作为列表首项呈现，随内容一起滚出屏幕。
 *
 * 底色始终透明，以显示窗口底层的背景色：分区页内容不延伸到顶栏下方，
 * 顶栏只在背景上显示标题与动作，折叠与否都不需要不透明底色。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowTopBar(
    title: String,
    state: FollowTopBarState,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    LargeTopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        // 状态栏高度已由外层 Scaffold 统一留出，这里再设置一次会多出一条空白。
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        scrollBehavior = state.behavior,
    )
}

/** 分区说明文字，作为列表首项显示，随滚动一起移出屏幕。 */
@Composable
fun FollowSectionCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
