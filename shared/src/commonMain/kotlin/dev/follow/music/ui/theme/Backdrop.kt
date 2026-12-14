package dev.follow.music.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.follow.music.ui.components.scrimBrush
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.platform.LocalContext

// 背景层预留流体版本，取样必须小、模糊交给 RenderEffect
// agents see: .agents/memories/codes/ui-Theme.md#配色来源与背景预留
/**
 * 页面背景。
 *
 * 现在只有静态一档：封面缩小取样后放大模糊，再压一层主题色遮罩，保证文字对比度。
 * [BackdropStyle.Fluid] 是给「从封面取色的流动模糊」预留的接口位：
 * 接入时在这一层换成逐帧渲染的实现即可，调用方与版式都不用改。
 *
 * 性能上有两条硬约束：
 *  1. 取样必须小 —— 直接对铺满屏幕的原图做模糊，核尺寸随像素线性增长；
 *  2. 模糊走 `Modifier.blur`，由 GPU 的 RenderEffect 完成，不要自己写像素循环。
 */
@Composable
fun FollowBackdrop(
    style: BackdropStyle,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    scrim: Color = MaterialTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val blurRadius: Dp = when (style) {
        BackdropStyle.Static -> BackdropDefaults.StaticBlur
        // 流体版本暂用同一半径；真正接入时由动画驱动半径与偏移。
        BackdropStyle.Fluid -> BackdropDefaults.StaticBlur
    }
    val scrimShader = remember(scrim) { scrimBrush(scrim) }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (!coverUrl.isNullOrBlank()) {
            val request = remember(coverUrl) {
                ImageRequest.Builder(context)
                    .data(coverUrl)
                    // 只取缩略图：模糊会把细节抹掉，没必要为大图付采样与显存。
                    .size(BackdropDefaults.SampleSize)
                    .crossfade(false)
                    .build()
            }

            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(blurRadius),
            )
        }

        Box(modifier = Modifier.fillMaxSize().background(scrimShader))

        content()
    }
}

/** 背景层的默认参数，集中在一处便于以后调。 */
object BackdropDefaults {
    /** 模糊半径；封面模糊背景沿用这个值保持观感一致。 */
    val StaticBlur: Dp = 56.dp

    /** 取样边长（像素）：远小于屏幕边长，模糊后看不出差别。 */
    const val SampleSize = 480
}

