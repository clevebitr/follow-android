package dev.follow.music.ui.state

import kotlinx.coroutines.delay

// 批量任务连续出错就放慢节奏，连错到上限直接中止
// agents see: .agents/memories/codes/state-FollowBatchActions.md#批量节奏与中止
/**
 * 批量任务的请求节奏控制。
 *
 * 逐首串行执行时，单纯固定间隔挡不住接口已经开始限流的情况：
 * 每首仍然照发请求只会让限制持续更久。这里在每次失败后把间隔翻倍（有上限），
 * 成功一次即恢复基准间隔；连续失败达到上限说明多半在限流，调用方应中止任务。
 */
internal class BatchPacer(
    private val baseMs: Long,
    private val maxMs: Long = baseMs * MAX_BACKOFF_FACTOR,
) {
    private var currentMs = baseMs
    private var consecutiveFailures = 0
    private var lastFailure: String? = null

    /** 连续失败已达上限，应中止任务。 */
    val shouldAbort: Boolean get() = consecutiveFailures >= MAX_CONSECUTIVE_FAILURES

    /** 最后一次失败原因，中止时用它提示用户。 */
    val failureReason: String? get() = lastFailure

    /** 记录一首的处理结果；[success] 为 false 时才拉长间隔。 */
    fun record(success: Boolean, reason: String? = null) {
        if (success) {
            consecutiveFailures = 0
            currentMs = baseMs
            lastFailure = null
            return
        }
        consecutiveFailures++
        lastFailure = reason ?: lastFailure
        currentMs = (currentMs * 2).coerceAtMost(maxMs)
    }

    suspend fun pause() = delay(currentMs)

    private companion object {
        const val MAX_CONSECUTIVE_FAILURES = 5
        const val MAX_BACKOFF_FACTOR = 8L
    }
}
