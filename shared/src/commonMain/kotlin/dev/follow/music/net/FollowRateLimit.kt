package dev.follow.music.net

import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

// 按域名节流，避免密集请求触发对方风控
// agents see: .agents/memories/codes/net-FollowRateLimit.md#节流规则与参数
/**
 * 单个域名的请求节流器。
 *
 * 两个维度同时生效：相邻请求的启动间隔不小于 [minIntervalMs]，
 * 同时进行中的请求数不超过 [maxConcurrency]。
 * 间隔用「下一个可用时间点」实现，多个协程排队时各自拿到不同的时间点，
 * 不会出现同时唤醒后一起发请求的情况。
 */
internal class HostLimiter(
    private val minIntervalMs: Long,
    maxConcurrency: Int,
) {
    private val gate = Mutex()
    private val permits = Semaphore(maxConcurrency)
    private var nextSlotAtMs = 0L

    suspend fun <T> run(block: suspend () -> T): T = permits.withPermit {
        val waitMs = gate.withLock {
            val now = nowMs()
            val wait = (nextSlotAtMs - now).coerceAtLeast(0L)
            nextSlotAtMs = maxOf(now, nextSlotAtMs) + minIntervalMs
            wait
        }
        if (waitMs > 0L) delay(waitMs)
        block()
    }

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
}

/**
 * 各域名的节流参数。
 *
 * 音乐平台的接口对短时间内的高频访问敏感，网易云与哔哩哔哩的间隔放宽；
 * 其他域名只用默认值，避免影响普通接口的响应速度。
 */
internal object FollowRateLimits {

    private const val DEFAULT_INTERVAL_MS = 50L
    private const val DEFAULT_CONCURRENCY = 4

    private val limiters = mutableMapOf<String, HostLimiter>()

    fun limiterFor(host: String): HostLimiter = synchronized(limiters) {
        limiters.getOrPut(host) {
            when {
                host.endsWith("music.163.com") -> HostLimiter(minIntervalMs = 200L, maxConcurrency = 2)
                host.endsWith("bilibili.com") || host.endsWith("bilivideo.com") ->
                    HostLimiter(minIntervalMs = 250L, maxConcurrency = 2)
                host.endsWith("qq.com") -> HostLimiter(minIntervalMs = 200L, maxConcurrency = 2)
                else -> HostLimiter(DEFAULT_INTERVAL_MS, DEFAULT_CONCURRENCY)
            }
        }
    }
}

/** 挂在 [FollowHttp] 上的节流插件：每个请求按目标域名排队。 */
internal val FollowRateLimitPlugin = createClientPlugin("FollowRateLimit") {
    on(Send) { request ->
        val limiter = FollowRateLimits.limiterFor(request.url.host)
        limiter.run { proceed(request) }
    }
}
