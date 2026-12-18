package dev.follow.music.net

import dev.follow.music.data.WebDavConfig
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import io.ktor.util.encodeBase64

// PROPFIND 需自建方法并带 Depth
// agents see: .agents/memories/codes/net-WebDavClient.md#方法与环境
/**
 * WebDAV 客户端，支持 PROPFIND 验证、GET 下载、PUT 上传与 MKCOL 创建目录。
 *
 * 认证使用 Basic，用户名与密码都为空时不发送认证头。
 * HTTP 地址是否允许由 [WebDavConfig] 决定。
 * 公开方法只在成功时返回，失败时抛出带中文说明的异常，由调用方转成界面提示。
 * 内部 HttpClient 会占用连接与线程，单次操作结束后必须调用 [close]。
 */
class WebDavClient(private val config: WebDavConfig) {

    // 重定向由本类手动处理，引擎不跟随；否则 PUT 与 PROPFIND 可能被改成 GET。
    private val http = HttpClient(httpEngine(followRedirects = false)) {
        expectSuccess = false
        install(NetworkLogPlugin)
        install(HttpTimeout) {
            requestTimeoutMillis = SYNC_TIMEOUT_MS
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            socketTimeoutMillis = SYNC_TIMEOUT_MS
        }
    }

    private val authorization: String? = when {
        config.userName.isBlank() && config.password.isBlank() -> null
        else -> "Basic " + "${config.userName}:${config.password}".encodeToByteArray().encodeBase64()
    }

    /** 释放底层连接，单次操作结束后必须调用。 */
    fun close() {
        http.close()
    }

    /** 验证地址与凭据，返回 200 或 207 视为可用，失败时抛出带说明的异常。 */
    suspend fun verify() {
        // PROPFIND 目录时地址带末尾斜杠，避免服务器返回 301 重定向。
        val response = send(PROPFIND, "${config.normalizedUrl}/", depth = "0")
        val code = response.status.value
        response.bodyAsText()

        when {
            code == UNAUTHORIZED || code == FORBIDDEN -> error("用户名或密码不正确")
            response.status.isSuccess() || code == MULTI_STATUS -> Unit
            code == CONFLICT -> error("服务器地址路径不存在（HTTP 409）")
            else -> error("服务器返回 HTTP $code")
        }
    }

    /**
     * 读取文件；不存在时返回 null。
     *
     * 坚果云对父目录不存在的 GET 返回 409 而不是 404，两种状态都视为远端没有数据。
     */
    suspend fun read(path: String): String? {
        val response = send(HttpMethod.Get, url(path))
        val code = response.status.value
        return when {
            response.status.isSuccess() -> response.bodyAsText()
            code == 404 || code == CONFLICT -> {
                response.bodyAsText()
                null
            }
            code == UNAUTHORIZED || code == FORBIDDEN -> {
                response.bodyAsText()
                error("认证失败，请检查用户名与密码")
            }
            else -> {
                response.bodyAsText()
                error("下载失败：HTTP $code")
            }
        }
    }

    /** 写入文件；父目录不存在时先创建目录再重试一次。 */
    suspend fun write(path: String, content: String) {
        var response = put(path, content)
        if (response.status.value == CONFLICT || response.status.value == NOT_FOUND) {
            response.bodyAsText()
            mkcol(parentOf(path))
            response = put(path, content)
        }

        val code = response.status.value
        response.bodyAsText()
        when {
            response.status.isSuccess() -> Unit
            code == UNAUTHORIZED || code == FORBIDDEN -> error("认证失败，请检查用户名与密码")
            code == CONFLICT -> error("服务器拒绝该路径（HTTP 409），请检查目录是否存在或有无写入权限")
            else -> error("上传失败：HTTP $code")
        }
    }

    private suspend fun put(path: String, content: String): HttpResponse = send(
        method = HttpMethod.Put,
        target = url(path),
        body = content,
        contentType = ContentType.Application.Json,
    )

    /**
     * 按路径逐级创建目录。
     *
     * 目录已存在时多数服务器返回 405，坚果云返回 409，两种都视为已存在；
     * 目录确实未建成时随后的 PUT 会报错，这里不提前判断失败。
     */
    private suspend fun mkcol(path: String) {
        val segments = path.trim('/').split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return

        var current = ""
        for (segment in segments) {
            current = if (current.isEmpty()) segment else "$current/$segment"
            val response = send(MKCOL, url(current))
            val code = response.status.value
            response.bodyAsText()
            when {
                response.status.isSuccess() || code == 405 || code == CONFLICT -> Unit
                code == UNAUTHORIZED || code == FORBIDDEN -> error("认证失败，请检查用户名与密码")
                else -> error("创建目录失败：HTTP $code")
            }
        }
    }

    /**
     * 发送请求并手动跟随重定向。
     *
     * 引擎对 PROPFIND、PUT 不保证跟随 301/302，且跟随可能改变方法；
     * 这里按原方法重放，最多重定向 [MAX_REDIRECTS] 次。
     */
    private suspend fun send(
        method: HttpMethod,
        target: String,
        body: String? = null,
        contentType: ContentType? = null,
        depth: String? = null,
    ): HttpResponse {
        var current = target
        repeat(MAX_REDIRECTS + 1) { hop ->
            val response = http.request(current) {
                this.method = method
                applyAuth()
                header(HttpHeaders.UserAgent, USER_AGENT)
                depth?.let { header("Depth", it) }
                // 显式使用 TextContent，把正文与 Content-Type 一起交给引擎，避免重复的头部。
                if (body != null) setBody(TextContent(body, contentType ?: ContentType.Text.Plain))
            }
            if (response.status.value in REDIRECT_CODES) {
                val location = response.headers[HttpHeaders.Location]
                response.bodyAsText()
                if (!location.isNullOrBlank() && hop < MAX_REDIRECTS) {
                    val next = resolveUrl(current, location)
                    ensureSafeRedirect(current, next)
                    current = next
                    return@repeat
                }
            }
            return response
        }
        error("重定向次数过多")
    }

    private fun url(path: String): String = if (path.isBlank()) {
        config.normalizedUrl
    } else {
        "${config.normalizedUrl}/${path.trim('/')}"
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyAuth() {
        authorization?.let { header(HttpHeaders.Authorization, it) }
    }

    private fun parentOf(path: String): String {
        val trimmed = path.trim('/')
        val index = trimmed.lastIndexOf('/')
        return if (index <= 0) "" else trimmed.substring(0, index)
    }

    /** 把 Location 解析成绝对地址，支持绝对、协议相对、以 / 开头的绝对路径与相对路径四种写法。 */
    private fun resolveUrl(base: String, location: String): String = when {
        location.startsWith("http://") || location.startsWith("https://") -> location
        location.startsWith("//") -> base.substringBefore("://") + ":" + location
        location.startsWith("/") -> originOf(base) + location
        else -> {
            val path = base.substringBefore('?').substringBefore('#')
            path.substringBeforeLast('/', originOf(path)) + "/" + location
        }
    }

    private fun originOf(url: String): String {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return url
        val pathStart = url.indexOf('/', schemeEnd + 3)
        return if (pathStart < 0) url else url.substring(0, pathStart)
    }

    /**
     * 只允许同主机重定向，且禁止 https 降级到 http。
     *
     * 每次重定向都会带上 Basic 凭据与待上传正文，跟随到其他主机或明文地址会泄露凭据。
     */
    private fun ensureSafeRedirect(from: String, to: String) {
        val fromScheme = schemeOf(from)
        val toScheme = schemeOf(to)
        val allowedScheme = toScheme == fromScheme || (fromScheme == "http" && toScheme == "https")
        if (hostOf(from) != hostOf(to) || !allowedScheme) {
            error("服务器重定向到了其他地址，已中止")
        }
    }

    private fun schemeOf(url: String): String = url.substringBefore("://", "").lowercase()

    private fun hostOf(url: String): String = url
        .substringAfter("://", "")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .substringAfterLast('@')
        .lowercase()

    private companion object {
        val PROPFIND = HttpMethod("PROPFIND")
        val MKCOL = HttpMethod("MKCOL")
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val NOT_FOUND = 404
        const val METHOD_NOT_ALLOWED = 405
        const val CONFLICT = 409
        const val MULTI_STATUS = 207
        const val SYNC_TIMEOUT_MS = 60_000L
        const val CONNECT_TIMEOUT_MS = 10_000L
        const val MAX_REDIRECTS = 3
        const val USER_AGENT = "Follow-Android"
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
