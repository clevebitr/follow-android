package dev.follow.music.ui.lyrics

import dev.follow.music.core.FloatingLyricsMotion
import dev.follow.music.core.LyricLine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 前奏与间奏的等待圆点。
 *
 * 间隔识别与绘制曲线都是纯函数：排版层只负责把圆点放进歌词流，
 * 绘制层每帧按播放位置读取一次视觉状态，组合阶段不持有动画时钟。
 */

/** 一段没有歌词的空白：前奏在首行之前，间奏在相邻两行之间。 */
class LyricGap(
    val startMs: Long,
    val endMs: Long,
    /** 空白之后的区间下标；0 表示前奏。 */
    val beforeLine: Int,
) {
    val durationMs: Long get() = endMs - startMs

    val isIntro: Boolean get() = beforeLine == 0
}

/**
 * 空白短于这个时长时不显示圆点。
 *
 * 圆点的入场延迟为 500ms、退场占 1s，间隔更短时动画无法完整播放，还会挡住歌词。
 */
internal const val LYRIC_GAP_MIN_MS = 3_000L

/** 圆点直径与相邻圆点间距，单位为字号的倍数，随字号一起缩放。 */
internal const val INTERLUDE_DOT_DIAMETER_EM = 0.3f
internal const val INTERLUDE_DOT_GAP_EM = 0.18f

/** 圆点数量固定为三颗，与 Apple Music 的等待标记一致。 */
internal const val INTERLUDE_DOT_COUNT = 3

/** 圆点呼吸放大的最大倍率；布局需为放大后的圆点预留空间，避免被画布边缘裁掉。 */
internal const val INTERLUDE_DOTS_MAX_SCALE = 1.25f

/** 圆点块向右偏移的量，单位为字号的倍数，使圆点不紧贴行首边缘。 */
internal const val INTERLUDE_DOTS_LEADING_EM = 0.06f

/** 时间轴上的一段占用区间，分组后的主行与副行合并为一段。 */
internal class LyricSpan(val startMs: Long, val endMs: Long)

/**
 * 找出需要显示等待圆点的前奏与间奏。
 *
 * 只按时间轴上真实存在的空白判断：普通 LRC 的行尾紧接下一行行首，没有空白，
 * 因此不会产生圆点。零长度行不参与判断，避免圆点行与歌词行使用同一个起点。
 */
internal fun lyricGaps(lines: List<LyricLine>, minDurationMs: Long = LYRIC_GAP_MIN_MS): List<LyricGap> =
    lyricGapsForSpans(lines.map { LyricSpan(it.startMs, it.endMs) }, minDurationMs)

/** 按分组后的时间区间查找空白：[LyricGap.beforeLine] 是空白之后的组下标。 */
internal fun lyricGapsForSpans(spans: List<LyricSpan>, minDurationMs: Long = LYRIC_GAP_MIN_MS): List<LyricGap> {
    if (spans.isEmpty()) return emptyList()

    val gaps = mutableListOf<LyricGap>()

    val introEnd = spans.first().startMs
    if (introEnd >= minDurationMs) {
        gaps += LyricGap(startMs = 0L, endMs = introEnd, beforeLine = 0)
    }

    for (index in 0 until spans.lastIndex) {
        val span = spans[index]
        val nextStart = spans[index + 1].startMs
        val gapStart = maxOf(span.endMs, span.startMs)
        if (gapStart > span.startMs && nextStart - gapStart >= minDurationMs) {
            gaps += LyricGap(startMs = gapStart, endMs = nextStart, beforeLine = index + 1)
        }
    }

    return gaps
}

/** 圆点在某一时刻的视觉状态，每帧计算一次，不做补间。 */
internal class InterludeDotsFrame(
    val visible: Boolean,
    /** 容器整体不透明度，叠加在各圆点自身的不透明度之上。 */
    val opacity: Float,
    /** 容器缩放：主体阶段为呼吸动画，退场阶段先放大再收缩。 */
    val scale: Float,
    val dot0: Float,
    val dot1: Float,
    val dot2: Float,
)

private val HiddenDotsFrame = InterludeDotsFrame(
    visible = false,
    opacity = 0f,
    scale = 1f,
    dot0 = 0f,
    dot1 = 0f,
    dot2 = 0f,
)

/** 圆点动画的阶段时长：入场延迟、主体与两段退场。 */
private const val DotsEnterHoldMs = 500f
private const val DotsEnterFadeMs = 180f
private const val DotsStaggerMs = 80f
private const val DotsDotFadeMs = 750f

/** 三颗圆点依次亮起，第三颗在退场阶段补足剩余亮度。 */
private const val DotsTrailingMs = 750f

private const val DotsExitPhase1Ms = 750f
private const val DotsExitPhase2Ms = 250f
private const val DotsExitTotalMs = DotsExitPhase1Ms + DotsExitPhase2Ms
private const val DotsExitFadeMs = 250f

private const val DotsBreatheBasePeriodMs = 4_000f
private const val DotsBreatheMinScale = 0.4f

private const val DotsInactiveOpacity = 0.2f
private const val DotsActiveOpacity = 0.9f

/** 三颗圆点依次完全淡入所需时长：最后一颗的入场延迟加上单颗淡入时长。 */
private const val DotsEnterTotalMs =
    (INTERLUDE_DOT_COUNT - 1) * DotsStaggerMs + DotsDotFadeMs

/**
 * 间隔起点后 [elapsedMs] 毫秒时的圆点状态。
 *
 * 动画按间隔总时长编排：主体阶段三颗圆点依次点亮，并按间隔长度呼吸；
 * 间隔末尾的 1s 先放大再收缩淡出，在下一句开始时结束。
 * 间隔过短、放不下入场与退场动画时直接隐藏，不播放不完整的动画。
 */
internal fun interludeDotsFrame(
    elapsedMs: Long,
    durationMs: Long,
    isIntro: Boolean,
): InterludeDotsFrame {
    if (durationMs <= 0L) return HiddenDotsFrame

    val delayMs = if (isIntro) 0f else DotsEnterHoldMs
    val bodyMs = durationMs.toFloat() - delayMs - DotsExitTotalMs
    if (bodyMs < DotsEnterTotalMs) return HiddenDotsFrame

    val elapsed = elapsedMs.toFloat().coerceAtLeast(0f)
    val internalMs = elapsed - delayMs
    if (internalMs < 0f) return HiddenDotsFrame

    val bodyEndMs = delayMs + bodyMs
    val totalEndMs = bodyEndMs + DotsExitTotalMs
    if (elapsed >= totalEndMs) return HiddenDotsFrame

    val segmentMs = ((bodyMs + DotsTrailingMs) / INTERLUDE_DOT_COUNT).roundToInt().toFloat()
    val dot3DurationMs = (bodyMs - segmentMs * 2f).coerceAtLeast(0f)
    val dot3Target = if (segmentMs > 0f) (dot3DurationMs / segmentMs).coerceIn(0f, 1f) else 1f

    if (elapsed >= bodyEndMs) {
        val exitElapsed = elapsed - bodyEndMs
        val fadeT = ((exitElapsed - (DotsExitTotalMs - DotsExitFadeMs)) / DotsExitFadeMs)
            .coerceIn(0f, 1f)
        val opacity = dotsEnterOpacity(internalMs) * (1f - exitFadeEase(fadeT))

        val scale = if (exitElapsed < DotsExitPhase1Ms) {
            1f + exitPhase1Ease(exitElapsed / DotsExitPhase1Ms) * (INTERLUDE_DOTS_MAX_SCALE - 1f)
        } else {
            val phase2T = ((exitElapsed - DotsExitPhase1Ms) / DotsExitPhase2Ms).coerceIn(0f, 1f)
            INTERLUDE_DOTS_MAX_SCALE -
                exitPhase2Ease(phase2T) * (INTERLUDE_DOTS_MAX_SCALE - DotsBreatheMinScale)
        }

        val trailing = (exitElapsed / DotsTrailingMs).coerceIn(0f, 1f)
        val dot3Fraction = dot3Target + (1f - dot3Target) * trailing

        return InterludeDotsFrame(
            visible = true,
            opacity = opacity,
            scale = scale,
            dot0 = dotsOpacity(1f, 0, internalMs),
            dot1 = dotsOpacity(1f, 1, internalMs),
            dot2 = dotsOpacity(dot3Fraction, 2, internalMs),
        )
    }

    val opacity = dotsEnterOpacity(internalMs)

    val cycles = (bodyMs / DotsBreatheBasePeriodMs).toInt().coerceAtLeast(1)
    val breathePeriodMs = bodyMs / cycles
    val cycleT = (internalMs % breathePeriodMs) / breathePeriodMs
    val breath = breathingProgress(cycleT)
    val scale = if (breath <= 0.5f) {
        1f + (breath / 0.5f) * (INTERLUDE_DOTS_MAX_SCALE - 1f)
    } else {
        INTERLUDE_DOTS_MAX_SCALE - ((breath - 0.5f) / 0.5f) * (INTERLUDE_DOTS_MAX_SCALE - 1f)
    }

    return InterludeDotsFrame(
        visible = true,
        opacity = opacity,
        scale = scale,
        dot0 = dotsOpacity(lightingFraction(internalMs, 0f, segmentMs, 1f), 0, internalMs),
        dot1 = dotsOpacity(
            lightingFraction(internalMs, segmentMs, segmentMs, 1f),
            1,
            internalMs,
        ),
        dot2 = dotsOpacity(
            lightingFraction(internalMs, segmentMs * 2f, dot3DurationMs, dot3Target),
            2,
            internalMs,
        ),
    )
}

/** 单颗圆点的最终不透明度：点亮分数乘以该圆点的错峰入场系数。 */
private fun dotsOpacity(fraction: Float, index: Int, internalMs: Float): Float {
    val lit = DotsInactiveOpacity + (DotsActiveOpacity - DotsInactiveOpacity) * fraction.coerceIn(0f, 1f)
    val t = ((internalMs - index * DotsStaggerMs) / DotsDotFadeMs).coerceIn(0f, 1f)
    return lit * t * t
}

/** 容器入场淡入：前 180ms 从 0 升到 1。 */
private fun dotsEnterOpacity(internalMs: Float): Float =
    enterFadeEase((internalMs / DotsEnterFadeMs).coerceIn(0f, 1f))

/** 单颗圆点在 [startDelay] 之后、[durationMs] 之内点亮到 [target] 的分数。 */
private fun lightingFraction(
    internalMs: Float,
    startDelay: Float,
    durationMs: Float,
    target: Float,
): Float {
    if (internalMs <= startDelay || durationMs <= 0f) return 0f
    val t = ((internalMs - startDelay) / durationMs).coerceIn(0f, 1f)
    return lightingEase(t) * target
}

/**
 * 呼吸进度：在正弦周期上叠加偏置，使前半段上升更缓、后半段回落更快。
 */
private fun breathingProgress(t: Float): Float {
    if (t <= 0f) return 0f
    if (t >= 1f) return 1f
    val angle = 4.0 * PI * t
    val s = sin(angle)
    val c = cos(angle)
    return (t - 0.084 * s + 0.008 * (1.0 - c) + 0.0046 * s * (c - s)).toFloat()
}

private fun lightingEase(t: Float): Float =
    FloatingLyricsMotion.cubicBezierEase(t, 0.56f, 0.01f, 0.45f, 1f)

private fun enterFadeEase(t: Float): Float =
    FloatingLyricsMotion.cubicBezierEase(t, 0.59f, 0.02f, 0.07f, 1f)

private fun exitPhase1Ease(t: Float): Float =
    FloatingLyricsMotion.cubicBezierEase(t, 0.14f, 0.06f, 0.25f, 1f)

private fun exitPhase2Ease(t: Float): Float =
    FloatingLyricsMotion.cubicBezierEase(t, 0.29f, 0.03f, 1f, 0.38f)

private fun exitFadeEase(t: Float): Float =
    FloatingLyricsMotion.cubicBezierEase(t, 0.43f, 0.08f, 0.83f, 0.31f)
