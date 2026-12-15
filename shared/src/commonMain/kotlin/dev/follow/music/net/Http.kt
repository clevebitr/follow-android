package dev.follow.music.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.headers
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * 平台侧的引擎。哔哩哔哩与歌词接口都只认浏览器的 UA，
 * 且都在同一次会话里复用连接，因此客户端按引擎单例构造。
 *
 * [followRedirects] 为 false 时由调用方自己处理重定向：WebDAV 的 PROPFIND 与 PUT
 * 需要保留原方法，交给引擎跟随可能被改成 GET。
 */
expect fun httpEngine(followRedirects: Boolean = true): HttpClientEngine

internal val FollowJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
}

const val FOLLOW_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0 Mobile Safari/537.36"

/**
 * 跟随一次短链跳转，返回最终地址。
 *
 * 必须有平台实现：Ktor 的客户端会在引擎层自动跟随重定向，
 * 之后拿到的响应仍指向原始短链地址，取不到 `Location` 里的真身，
 * 因此这里绕过 Ktor，直接由平台 HTTP 客户端逐跳解析。
 */
expect suspend fun resolveHttpRedirect(url: String): String

/** 全应用共用的 HTTP 客户端；不抛异常，状态码由调用方判断。 */
val FollowHttp: HttpClient by lazy {
    HttpClient(httpEngine()) {
        expectSuccess = false

        install(ContentNegotiation) {
            json(FollowJson)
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
