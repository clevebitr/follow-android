package dev.follow.music.ui.lyrics

import dev.follow.music.core.FloatingLyricsMotion
import kotlin.math.max

/**
 * 逐词上浮的纯计算。
 *
 * 尾音逐字符强调（放大、推挤、辉光）已按用户要求移除，只保留每个唱到的词轻微上浮。
 */

/** 单个词上浮的最终高度（em）。 */
internal const val LyricWordFloatEm = 0.05f

private const val FloatMinDurationMs = 1000f

/**
 * 普通词的上浮高度（em，正数表示向上）。
 *
 * 时长取词长与 1 秒的较大值；位移走轻微欠阻尼的弹簧曲线而不是直线 ease-out，
 * 起步与到位两端都是零速度，不会在词开始时硬顶一下；背景人声幅度翻倍。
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
    // 按词长拉伸弹簧时钟，长词的位移铺得更慢。
    val springMs = elapsedMs * FloatMinDurationMs / durationMs
    val eased = FloatingLyricsMotion.wordLift(springMs).coerceIn(0f, 1f)
    return LyricWordFloatEm * eased * if (isBacking) 2f else 1f
}
