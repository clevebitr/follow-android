package dev.follow.music.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.headers
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * 平台侧的 HTTP 引擎。
 *
 * 哔哩哔哩与歌词接口都只接受浏览器的 UA，且在同一会话内复用连接，因此客户端按引擎单例构造。
 *
 * [followRedirects] 为 false 时由调用方自行处理重定向：WebDAV 的 PROPFIND 与 PUT
 * 需要保留原方法，交给引擎跟随重定向可能被改成 GET。
 */
expect fun httpEngine(followRedirects: Boolean = true): HttpClientEngine

internal val FollowJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
}

// 移动端 UA 会被哔哩哔哩音轨 CDN 拒绝
// agents see: .agents/memories/codes/net-BilibiliApi.md#音轨CDN拒绝移动端UA
const val FOLLOW_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/131.0.0.0 Safari/537.36"

/** 网易云接口要求的来源页地址。 */
const val NETEASE_REFERER = "https://music.163.com/"

/** 哔哩哔哩接口与字幕请求使用的来源页地址。 */
const val BILIBILI_REFERER = "https://www.bilibili.com/"

/** 去掉响应外层偶发的 JSONP 回调包裹，只保留首尾大括号之间的内容。 */
internal fun stripJsonpWrapper(body: String): String {
    val start = body.indexOf('{')
    val end = body.lastIndexOf('}')
    return if (start >= 0 && end > start) body.substring(start, end + 1) else body
}

/**
 * 跟随一次短链接跳转，返回最终地址。
 *
 * 需要平台实现：Ktor 客户端会在引擎层自动跟随重定向，返回的响应仍指向原始短链接地址，
 * 无法从 `Location` 获取最终地址，因此这里绕过 Ktor，由平台 HTTP 客户端逐跳解析。
 */
expect suspend fun resolveHttpRedirect(url: String): String

/** 全应用共用的 HTTP 客户端；非成功状态码不抛异常，由调用方判断。 */
val FollowHttp: HttpClient by lazy {
    HttpClient(httpEngine()) {
        expectSuccess = false

        install(ContentNegotiation) {
            json(FollowJson)
        }

        // 所有请求在传输层记录摘要与失败，覆盖业务接口、下载、播放与图片
        // agents see: .agents/memories/codes/net-NetworkLog.md#统一出口与脱敏
        install(NetworkLogPlugin)

        // 同一域名的请求排队限速，避免密集访问触发风控
        // agents see: .agents/memories/codes/net-FollowRateLimit.md#节流规则与参数
        install(FollowRateLimitPlugin)

        // 被服务端限流或临时故障时退避重试，重试前先等一段时间再回到节流队列
        install(HttpRequestRetry) {
            retryOnServerErrors(maxRetries = 2)
            retryIf(maxRetries = 2) { _, response ->
                val code = response.status.value
                code == 429 || code == 503
            }
            exponentialDelay()
        }

        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 8_000
            socketTimeoutMillis = 15_000
        }

        defaultRequest {
            headers {
                append(HttpHeaders.UserAgent, FOLLOW_USER_AGENT)
            }
        }
    }
}
