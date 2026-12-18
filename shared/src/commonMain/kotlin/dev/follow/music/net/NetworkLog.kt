package dev.follow.music.net

import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock

// 网络日志统一写入运行日志
// agents see: .agents/memories/codes/net-NetworkLog.md#统一出口与脱敏
/**
 * 网络请求日志的统一格式。
 *
 * 只记录方法、目标地址、状态码与耗时；目标地址去掉查询串与用户信息，
 * 避免音频直链签名、搜索词或 WebDAV 凭据进入日志。失败时另外记录异常说明。
 */
internal object NetworkLog {

    private const val TAG = "net"
    private const val MAX_TARGET_CHARS = 200

    fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    fun result(method: String, url: String, status: Int, startedAtMs: Long, tag: String = TAG) {
        val elapsed = (nowMs() - startedAtMs).coerceAtLeast(0L)
        val line = "$method ${target(url)} -> $status（${elapsed}ms）"
        if (status in 200..399) {
            writeNetworkLog("I", tag, line)
        } else {
            writeNetworkLog("W", tag, line)
        }
    }

    fun failure(method: String, url: String, error: Throwable, startedAtMs: Long, tag: String = TAG) {
        val elapsed = (nowMs() - startedAtMs).coerceAtLeast(0L)
        val detail = error.message?.takeIf { it.isNotBlank() } ?: error.toString()
        writeNetworkLog("W", tag, "$method ${target(url)} 失败：$detail（${elapsed}ms）")
    }

    /** 去掉查询串、片段与用户信息，保留协议、主机与路径。 */
    fun target(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val schemeEnd = clean.indexOf("://")
        val sanitized = if (schemeEnd < 0) {
            clean
        } else {
            val scheme = clean.substring(0, schemeEnd)
            val rest = clean.substring(schemeEnd + 3)
            val slash = rest.indexOf('/')
            val authority = if (slash >= 0) rest.substring(0, slash) else rest
            val path = if (slash >= 0) rest.substring(slash) else ""
            val host = authority.substringAfterLast('@')
            "$scheme://$host$path"
        }
        val fallback = sanitized.ifBlank { "(无地址)" }
        return if (fallback.length > MAX_TARGET_CHARS) fallback.take(MAX_TARGET_CHARS) + "..." else fallback
    }
}

/** 网络日志经平台日志队列写入文件，请求线程与主线程不做日志文件读写。 */
internal expect fun writeNetworkLog(level: String, tag: String, message: String)

/** 挂在 HttpClient 上的请求日志插件，覆盖业务接口、字幕、音频缓存下载与图片请求。 */
internal val NetworkLogPlugin = createClientPlugin("FollowNetworkLog") {
    on(Send) { request ->
        val method = request.method.value
        val url = request.url.toString()
        val startedAtMs = NetworkLog.nowMs()
        try {
            val call = proceed(request)
            NetworkLog.result(method, url, call.response.status.value, startedAtMs)
            call
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            NetworkLog.failure(method, url, error, startedAtMs)
            throw error
        }
    }
}
