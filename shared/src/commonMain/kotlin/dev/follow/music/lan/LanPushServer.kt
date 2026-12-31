package dev.follow.music.lan

import dev.follow.music.core.AppLog
import dev.follow.music.core.FollowLanDeviceInfo
import dev.follow.music.core.LAN_LINK_MAX_BODY_BYTES
import dev.follow.music.core.LAN_PUSH_MAX_BODY_BYTES
import dev.follow.music.core.LanPushPayload
import dev.follow.music.core.decodeLanPushPayload
import dev.follow.music.core.encodeFollowLanDeviceInfo
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 局域网推送服务的默认端口；端口被占用时依次向后尝试。 */
const val LAN_PUSH_DEFAULT_PORT = 47831

private const val PORT_ATTEMPTS = 10

/**
 * 局域网推送、互联与 DLNA 媒体代理共用的内嵌 HTTP 服务。
 *
 * 提供三个入口：`/follow/info` 返回设备信息，`/follow/push` 接收推送载荷，
 * `/dlna/audio/{token}` 向 DLNA 渲染器代理音频流；`/follow/link/` 下的端点交由共享层处理器鉴权与处理。
 * 接收开关关闭时 `/follow/push` 返回 403；媒体令牌由投送方临时注册，不在服务内解析曲目。
 */
// 接收开关控制服务启停，DLNA 按需拉起媒体代理
// agents see: .agents/memories/codes/lan-LanPushServer.md#内嵌服务与范围响应
class LanPushServer(
    private val deviceInfo: () -> FollowLanDeviceInfo,
    private val canReceive: () -> Boolean,
    private val onPush: suspend (LanPushPayload, String) -> Boolean,
    private val openMedia: suspend (token: String, rangeHeader: String?) -> LanMediaResponse?,
    private val linkHandler: (suspend (LanLinkHttpRequest) -> LanLinkHttpResponse)? = null,
) {
    private var server: EmbeddedServer<*, *>? = null

    var port: Int = 0
        private set

    /** 启动服务；默认从 [preferredPort] 起尝试，全部被占用时抛出异常。 */
    suspend fun start(preferredPort: Int = LAN_PUSH_DEFAULT_PORT): Int {
        if (server != null) return port
        var lastError: Throwable? = null
        for (candidate in preferredPort until preferredPort + PORT_ATTEMPTS) {
            val instance = embeddedServer(CIO, port = candidate, host = "0.0.0.0") {
                module()
            }
            try {
                withContext(Dispatchers.IO) { instance.start(wait = false) }
                server = instance
                port = candidate
                return candidate
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                lastError = error
                runCatching { instance.stop(0, 0) }
            }
        }
        throw IllegalStateException("局域网服务端口不可用", lastError)
    }

    fun stop() {
        val current = server ?: return
        server = null
        port = 0
        runCatching { current.stop(100, 300) }
    }

    private fun Application.module() {
        routing {
            get("/follow/info") {
                call.respondText(
                    text = encodeFollowLanDeviceInfo(deviceInfo()),
                    contentType = ContentType.Application.Json,
                )
            }
            post("/follow/push") {
                if (!canReceive()) {
                    call.respondText(
                        text = "{\"error\":\"receive_disabled\"}",
                        contentType = ContentType.Application.Json,
                        status = HttpStatusCode.Forbidden,
                    )
                    return@post
                }
                val declared = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                if (declared != null && declared > LAN_PUSH_MAX_BODY_BYTES) {
                    call.respondText(
                        text = "{\"error\":\"payload_too_large\"}",
                        contentType = ContentType.Application.Json,
                        status = HttpStatusCode.PayloadTooLarge,
                    )
                    return@post
                }
                val text = readLimitedRequestBody(call)
                if (text == null) {
                    call.respondText(
                        text = "{\"error\":\"payload_too_large\"}",
                        contentType = ContentType.Application.Json,
                        status = HttpStatusCode.PayloadTooLarge,
                    )
                    return@post
                }
                val payload = decodeLanPushPayload(text)
                if (payload == null) {
                    call.respondText(
                        text = "{\"error\":\"invalid_payload\"}",
                        contentType = ContentType.Application.Json,
                        status = HttpStatusCode.BadRequest,
                    )
                    return@post
                }
                val remote = runCatching { call.request.origin.remoteHost }.getOrDefault("")
                if (!onPush(payload, remote)) {
                    call.respondText(
                        text = "{\"error\":\"queue_full\"}",
                        contentType = ContentType.Application.Json,
                        status = HttpStatusCode.TooManyRequests,
                    )
                    return@post
                }
                call.respondText(
                    text = "{\"status\":\"ok\"}",
                    contentType = ContentType.Application.Json,
                )
            }
            route("/dlna/audio/{token}") {
                get { handleMedia(call, includeBody = true) }
                head { handleMedia(call, includeBody = false) }
            }
            post("/follow/link/pair/request") { handleLink(call, "POST") }
            post("/follow/link/pair/accept") { handleLink(call, "POST") }
            get("/follow/link/state") { handleLink(call, "GET") }
            post("/follow/link/command") { handleLink(call, "POST") }
            post("/follow/link/push") { handleLink(call, "POST") }
            post("/follow/link/playlist") { handleLink(call, "POST") }
        }
    }

    private suspend fun handleLink(call: ApplicationCall, method: String) {
        val handler = linkHandler
        if (handler == null) {
            call.respond(HttpStatusCode.NotFound)
            return
        }
        val body = if (method == "GET") {
            ""
        } else {
            val declared = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (declared != null && declared > LAN_LINK_MAX_BODY_BYTES) {
                call.respondText(
                    text = "{\"error\":\"payload_too_large\"}",
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.PayloadTooLarge,
                )
                return
            }
            val text = readLimitedBody(call, LAN_LINK_MAX_BODY_BYTES)
            if (text == null) {
                call.respondText(
                    text = "{\"error\":\"payload_too_large\"}",
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.PayloadTooLarge,
                )
                return
            }
            text
        }
        val requestHeaders = call.request.headers
        val headers = requestHeaders.names().associate { name ->
            name.lowercase() to requestHeaders[name].orEmpty()
        }
        val remote = runCatching { call.request.origin.remoteHost }.getOrDefault("")
        val response = try {
            handler(
                LanLinkHttpRequest(
                    method = method,
                    path = call.request.path(),
                    headers = headers,
                    body = body,
                    remoteAddress = remote,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            AppLog.warn("lan", "局域网互联请求处理失败：${call.request.path()} / ${error.message}")
            LanLinkHttpResponse(500, "{\"error\":\"internal_error\"}")
        }
        call.respondText(
            text = response.body,
            contentType = ContentType.Application.Json,
            status = HttpStatusCode.fromValue(response.status),
        )
    }

    private suspend fun readLimitedRequestBody(call: ApplicationCall): String? =
        readLimitedBody(call, LAN_PUSH_MAX_BODY_BYTES)

    private suspend fun readLimitedBody(call: ApplicationCall, limitBytes: Int): String? {
        val channel = call.receiveChannel()
        val chunks = mutableListOf<ByteArray>()
        var total = 0
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = channel.readAvailable(buffer, 0, buffer.size)
            if (read == -1) break
            if (read <= 0) continue
            total += read
            if (total > limitBytes) return null
            chunks += buffer.copyOf(read)
        }
        val bytes = ByteArray(total)
        var offset = 0
        for (chunk in chunks) {
            chunk.copyInto(bytes, offset)
            offset += chunk.size
        }
        return bytes.decodeToString()
    }

    private suspend fun handleMedia(call: ApplicationCall, includeBody: Boolean) {
        val token = call.parameters["token"]?.takeIf { it.isNotBlank() }
        if (token == null) {
            call.respond(HttpStatusCode.NotFound)
            return
        }
        val rangeHeader = call.request.headers[HttpHeaders.Range]
        val media = runCatching { openMedia(token, rangeHeader) }.getOrNull()
        if (media == null) {
            call.respond(HttpStatusCode.NotFound)
            return
        }
        val contentType = runCatching { ContentType.parse(media.contentType) }
            .getOrElse { ContentType.Application.OctetStream }
        if (media.acceptRanges) {
            call.response.headers.append(HttpHeaders.AcceptRanges, "bytes")
        }
        media.contentRange?.let { call.response.headers.append(HttpHeaders.ContentRange, it) }

        val body = media.body
        if (!includeBody || body == null) {
            if (body != null) runCatching { body.close() }
            call.respond(object : OutgoingContent.NoContent() {
                override val status: HttpStatusCode = media.status
                override val contentType: ContentType = contentType
                override val contentLength: Long? = media.contentLength
            })
            return
        }

        try {
            call.respondBytesWriter(
                contentType = contentType,
                status = media.status,
                contentLength = media.contentLength,
            ) {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = body.read(buffer, 0, buffer.size)
                    if (read < 0) break
                    if (read > 0) writeFully(buffer, 0, read)
                }
            }
        } catch (error: Throwable) {
            AppLog.warn("lan", "DLNA 媒体代理中断：${call.request.path()} / ${error.message}")
            throw error
        } finally {
            runCatching { body.close() }
        }
    }
}
