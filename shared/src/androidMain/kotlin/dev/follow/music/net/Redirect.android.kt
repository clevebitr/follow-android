package dev.follow.music.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 短链逐跳解析。
 *
 * 关闭 OkHttp 的自动跟随，才能读到每一跳的 `Location`；
 * 最多跟六跳，遇到非重定向响应即停止，任何异常都退回原始地址。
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

/** 相对 `Location` 需要按当前地址补全，哔哩哔哩两种写法都出现过。 */
private fun resolve(current: String, location: String): String =
    runCatching {
        val base = current.toHttpUrlOrNull() ?: return@runCatching location
        base.resolve(location)?.toString() ?: location
    }.getOrDefault(location)

private val RedirectClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
}

private const val MAX_HOPS = 6
