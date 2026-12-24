package dev.follow.tv.push

import dev.follow.tv.core.FollowDeviceInfo
import dev.follow.tv.core.LAN_PUSH_MAX_BODY_BYTES
import dev.follow.tv.core.LanPushPayload
import dev.follow.tv.core.decodeLanPushPayload
import dev.follow.tv.core.encodeFollowDeviceInfo
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit

private const val DEFAULT_PORT = 47831
private const val PORT_ATTEMPTS = 10
internal const val HTTP_MAX_HEADER_BYTES = 16 * 1024
private const val CLIENT_READ_TIMEOUT_MS = 5_000
private const val READ_BUFFER_BYTES = 16 * 1024
private val HTTP_UTF8: Charset = Charset.forName("UTF-8")
private val HTTP_LATIN1: Charset = Charset.forName("ISO-8859-1")

private const val BODY_OK = "{\"status\":\"ok\"}"
private const val BODY_RECEIVE_DISABLED = "{\"error\":\"receive_disabled\"}"
private const val BODY_PAYLOAD_TOO_LARGE = "{\"error\":\"payload_too_large\"}"
private const val BODY_INVALID_PAYLOAD = "{\"error\":\"invalid_payload\"}"
private const val BODY_QUEUE_FULL = "{\"error\":\"queue_full\"}"
private const val BODY_BAD_REQUEST = "{\"error\":\"bad_request\"}"
private const val BODY_NOT_FOUND = "{\"error\":\"not_found\"}"
private const val BODY_METHOD_NOT_ALLOWED = "{\"error\":\"method_not_allowed\"}"
private const val BODY_INTERNAL_ERROR = "{\"error\":\"internal_error\"}"

/**
 * TV 端局域网推送 HTTP 服务。
 *
 * 只使用 `ServerSocket` 与普通线程，提供 `/follow/info` 与 `/follow/push` 两个端点；
 * 端口从 [start] 的起始值依次尝试 10 个，全部占用时抛出 [IllegalStateException]。
 */
// 手写 ServerSocket 的推送端点
// agents see: .agents/memories/codes/tv-mDNS响应器与HTTP服务.md#推送服务与状态码
class HttpPushServer(
    private val deviceInfo: () -> FollowDeviceInfo,
    private val canReceive: () -> Boolean,
    private val onPush: (LanPushPayload, String) -> Boolean,
) {
    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var executor: ExecutorService? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var boundPort: Int = 0

    private val clients = ConcurrentHashMap<Socket, Boolean>()

    val port: Int
        get() = boundPort

    /** 绑定起始端口并启动接入线程，返回实际监听端口。 */
    @Synchronized
    fun start(preferredPort: Int = DEFAULT_PORT): Int {
        serverSocket?.let { return boundPort }
        var lastError: Throwable? = null
        for (candidate in preferredPort until preferredPort + PORT_ATTEMPTS) {
            var createdServer: ServerSocket? = null
            var createdPool: ExecutorService? = null
            try {
                val server = ServerSocket()
                createdServer = server
                server.setReuseAddress(true)
                server.bind(InetSocketAddress("0.0.0.0", candidate), 32)
                val factory = ThreadFactory { runnable ->
                    Thread(runnable, "follow-http-client").apply { isDaemon = true }
                }
                val pool = Executors.newCachedThreadPool(factory)
                createdPool = pool
                val actualPort = server.localPort
                val thread = Thread({ acceptLoop(server, pool) }, "follow-http-accept")
                thread.isDaemon = true
                thread.start()
                serverSocket = server
                executor = pool
                acceptThread = thread
                boundPort = actualPort
                return actualPort
            } catch (error: Exception) {
                lastError = error
                runCatching { createdPool?.shutdownNow() }
                runCatching { createdServer?.close() }
            }
        }
        throw IllegalStateException("推送服务启动失败：连续 $PORT_ATTEMPTS 个端口均不可用", lastError)
    }

    /** 停止监听、关闭所有活动连接与线程池。 */
    @Synchronized
    fun stop() {
        val server = serverSocket
        val pool = executor
        val thread = acceptThread
        serverSocket = null
        executor = null
        acceptThread = null
        boundPort = 0
        runCatching { server?.close() }
        for (client in clients.keys.toList()) runCatching { client.close() }
        clients.clear()
        runCatching { pool?.shutdownNow() }
        if (thread != null && thread !== Thread.currentThread()) runCatching { thread.join(1500L) }
        if (pool != null) runCatching { pool.awaitTermination(500L, TimeUnit.MILLISECONDS) }
    }

    private fun acceptLoop(server: ServerSocket, pool: ExecutorService) {
        while (!server.isClosed && !pool.isShutdown) {
            val client = try {
                server.accept()
            } catch (_: Exception) {
                if (server.isClosed || pool.isShutdown) break
                continue
            }
            clients[client] = true
            try {
                pool.execute {
                    try {
                        handleClient(client)
                    } finally {
                        clients.remove(client)
                    }
                }
            } catch (_: Exception) {
                clients.remove(client)
                runCatching { client.close() }
                if (pool.isShutdown) break
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            runCatching { client.setSoTimeout(CLIENT_READ_TIMEOUT_MS) }
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            val head = readRequestHead(input, HTTP_MAX_HEADER_BYTES)
            if (head == null) {
                respondJson(output, 400, BODY_BAD_REQUEST)
                return
            }
            when {
                head.method != "GET" && head.method != "POST" ->
                    respondJson(output, 405, BODY_METHOD_NOT_ALLOWED)
                head.path == "/follow/info" -> handleInfo(output, head)
                head.path == "/follow/push" -> handlePush(client, input, output, head)
                else -> respondJson(output, 404, BODY_NOT_FOUND)
            }
        } catch (_: Exception) {
            // 单个连接的读写异常不影响接入线程与其他连接
        } finally {
            runCatching { client.close() }
        }
    }

    private fun handleInfo(output: OutputStream, head: HttpRequestHead) {
        if (head.method != "GET") {
            respondJson(output, 405, BODY_METHOD_NOT_ALLOWED)
            return
        }
        val body = try {
            encodeFollowDeviceInfo(deviceInfo())
        } catch (_: Exception) {
            respondJson(output, 500, BODY_INTERNAL_ERROR)
            return
        }
        respondJson(output, 200, body)
    }

    private fun handlePush(client: Socket, input: InputStream, output: OutputStream, head: HttpRequestHead) {
        if (head.method != "POST") {
            respondJson(output, 405, BODY_METHOD_NOT_ALLOWED)
            return
        }
        val allowed = try {
            canReceive()
        } catch (_: Exception) {
            respondJson(output, 500, BODY_INTERNAL_ERROR)
            return
        }
        if (!allowed) {
            respondJson(output, 403, BODY_RECEIVE_DISABLED)
            return
        }
        when (val result = readRequestBody(input, head.headers, LAN_PUSH_MAX_BODY_BYTES)) {
            HttpBodyReadResult.TooLarge -> respondJson(output, 413, BODY_PAYLOAD_TOO_LARGE)
            HttpBodyReadResult.Malformed -> respondJson(output, 400, BODY_BAD_REQUEST)
            is HttpBodyReadResult.Success -> {
                val text = String(result.bytes, 0, result.bytes.size, HTTP_UTF8)
                val payload = decodeLanPushPayload(text)
                if (payload == null) {
                    respondJson(output, 400, BODY_INVALID_PAYLOAD)
                    return
                }
                val remoteIp = runCatching { client.inetAddress?.hostAddress ?: "" }.getOrDefault("")
                val accepted = try {
                    onPush(payload, remoteIp)
                } catch (_: Exception) {
                    respondJson(output, 500, BODY_INTERNAL_ERROR)
                    return
                }
                if (accepted) {
                    respondJson(output, 200, BODY_OK)
                } else {
                    respondJson(output, 429, BODY_QUEUE_FULL)
                }
            }
        }
    }

    private fun respondJson(output: OutputStream, status: Int, body: String) {
        val bytes = body.toByteArray(HTTP_UTF8)
        val header = "HTTP/1.1 $status ${reasonPhrase(status)}\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n" +
            "\r\n"
        val headerBytes = header.toByteArray(HTTP_UTF8)
        output.write(headerBytes)
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    private fun reasonPhrase(status: Int): String = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        413 -> "Payload Too Large"
        429 -> "Too Many Requests"
        else -> "Internal Server Error"
    }
}

internal data class ParsedHttpRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: ByteArray,
)

internal sealed class HttpRequestParseResult {
    data class Success(val request: ParsedHttpRequest) : HttpRequestParseResult()
    object TooLarge : HttpRequestParseResult()
    object Malformed : HttpRequestParseResult()
}

/** 解析一次 HTTP 请求，供单元测试直接验证头、路径与请求体上限处理。 */
internal fun parseRequest(
    input: InputStream,
    maxBodyBytes: Int = LAN_PUSH_MAX_BODY_BYTES,
    maxHeaderBytes: Int = HTTP_MAX_HEADER_BYTES,
): HttpRequestParseResult {
    val head = readRequestHead(input, maxHeaderBytes) ?: return HttpRequestParseResult.Malformed
    if (head.method != "POST") {
        return HttpRequestParseResult.Success(
            ParsedHttpRequest(head.method, head.path, head.headers, ByteArray(0))
        )
    }
    return when (val result = readRequestBody(input, head.headers, maxBodyBytes)) {
        is HttpBodyReadResult.Success -> HttpRequestParseResult.Success(
            ParsedHttpRequest(head.method, head.path, head.headers, result.bytes)
        )
        HttpBodyReadResult.TooLarge -> HttpRequestParseResult.TooLarge
        HttpBodyReadResult.Malformed -> HttpRequestParseResult.Malformed
    }
}

private data class HttpRequestHead(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
)

private sealed class HttpBodyReadResult {
    class Success(val bytes: ByteArray) : HttpBodyReadResult()
    object TooLarge : HttpBodyReadResult()
    object Malformed : HttpBodyReadResult()
}

private fun readRequestHead(input: InputStream, maxHeaderBytes: Int): HttpRequestHead? {
    val headerBytes = ByteArrayOutputStream()
    var prev1 = -1
    var prev2 = -1
    var prev3 = -1
    var complete = false
    while (!complete) {
        val next = input.read()
        if (next < 0) return null
        headerBytes.write(next)
        if (headerBytes.size() > maxHeaderBytes) return null
        if (next == '\n'.code) {
            val crlfcrlf = prev1 == '\r'.code && prev2 == '\n'.code && prev3 == '\r'.code
            if (crlfcrlf || prev1 == '\n'.code) complete = true
        }
        prev3 = prev2
        prev2 = prev1
        prev1 = next
    }
    val text = String(headerBytes.toByteArray(), HTTP_LATIN1)
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val requestLine = lines.firstOrNull()?.trim().orEmpty()
    if (requestLine.isEmpty()) return null
    val parts = requestLine.split(' ', '\t').filter { it.isNotEmpty() }
    if (parts.size < 3) return null
    val method = parts[0].uppercase(Locale.US)
    val target = parts[1]
    if (!target.startsWith("/")) return null
    if (!parts[2].startsWith("HTTP/")) return null
    val path = target.substringBefore('?').ifEmpty { "/" }
    val headers = HashMap<String, String>()
    for (index in 1 until lines.size) {
        val line = lines[index]
        if (line.isEmpty()) continue
        val colon = line.indexOf(':')
        if (colon <= 0) return null
        val name = line.substring(0, colon).trim().lowercase(Locale.US)
        if (name.isEmpty()) return null
        headers[name] = line.substring(colon + 1).trim()
    }
    return HttpRequestHead(method, path, headers)
}

private fun readRequestBody(
    input: InputStream,
    headers: Map<String, String>,
    maxBodyBytes: Int,
): HttpBodyReadResult {
    val declaredHeader = headers["content-length"]
    if (declaredHeader != null) {
        val declared = declaredHeader.trim().toLongOrNull()
        if (declared == null || declared < 0L) return HttpBodyReadResult.Malformed
        if (declared > maxBodyBytes.toLong()) return HttpBodyReadResult.TooLarge
        return readFixedBody(input, declared.toInt())
    }
    return readBodyUntilEof(input, maxBodyBytes)
}

private fun readFixedBody(input: InputStream, count: Int): HttpBodyReadResult {
    val output = ByteArrayOutputStream(count)
    val buffer = ByteArray(READ_BUFFER_BYTES)
    var remaining = count
    while (remaining > 0) {
        val read = input.read(buffer, 0, minOf(buffer.size, remaining))
        if (read < 0) return HttpBodyReadResult.Malformed
        if (read == 0) continue
        output.write(buffer, 0, read)
        remaining -= read
    }
    return HttpBodyReadResult.Success(output.toByteArray())
}

private fun readBodyUntilEof(input: InputStream, maxBodyBytes: Int): HttpBodyReadResult {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(READ_BUFFER_BYTES)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        total += read
        if (total > maxBodyBytes) return HttpBodyReadResult.TooLarge
        output.write(buffer, 0, read)
    }
    return HttpBodyReadResult.Success(output.toByteArray())
}
