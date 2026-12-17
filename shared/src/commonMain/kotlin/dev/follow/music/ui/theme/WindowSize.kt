package dev.follow.music.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

/** 宽度断点，按 Material 的 compact / medium / expanded 分界。 */
private val MediumWidthBreakpoint = 600.dp
private val ExpandedWidthBreakpoint = 840.dp

/** 分区页内容的可读宽度上限，超过后列表行与正文过长，不易阅读。 */
private val ContentMaxWidth = 840.dp

/** 底部浮动条的宽度上限，限制导航栏与迷你播放条的宽度，使其在窗口中居中。 */
private val BarsMaxWidth = 560.dp

/** 弹层内容的宽度上限，面板本身铺满窗口，内容区域按此宽度居中。 */
private val SheetMaxWidth = 640.dp

/** 播放页内容的宽度上限，避免歌词单行过长而难以阅读。 */
private val PlayerMaxWidth = 680.dp

/** 窗口宽度档位。 */
enum class WindowWidthClass { Compact, Medium, Expanded }

/**
 * 当前窗口的可用尺寸及其对应的布局尺寸上限。
 *
 * 在根部读取一次窗口信息，各页面通过 [LocalWindowSize] 读取，避免每个页面各自使用
 * `BoxWithConstraints` 多出一层子组合。尺寸不变时重组会被跳过，只在换屏、分屏、
 * 折叠时重新计算。
 *
 * 手机宽度下所有上限都大于可用宽度，因此返回值等于窗口宽度，页面不必写两套分支。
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

    /** 底部浮动条（导航栏与迷你播放条）的宽度上限。 */
    val barsMaxWidth: Dp
        get() = width.coerceAtMost(BarsMaxWidth)

    /** 弹层内容的宽度上限。 */
    val sheetMaxWidth: Dp
        get() = width.coerceAtMost(SheetMaxWidth)

    /** 播放页（歌词与信息）的宽度上限。 */
    val playerMaxWidth: Dp
        get() = width.coerceAtMost(PlayerMaxWidth)

    /** 弹层内可滚动列表的高度上限，较矮的窗口不超出窗口范围，较高的窗口不留出大片空白。 */
    val sheetListMaxHeight: Dp
        get() = (height.value * 0.6f).toInt().dp.coerceIn(240.dp, 520.dp)

    /** 统计区的列数：宽屏使用三列，比把卡片横向拉长更容易阅读。 */
    val statsColumns: Int
        get() = when (widthClass) {
            WindowWidthClass.Compact -> 2
            WindowWidthClass.Medium -> 3
            WindowWidthClass.Expanded -> 3
        }

    /** 曲库网格的最小格宽，宽屏时随之增大，避免缩略图过小。 */
    val libraryTileMinSize: Dp
        get() = when (widthClass) {
            WindowWidthClass.Compact -> 104.dp
            WindowWidthClass.Medium -> 124.dp
            WindowWidthClass.Expanded -> 136.dp
        }
}

/** 把窗口信息给出的 dp 尺寸转成 [WindowSize]；尺寸尚不可用时使用默认的手机尺寸。 */
fun windowSizeOf(container: DpSize): WindowSize =
    if (container.width.isSpecified && container.height.isSpecified) {
        WindowSize(width = container.width, height = container.height)
    } else {
        WindowSize()
    }

/**
 * 当前窗口尺寸。
 *
 * 只有在窗口信息尚未给出 dp 尺寸时（预览或组合极早期）才使用默认值；
 * 正常运行时根部读取到的是真实窗口尺寸，不会出现先按手机尺寸布局再重新排版的情况。
 */
val LocalWindowSize = compositionLocalOf { WindowSize() }
