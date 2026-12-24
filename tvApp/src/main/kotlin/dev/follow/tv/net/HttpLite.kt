package dev.follow.tv.net

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.Charset

/** HTTP 请求失败或链接无效时抛出，`message` 为面向用户的中文说明。 */
class HttpLiteException(message: String) : Exception(message)

/** 同步 HTTP 响应；非 2xx 状态同样通过该结构返回，不抛异常。 */
data class HttpLiteResponse(
    val code: Int,
    val body: String,
    val location: String?,
)

/**
 * 基于 [HttpURLConnection] 的最小 HTTP 客户端。
 *
 * 只覆盖 TV 端需要的 GET、JSON POST 与短链跳转解析，所有方法均为同步阻塞调用。
 * 默认使用桌面端 Chrome UA：音轨 CDN 会拒绝移动端 UA 并返回 403。
 */
// 不得使用高于 API14 的平台 API
// agents see: .agents/memories/codes/tv-API14与网络客户端.md#网络客户端与旧系统限制
object HttpLite {

    private val UTF8: Charset = Charset.forName("UTF-8")

    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val CONTENT_TYPE_JSON = "application/json; charset=utf-8"

    /** 发起 GET 请求；HTTP 错误状态照常返回响应，网络异常包装为 [HttpLiteException]。 */
    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 8000,
        readTimeoutMs: Int = 15000,
    ): HttpLiteResponse {
        requireHttpUrl(url)
        return try {
            val connection = prepare(url, headers, connectTimeoutMs, readTimeoutMs)
            try {
                connection.requestMethod = "GET"
                connection.instanceFollowRedirects = true
                connection.connect()
                val code = connection.responseCode
                val body = readBody(connection, code)
                HttpLiteResponse(code = code, body = body, location = connection.getHeaderField("Location"))
            } finally {
                connection.disconnect()
            }
        } catch (error: IOException) {
            throw HttpLiteException(describe(error))
        }
    }

    /** 以 JSON 正文发起 POST 请求；调用方未指定时附带 JSON 的 `Content-Type`。 */
    fun postJson(
        url: String,
        json: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 8000,
        readTimeoutMs: Int = 15000,
    ): HttpLiteResponse {
        requireHttpUrl(url)
        return try {
            val connection = prepare(url, headers, connectTimeoutMs, readTimeoutMs)
            try {
                connection.requestMethod = "POST"
                connection.doOutput = true
                if (headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
                    connection.setRequestProperty("Content-Type", CONTENT_TYPE_JSON)
                }
                connection.outputStream.use { output ->
                    output.write(json.toByteArray(UTF8))
                }
                val code = connection.responseCode
                val body = readBody(connection, code)
                HttpLiteResponse(code = code, body = body, location = connection.getHeaderField("Location"))
            } finally {
                connection.disconnect()
            }
        } catch (error: IOException) {
            throw HttpLiteException(describe(error))
        }
    }

    /**
     * 逐跳读取 `Location` 解析跳转，最多跟随 [maxHops] 次，返回最终地址。
     *
     * b23.tv 短链必须关闭自动跟随才能从响应头拿到下一跳地址。
     * 跳转目标不是 HTTP/HTTPS 时返回该目标地址；某一跳网络失败时返回已知的最后一个地址。
     */
    fun resolveRedirect(url: String, maxHops: Int = 5): String {
        val start = url.trim()
        if (start.isEmpty() || !isHttpUrl(start)) return start

        var current = start
        var hops = 0
        while (hops < maxHops) {
            var next: String? = null
            val connection = try {
                prepare(current, emptyMap(), 8000, 15000)
            } catch (error: Exception) {
                return current
            }
            try {
                connection.requestMethod = "GET"
                connection.instanceFollowRedirects = false
                connection.connect()
                val code = connection.responseCode
                if (isRedirectCode(code)) {
                    val location = connection.getHeaderField("Location")?.trim().orEmpty()
                    if (location.isNotEmpty()) {
                        val resolved = resolveLocation(current, location)
                        if (!isHttpUrl(resolved)) return resolved
                        next = resolved
                    }
                }
            } catch (error: Exception) {
                return current
            } finally {
                connection.disconnect()
            }
            current = next ?: return current
            hops++
        }
        return current
    }

    private fun prepare(
        url: String,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = connectTimeoutMs.coerceAtLeast(0)
        connection.readTimeout = readTimeoutMs.coerceAtLeast(0)
        connection.setRequestProperty("User-Agent", DEFAULT_USER_AGENT)
        for ((name, value) in headers) {
            connection.setRequestProperty(name, value)
        }
        return connection
    }

    private fun requireHttpUrl(url: String) {
        if (!isHttpUrl(url)) throw HttpLiteException("只支持 HTTP 或 HTTPS 链接")
    }

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    private fun isRedirectCode(code: Int): Boolean =
        code == 301 || code == 302 || code == 303 || code == 307 || code == 308

    private fun resolveLocation(baseUrl: String, location: String): String = try {
        URL(URL(baseUrl), location).toString()
    } catch (error: MalformedURLException) {
        location
    }

    private fun readBody(connection: HttpURLConnection, code: Int): String {
        val stream = openBodyStream(connection, code) ?: return ""
        return stream.use { input -> String(input.readBytes(), UTF8) }
    }

    private fun openBodyStream(connection: HttpURLConnection, code: Int): InputStream? {
        if (code == 204 || code == 304) return null
        if (code >= 400) {
            val errorStream = connection.errorStream
            if (errorStream != null) return errorStream
            return try {
                connection.inputStream
            } catch (error: IOException) {
                null
            }
        }
        return try {
            connection.inputStream
        } catch (error: IOException) {
            connection.errorStream ?: throw error
        }
    }

    private fun describe(error: IOException): String = when (error) {
        is SocketTimeoutException -> "网络请求超时"
        is MalformedURLException -> "链接格式无效"
        else -> "网络请求失败：${error.message ?: "未知原因"}"
    }
}
