package dev.follow.music.net

import dev.follow.music.core.AppLog
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.Executors

/**
 * OkHttp 请求日志拦截器。
 *
 * 用于不走 FollowHttp 的传输路径：短链跳转与播放器音频流。
 * 每次真实请求记录一条摘要，异常时记录异常说明，不读取也不改写正文。
 */
internal class NetworkLogInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val method = request.method
        val url = request.url.toString()
        val startedAtMs = NetworkLog.nowMs()
        return try {
            val response = chain.proceed(request)
            NetworkLog.result(method, url, response.code, startedAtMs)
            response
        } catch (error: Throwable) {
            NetworkLog.failure(method, url, error, startedAtMs)
            throw error
        }
    }
}

private val networkLogExecutor = Executors.newSingleThreadExecutor { task ->
    Thread(task, "network-log").apply { isDaemon = true }
}

internal actual fun writeNetworkLog(level: String, tag: String, message: String) {
    runCatching {
        networkLogExecutor.execute {
            if (level == "W") {
                AppLog.warn(tag, message)
            } else {
                AppLog.info(tag, message)
            }
        }
    }
}

/** 等待已排队的网络日志写入完成，清空日志前调用以避免旧条目在删除后补写回来。 */
internal fun flushNetworkLogs() {
    runCatching { networkLogExecutor.submit {}.get() }
}
