package dev.follow.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import dev.follow.music.player.Playback
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 播放进度的读取入口。
 *
 * 进度每秒变多次，只有真正需要画进度的组件才订阅它：
 * 订阅点越靠下，重组的范围越小，顶层界面不会因为一个数字整棵树重画。
 */
@Composable
fun rememberPlaybackFraction(
    durationMs: Long,
    enabled: () -> Boolean = { true },
): Float {
    // 过渡动画期间暂停订阅：进度每次刷新都会让滑块重组，并触发一次语义树检查，
    // 落在展开帧上就是一次掉帧；动画收尾后再对齐到当前位置继续跟随。
    // agents see: .agents/memories/codes/ui-PlayerScreen.md#过渡期间的进度订阅与语义树检查
    val fraction by produceState(0f, durationMs) {
        snapshotFlow { enabled() }
            .distinctUntilChanged()
            .collectLatest { live ->
                if (!live) return@collectLatest
                value = fractionOf(Playback.controller.progress.value.positionMs, durationMs)
                Playback.controller.progress.collect { progress ->
                    value = fractionOf(progress.positionMs, durationMs)
                }
            }
    }
    if (durationMs <= 0L) return 0f
    return fraction
}

/** 胶囊进度底色的擦入时长。 */
internal const val ProgressRevealMs = 3000

/** 播放页底部进度条的擦入时长：展开完成后快速利索地揭开。 */
private const val PlayerProgressRevealMs = 900

/**
 * 进度擦入曲线：保留缓入缓出起伏，但首尾保留基础速度，
 * 避免末段速度落到每帧不足一像素、裁剪边呈台阶状导致微微卡顿。
 */
internal val ProgressRevealEasing = CubicBezierEasing(0.4f, 0.1f, 0.6f, 0.9f)

/** 胶囊进度底色的不透明度；迷你胶囊与落地显影共用同一档。 */
internal const val CapsuleProgressFillAlpha = 0.26f

/**
 * 胶囊进度底色：把播放进度直接画成整个控件的背景，填充到当前播放位置。
 *
 * 两个约束：
 *  1. 进度只读在绘制阶段，八分之一秒一次的进度变化只重画，不重组、不重排；
 *  2. 颜色要压暗（外面传进来时就带透明），控件与封面画在它之上，仍是主角。
 *
 * 形状由调用方用 `Modifier.clip(...)` 给出，这里只负责填一块矩形。
 * @param reveal 入场擦除的可见比例，按宽度自左向右揭开；默认整块可见。
 */
@Composable
fun CapsuleProgressBackground(
    durationProvider: () -> Long,
    color: Color,
    modifier: Modifier = Modifier,
    /** 长按调整时的预览进度；非空时盖过实时进度，不随播放推进。 */
    scrubFraction: Float? = null,
    /** 取消态下把预览色压淡，提示松手不会生效。 */
    scrubDimmed: Boolean = false,
    reveal: () -> Float = { 1f },
    /** 当前是否真的会被画出来；被过渡层隐藏时仍订阅进度，但不写绘制状态。 */
    paintEnabled: () -> Boolean = { true },
) {
    val visible = LocalTabContentVisible.current
    val latestDuration = rememberUpdatedState(durationProvider)
    val latestPaintEnabled = rememberUpdatedState(paintEnabled)
    // 隐藏期间只在普通数组里记录最新进度，不写 Compose 状态：
    // 每次快照写入都会触发一次语义树检查，落在展开动画帧上就是掉帧。
    // 重新露面时立刻把记录值写回，交接首帧不会闪旧进度。
    val fraction = remember { mutableFloatStateOf(0f) }
    val liveFraction = remember { floatArrayOf(0f) }
    LaunchedEffect(visible) {
        val current = fractionOf(
            Playback.controller.progress.value.positionMs,
            latestDuration.value(),
        )
        liveFraction[0] = current
        if (visible && latestPaintEnabled.value()) fraction.floatValue = current
        Playback.controller.progress.collect { progress ->
            val value = fractionOf(progress.positionMs, latestDuration.value())
            liveFraction[0] = value
            if (visible && latestPaintEnabled.value()) fraction.floatValue = value
        }
    }
    LaunchedEffect(visible) {
        snapshotFlow { latestPaintEnabled.value() }
            .distinctUntilChanged()
            .collect { painted ->
                if (visible && painted) fraction.floatValue = liveFraction[0]
            }
    }

    Spacer(
        modifier = modifier.drawBehind {
            val shown = reveal().coerceIn(0f, 1f)
            if (shown <= 0f) return@drawBehind
            val width = size.width * (scrubFraction ?: fraction.floatValue)
            if (width <= 0f) return@drawBehind
            val fill = if (scrubFraction != null && scrubDimmed) {
                color.copy(alpha = color.alpha * 0.35f)
            } else {
                color
            }
            clipRect(right = size.width * shown) {
                drawRect(color = fill, size = Size(width, size.height))
            }
        },
    )
}

/**
 * 位置文本。
 *
 * 只在整秒边界刷新，并强制等宽数字：否则「1:09 → 1:10」会把整行时间推动，
 * 这种位移比数字自身的更改进更显眼。
 */
@Composable
fun PositionText(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    style: TextStyle = MaterialTheme.typography.labelSmall,
    textAlign: TextAlign? = null,
) {
    val position by produceState(0L) {
        while (true) {
            value = Playback.controller.progress.value.positionMs
            delay(POSITION_LABEL_INTERVAL_MS - (value % POSITION_LABEL_INTERVAL_MS))
        }
    }

    Text(
        text = formatDuration(position),
        style = style.copy(fontFeatureSettings = style.fontFeatureSettings ?: "tnum"),
        color = color,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** 播放页的进度条。拖动期间以本地值为准，松手后才写回播放器。 */
@Composable
fun PlaybackSlider(
    durationMs: Long,
    scrubbing: Boolean,
    scrubFraction: Float,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
    progressEnabled: () -> Boolean = { true },
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    thumbColor: Color = MaterialTheme.colorScheme.primary,
) {
    val liveFraction = rememberPlaybackFraction(durationMs, progressEnabled)
    val value = if (scrubbing) scrubFraction else liveFraction
    val reveal = remember { Animatable(0f) }
    val latestEnabled = rememberUpdatedState(progressEnabled)
    LaunchedEffect(reveal) {
        snapshotFlow { latestEnabled.value() }
            .distinctUntilChanged()
            .collectLatest { enabled ->
                if (!enabled) {
                    reveal.snapTo(0f)
                    return@collectLatest
                }
                reveal.snapTo(0f)
                reveal.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = PlayerProgressRevealMs,
                        easing = ProgressRevealEasing,
                    ),
                )
            }
    }

    Slider(
        value = value,
        onValueChange = onScrub,
        onValueChangeFinished = onScrubFinished,
        enabled = durationMs > 0L,
        // 展开完成后再自左向右揭开整条进度条；reveal 只在绘制阶段读取，
        // 逐帧只重画不重组，也不提前订阅进度。
        // agents see: .agents/memories/codes/ui-PlayerScreen.md#过渡期间的进度订阅与语义树检查
        modifier = modifier.drawWithContent {
            val shown = reveal.value.coerceIn(0f, 1f)
            if (shown <= 0f) return@drawWithContent
            if (shown >= 1f) {
                drawContent()
            } else {
                val content = this
                clipRect(right = size.width * shown) {
                    content.drawContent()
                }
            }
        },
        colors = SliderDefaults.colors(
            thumbColor = thumbColor,
            activeTrackColor = activeColor,
            inactiveTrackColor = inactiveColor,
        ),
    )
}

private const val POSITION_LABEL_INTERVAL_MS = 1_000L

private fun fractionOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
