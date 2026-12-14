package dev.follow.music.net

import dev.follow.music.data.WebDavConfig
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.isSuccess
import io.ktor.util.encodeBase64

// PROPFIND 需要自建 HTTP 方法且必须带 Depth
// agents see: .agents/memories/codes/net-WebDavClient.md#方法与环境
/**
 * 极简 WebDAV 客户端。
 *
 * 只用到四个动作：PROPFIND 验证连接、GET 下载、PUT 上传、MKCOL 补建目录。
 * 认证用 Basic；匿名服务器可以不填用户名与密码。
 *
 * 全部方法只在成功时返回，失败一律抛出带中文说明的异常，由状态中枢转成界面提示。
 */
class WebDavClient(private val config: WebDavConfig) {

    private val http = HttpClient(httpEngine()) {
        expectSuccess = false
        install(HttpTimeout) {
            requestTimeoutMillis = SYNC_TIMEOUT_MS
            connectTimeoutMillis = 8_000
            socketTimeoutMillis = SYNC_TIMEOUT_MS
        }
    }

    private val authorization: String? = when {
        config.userName.isBlank() && config.password.isBlank() -> null
        else -> "Basic " + "${config.userName}:${config.password}".encodeToByteArray().encodeBase64()
    }

    /** 验证地址与凭据：拿到 207 或 200 即视为可用。 */
    suspend fun verify(): Result<Unit> = runCatching {
        val response = http.request(config.normalizedUrl) {
            method = PROPFIND
            header("Depth", "0")
            applyAuth()
        }

        when {
            response.status.value == 401 || response.status.value == 403 ->
                error("用户名或密码不正确")

            response.status.isSuccess() || response.status.value == MULTI_STATUS -> Unit
            else -> error("服务器返回 HTTP ${response.status.value}")
        }
    }

    /** 读取文件；不存在时返回 null。 */
    suspend fun read(path: String): String? {
        val response = http.request(url(path)) {
            method = HttpMethod.Get
            applyAuth()
        }

        return when {
            response.status.isSuccess() -> response.bodyAsText()
            response.status.value == 404 -> null
            response.status.value == 401 || response.status.value == 403 -> error("认证失败，无法下载")
            else -> error("下载失败：HTTP ${response.status.value}")
        }
    }

    /** 写入文件，父目录不存在时先建目录再重试一次。 */
    suspend fun write(path: String, content: String) {
        var response = put(path, content)
        if (response.status.value == 409 || response.status.value == 404) {
            mkcol(parentOf(path))
            response = put(path, content)
        }

        if (!response.status.isSuccess()) {
            error("上传失败：HTTP ${response.status.value}")
        }
    }

    private suspend fun put(path: String, content: String): HttpResponse = http.request(url(path)) {
        method = HttpMethod.Put
        applyAuth()
        header(HttpHeaders.ContentType, "application/json; charset=utf-8")
        setBody(content)
    }

    /** 建目录；多数服务器在目录已存在时返回 405，按成功处理。 */
    private suspend fun mkcol(path: String) {
        if (path.isBlank()) return
        val response = http.request(url(path)) {
            method = MKCOL
            applyAuth()
        }
        if (!response.status.isSuccess() && response.status.value != 405) {
            error("创建目录失败：HTTP ${response.status.value}")
        }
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

    private companion object {
        val PROPFIND = HttpMethod("PROPFIND")
        val MKCOL = HttpMethod("MKCOL")
        const val MULTI_STATUS = 207
        const val SYNC_TIMEOUT_MS = 20_000L
    }
}
