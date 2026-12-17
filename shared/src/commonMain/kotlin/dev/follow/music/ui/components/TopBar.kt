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
 * 把 material3 的实验性滚动行为包一层，界面侧只拿到一个稳定的连接对象，
 * 不必在每个页面重复写 opt-in，也不会把实验性类型泄漏到业务代码里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
class FollowTopBarState internal constructor(
    internal val behavior: TopAppBarScrollBehavior,
) {
    /** 交给可滚动内容的 `Modifier.nestedScroll(...)`。 */
    val nestedScrollConnection: NestedScrollConnection
        get() = behavior.nestedScrollConnection
}

/** 每个分区各自持有一份折叠状态，切走再回来是新展开的。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberFollowTopBarState(): FollowTopBarState {
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    return remember(behavior) { FollowTopBarState(behavior) }
}

// 分区顶栏随滚动折叠，副标题不进顶栏
// agents see: .agents/memories/codes/ui-App.md#折叠顶栏与副标题
/**
 * 大标题顶栏。
 *
 * 静止时标题很大、随内容一起露在页面顶部，向上滚动后收成一条普通顶栏，
 * 也就是 M3 的 large top app bar 加 exitUntilCollapsed 滚动行为；
 * 标题字号与位移的插值由组件自己管，这里只给文本，不覆盖字号，
 * 否则会和内部的过渡打架。
 *
 * 副标题不放在顶栏里：折叠后两行文字挤在 64dp 的高度里很难看，
 * 因此由各页面作为列表首项呈现，随内容一起滚走。
 *
 * 页面背后有渐层时传 `overAmbient = true`：展开态用透明底让渐层透上来，
 * 折叠后仍换成不透明的 surface，滚动的内容不会从标题下面穿出来。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowTopBar(
    title: String,
    state: FollowTopBarState,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    overAmbient: Boolean = false,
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
        // 状态栏高度由外层 Scaffold 统一让开，这里再加一次会多出一条空白。
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (overAmbient) Color.Transparent else MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        scrollBehavior = state.behavior,
    )
}

/** 分区说明文字，作为列表首项出现，随滚动一起移出屏幕。 */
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
