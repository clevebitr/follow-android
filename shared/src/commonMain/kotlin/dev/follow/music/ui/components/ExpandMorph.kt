package dev.follow.music.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp

// 条目展开动效：从条目矩形放大到整屏，与播放页从胶囊展开共用同一套插值
// agents see: .agents/memories/codes/ui-ExpandMorph.md#与胶囊展开动效的关系
/**
 * 展开动效的起点与终点。
 *
 * [bounds] 是容器矩形，[coverBounds] 是封面矩形；列表条目上报起点，
 * 详情页上报封面终点，展开时封面从条目里的小图变形到详情页的大图。
 */
data class ExpandSource(
    val bounds: Rect,
    val cornerRadiusPx: Float,
    val coverBounds: Rect = Rect.Zero,
    val coverCornerRadiusPx: Float = 0f,
)

/**
 * 记录条目矩形与详情页目标矩形，供进入下级页面时的容器展开动效取用。
 *
 * 条目在 `onGloballyPositioned` 里上报自己的矩形；点击时调用 [request] 标记本次展开，
 * 进入页面后由宿主判定这次是「从条目展开」还是直接出现（例如导入歌单后自动跳页）。
 */
@Stable
class ExpandOrigins {

    // 用快照状态保存：详情页上报终点时，展开动效才能据此补上封面变形
    private val entries = mutableStateMapOf<String, ExpandSource>()
    private val targets = mutableStateMapOf<String, ExpandSource>()
    private var pendingKey: String? = null

    /** 列表条目上报展开起点。 */
    fun record(key: String, source: ExpandSource) {
        if (entries[key] != source) entries[key] = source
    }

    /** 详情页上报封面终点。 */
    fun recordTarget(key: String, source: ExpandSource) {
        if (targets[key] != source) targets[key] = source
    }

    fun forget(key: String) {
        entries.remove(key)
        targets.remove(key)
    }

    fun source(key: String?): ExpandSource? = key?.let { entries[it] }

    fun target(key: String?): ExpandSource? = key?.let { targets[it] }

    /** 点击条目时调用：标记这一次进入要播放展开动效。 */
    fun request(key: String) {
        pendingKey = key
    }

    /** 是否有等待播放展开动效的请求；进入页面时在组合期判定，避免首帧画成整屏再跳回收起状态。 */
    fun hasPending(key: String): Boolean = pendingKey == key

    /** 动效开始后清掉请求，避免之后的下级页误播展开动效。 */
    fun clearPending() {
        pendingKey = null
    }
}

val LocalExpandOrigins = compositionLocalOf<ExpandOrigins?> { null }

/** 把条目的矩形按进度插值到整屏；[progress] 为 0 时与条目重合，为 1 时铺满。 */
internal fun expandRect(source: Rect, width: Float, height: Float, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        left = source.left * (1f - p),
        top = source.top * (1f - p),
        right = source.right + (width - source.right) * p,
        bottom = source.bottom + (height - source.bottom) * p,
    )
}

/** 圆角随展开进度收窄到 0，铺满后与屏幕边缘一致。 */
internal fun expandCornerRadius(sourceRadiusPx: Float, progress: Float): Float =
    sourceRadiusPx * (1f - progress.coerceIn(0f, 1f))

// 展开分两拍：先让源页面元素淡出，再把目标页从条目位置放大展开
// agents see: .agents/memories/codes/ui-ExpandMorph.md#两拍节奏与透明背景
/** 源页面（下层列表）的不透明度：进度前段淡出，收起时按原曲线反向淡入。 */
internal fun expandMorphSourceAlpha(progress: Float): Float =
    1f - smoothStep(0f, SourceFadeEnd, progress.coerceIn(0f, 1f))

/** 容器矩形的展开进度：等源页面先淡出到一半再开始放大，避免两个动作挤在一起。 */
internal fun expandMorphContainerProgress(progress: Float): Float =
    ((progress.coerceIn(0f, 1f) - ContainerStart) / (1f - ContainerStart)).coerceIn(0f, 1f)

/** 内容不透明度：容器开始放大后再淡入，收起时反向淡出。 */
private fun defaultContentAlpha(progress: Float): Float =
    ((progress.coerceIn(0f, 1f) - ContentFadeStart) / ContentFadeSpan).coerceIn(0f, 1f)

private const val SourceFadeEnd = 0.28f
private const val ContainerStart = 0.18f
private const val ContentFadeStart = 0.32f
private const val ContentFadeSpan = 0.5f

/**
 * 下级页面的容器展开层。
 *
 * [active] 为 true 且已知起点时，页面内容被裁进「条目到整屏」的圆角矩形里绘制；
 * 进度分两拍：源页面先淡出（由调用方按 [expandMorphSourceAlpha] 驱动），
 * 容器随后从条目矩形放大到整屏，内容在放大过程中淡入，收起时反向播放。
 * [containerColor] 为空表示不铺底色，页面背景本身是透明的（透出整窗环境色场）时用这种；
 * 不透明背景的页面传入页面底色即可整屏遮住下层。
 * 所有插值只在绘制阶段读取，逐帧不触发内容重组。
 */
@Composable
fun ExpandMorphLayer(
    progress: () -> Float,
    source: () -> ExpandSource?,
    active: () -> Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    contentAlpha: (() -> Float)? = null,
    content: @Composable () -> Unit,
) {
    val clipPath = remember { Path() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithContent {
                val origin = source()
                if (!active() || origin == null) {
                    drawContent()
                    return@drawWithContent
                }
                val p = progress().coerceIn(0f, 1f)
                val q = expandMorphContainerProgress(p)
                val rect = expandRect(origin.bounds, size.width, size.height, q)
                val radius = expandCornerRadius(origin.cornerRadiusPx, q)
                clipPath.reset()
                clipPath.addRoundRect(RoundRect(rect, CornerRadius(radius, radius)))
                val contentScope = this
                clipPath(clipPath) {
                    if (containerColor != null) {
                        drawRect(containerColor, topLeft = Offset.Zero, size = size)
                    }
                    with(contentScope) { drawContent() }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (active()) {
                        val curve = contentAlpha?.invoke() ?: defaultContentAlpha(progress())
                        curve.coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                },
        ) {
            content()
        }
    }
}

private fun smoothStep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
