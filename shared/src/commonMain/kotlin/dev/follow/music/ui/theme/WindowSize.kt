package dev.follow.music.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

/** 宽度断点，取 Material 的 compact / medium / expanded 分界。 */
private val MediumWidthBreakpoint = 600.dp
private val ExpandedWidthBreakpoint = 840.dp

/** 分区页内容的可读宽度上限：再宽，列表行与正文都会长到眼睛跟不上。 */
private val ContentMaxWidth = 840.dp

/** 底部浮动条的宽度上限：导航与迷你播放条限宽后仍然浮在中轴线上。 */
private val BarsMaxWidth = 560.dp

/** 弹层内容的宽度上限：面板本身仍铺到底，内容居中。 */
private val SheetMaxWidth = 640.dp

/** 播放页内容的宽度上限：歌词单行再宽眼睛就跟不上了。 */
private val PlayerMaxWidth = 680.dp

/** 窗口宽度档位。 */
enum class WindowWidthClass { Compact, Medium, Expanded }

/**
 * 当前窗口的可用尺寸与据此推出的布局令牌。
 *
 * 根处读一次窗口信息，各页面读 [LocalWindowSize]，避免每个页面各自 `BoxWithConstraints`
 * 多出一层子组合；值不变时重组会被跳过，因此换屏、分屏、折叠才是唯一的重算时机。
 *
 * 手机宽度下所有上限都大于可用宽度，令牌自然退化成「铺满」，页面不必写两套分支。
 */
@Immutable
data class WindowSize(
    val width: Dp = 360.dp,
    val height: Dp = 640.dp,
) {
    val widthClass: WindowWidthClass
        get() = when {
            width >= ExpandedWidthBreakpoint -> WindowWidthClass.Expanded
            width >= MediumWidthBreakpoint -> WindowWidthClass.Medium
            else -> WindowWidthClass.Compact
        }

    /** 分区页的内容宽度上限。 */
    val contentMaxWidth: Dp
        get() = width.coerceAtMost(ContentMaxWidth)

    /** 底部浮动条（导航胶囊、迷你播放条）的宽度上限。 */
    val barsMaxWidth: Dp
        get() = width.coerceAtMost(BarsMaxWidth)

    /** 弹层内容的宽度上限。 */
    val sheetMaxWidth: Dp
        get() = width.coerceAtMost(SheetMaxWidth)

    /** 播放页（歌词与信息）的宽度上限。 */
    val playerMaxWidth: Dp
        get() = width.coerceAtMost(PlayerMaxWidth)

    /** 弹层里可滚动列表的高度上限：矮窗口不超出范围，高窗口不留出大片空白。 */
    val sheetListMaxHeight: Dp
        get() = (height.value * 0.6f).toInt().dp.coerceIn(240.dp, 520.dp)

    /** 统计墙的列数：卡片以数据为主，宽屏多一列比把卡片拉长更好读。 */
    val statsColumns: Int
        get() = when (widthClass) {
            WindowWidthClass.Compact -> 2
            WindowWidthClass.Medium -> 3
            WindowWidthClass.Expanded -> 3
        }

    /** 曲库网格的最小格宽：宽屏上格子跟着放大，避免缩略图变成一排小方块。 */
    val libraryTileMinSize: Dp
        get() = when (widthClass) {
            WindowWidthClass.Compact -> 104.dp
            WindowWidthClass.Medium -> 124.dp
            WindowWidthClass.Expanded -> 136.dp
        }
}

/** 窗口信息给出的 dp 尺寸转成令牌；尚不可用时按手机档位估算。 */
fun windowSizeOf(container: DpSize): WindowSize =
    if (container.width.isSpecified && container.height.isSpecified) {
        WindowSize(width = container.width, height = container.height)
    } else {
        WindowSize()
    }

/**
 * 当前窗口尺寸。
 *
 * 默认值只在窗口信息还没给出 dp 尺寸时（预览、极早期的组合）顶上，
 * 正常运行时根处读到的就是真实窗口，不存在「先按手机排一次再重排」的跳变。
 */
val LocalWindowSize = compositionLocalOf { WindowSize() }
