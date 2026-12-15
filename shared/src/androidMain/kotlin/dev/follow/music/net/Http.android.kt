package dev.follow.music.net

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

/**
 * Android 侧使用 OkHttp 引擎：默认跟随重定向，短链 b23.tv 的跳转无需额外处理。
 * 指定不跟随重定向时由调用方自行接管，避免非 GET 方法被引擎改写。
 */
actual fun httpEngine(followRedirects: Boolean): HttpClientEngine = OkHttp.create {
    config {
        followRedirects(followRedirects)
        followSslRedirects(followRedirects)
    }
}
