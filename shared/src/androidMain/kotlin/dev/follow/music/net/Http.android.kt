package dev.follow.music.net

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

/**
 * Android 侧使用 OkHttp 引擎，重定向跟随由 `followRedirects` 控制。
 * 启用时直接跟随短链 b23.tv 的跳转；关闭时由调用方自行处理，避免请求方法在重定向中被改写。
 */
actual fun httpEngine(followRedirects: Boolean): HttpClientEngine = OkHttp.create {
    config {
        followRedirects(followRedirects)
        followSslRedirects(followRedirects)
    }
}
