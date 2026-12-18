package dev.follow.music.ui.lyrics

import dev.follow.music.core.FloatingLyricsMotion
import kotlin.math.max

/**
 * 逐词上浮的纯计算。
 *
 * 每个唱到的词只做轻微上浮，不包含放大、推挤和辉光等逐字符强调效果。
 */

/** 单个词上浮的最终高度（em）。 */
internal const val LyricWordFloatEm = 0.05f

private const val FloatMinDurationMs = 1000f

/**
 * 计算词的上浮高度，单位为 em，正数表示向上。
 *
 * 动画时长取词长与 1 秒的较大值；上浮曲线采用轻微欠阻尼的弹簧曲线，
 * 起步与结束时的速度均为零，避免词开始时位置突然跳动。背景人声的上浮幅度为两倍。
 */
internal fun wordFloatEm(
    wordStartMs: Long,
    wordEndMs: Long,
    positionMs: Long,
    isBacking: Boolean = false,
): Float {
    val durationMs = max(FloatMinDurationMs, (wordEndMs - wordStartMs).toFloat())
    val elapsedMs = (positionMs - wordStartMs).toFloat()
    if (elapsedMs <= 0f) return 0f
    // 按词长缩放弹簧时间，使长词的上浮过程更慢。
    val springMs = elapsedMs * FloatMinDurationMs / durationMs
    val eased = FloatingLyricsMotion.wordLift(springMs).coerceIn(0f, 1f)
    return LyricWordFloatEm * eased * if (isBacking) 2f else 1f
}
