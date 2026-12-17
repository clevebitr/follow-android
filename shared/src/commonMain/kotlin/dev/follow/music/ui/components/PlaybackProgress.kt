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
 * 读取当前播放进度占总时长的比例。
 *
 * 进度刷新频繁，只在需要绘制进度的组件内订阅，避免顶层界面随之重组。
 */
@Composable
fun rememberPlaybackFraction(
    durationMs: Long,
    enabled: () -> Boolean = { true },
): Float {
    // 过渡动画期间不订阅进度：每次进度刷新都会让滑块重组并触发语义树检查，落在动画帧上会掉帧；
    // 动画结束后先对齐到当前位置再继续跟随。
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

/** 胶囊进度底色自左向右显现的动画时长。 */
internal const val ProgressRevealMs = 3000

/** 播放页进度条自左向右显现的动画时长，短于胶囊底色的时长。 */
private const val PlayerProgressRevealMs = 900

/**
 * 进度显现动画的缓动曲线。
 *
 * 保留缓入缓出，同时让首尾保持基础速度，避免末段每帧位移不足一像素导致裁剪边缘呈台阶状。
 */
internal val ProgressRevealEasing = CubicBezierEasing(0.4f, 0.1f, 0.6f, 0.9f)

/** 胶囊进度底色的不透明度，迷你胶囊与落地后的显示共用同一数值。 */
internal const val CapsuleProgressFillAlpha = 0.26f

/**
 * 把播放进度画成控件背景，填充到当前播放位置。
 *
 * 进度只在绘制阶段读取，刷新时只重画，不重组也不重新布局。
 * 传入的 `color` 应自带透明度，使绘制在其上的控件与封面仍清晰可见。
 * 形状由调用方通过 `Modifier.clip(...)` 指定，这里只填充矩形。
 *
 * @param reveal 显示比例，按宽度自左向右展开，默认整块可见。
 */
@Composable
fun CapsuleProgressBackground(
    durationProvider: () -> Long,
    color: Color,
    modifier: Modifier = Modifier,
    /** 拖动调整时的预览进度；非空时覆盖实时进度，不随播放推进。 */
    scrubFraction: Float? = null,
    /** 取消状态下淡化预览颜色，提示松手后不会生效。 */
    scrubDimmed: Boolean = false,
    reveal: () -> Float = { 1f },
    /** 当前是否会被绘制；为 false 时仍订阅进度，但不写入绘制状态。 */
    paintEnabled: () -> Boolean = { true },
) {
    val visible = LocalTabContentVisible.current
    val latestDuration = rememberUpdatedState(durationProvider)
    val latestPaintEnabled = rememberUpdatedState(paintEnabled)
    // 隐藏期间只在普通数组里记录最新进度，不写 Compose 状态：每次写入都会触发语义树检查，
    // 落在展开动画帧上会掉帧。重新显示时立即把记录值写回，交接首帧不会闪回旧进度。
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
 * 显示当前播放位置。
 *
 * 只在整秒时刷新，并强制使用等宽数字，避免位数变化时整行文字左右移动。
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

/** 播放页进度条。拖动时以本地预览值为准，松手后才把位置写回播放器。 */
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
        // 展开完成后自左向右显示进度条。reveal 只在绘制阶段读取，逐帧只重画不重组；
        // 动画期间不订阅进度，避免滑块重组。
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
