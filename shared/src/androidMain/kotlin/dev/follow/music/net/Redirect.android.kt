package dev.follow.music.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 短链的逐跳解析。
 *
 * 关闭 OkHttp 的自动跟随，才能读取每一跳的 `Location`；
 * 最多请求六次，遇到非重定向响应或缺少 `Location` 时停止，异常时返回当前地址。
 */
actual suspend fun resolveHttpRedirect(url: String): String = withContext(Dispatchers.IO) {
    var current = url

    repeat(MAX_HOPS) {
        val request = Request.Builder()
            .url(current)
            .header("User-Agent", FOLLOW_USER_AGENT)
            .header("Referer", "https://www.bilibili.com/")
            .get()
            .build()

        val next = runCatching {
            RedirectClient.newCall(request).execute().use { response ->
                if (!response.isRedirect) return@withContext current
                val location = response.header("Location") ?: return@withContext current
                resolve(current, location)
            }
        }.getOrNull() ?: return@withContext current

        if (next == current) return@withContext current
        current = next
    }

    current
}

/** 相对路径的 `Location` 需按当前地址补全；哔哩哔哩会返回相对和绝对两种写法。 */
private fun resolve(current: String, location: String): String =
    runCatching {
        val base = current.toHttpUrlOrNull() ?: return@runCatching location
        base.resolve(location)?.toString() ?: location
    }.getOrDefault(location)

private val RedirectClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .addInterceptor(NetworkLogInterceptor())
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
}

private const val MAX_HOPS = 6
