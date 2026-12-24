package dev.follow.tv.push

import dev.follow.tv.core.FollowDeviceInfo
import dev.follow.tv.core.LAN_PUSH_MAX_BODY_BYTES
import dev.follow.tv.core.LanPushPayload
import dev.follow.tv.core.LanPushTrack
import dev.follow.tv.core.encodeLanPushPayload
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

class HttpPushServerTest {

    private val deviceInfo = FollowDeviceInfo(
        id = "tv-test-01",
        name = "客厅电视",
        platform = "android_tv",
        protocolVersion = 1,
    )

    @Test
    fun infoEndpointReturnsDeviceInfoJson() {
        withServer { server, port ->
            assertEquals(port, server.port)
            assertTrue(port > 0)
            val response = request(port, "GET", "/follow/info")
            assertEquals(200, response.code)
            val json = JSONObject(response.body)
            assertEquals(deviceInfo.id, json.getString("id"))
            assertEquals(deviceInfo.name, json.getString("name"))
            assertEquals(deviceInfo.platform, json.getString("platform"))
            assertEquals(deviceInfo.protocolVersion, json.getInt("protocolVersion"))
        }
    }

    @Test
    fun pushEndpointPassesPayloadAndRemoteIp() {
        val received = AtomicReference<Pair<LanPushPayload, String>>()
        val payload = LanPushPayload(
            senderName = "手机",
            tracks = listOf(
                LanPushTrack(
                    title = "晴天",
                    artist = "周杰伦",
                    album = "叶惠美",
                    pageUrl = "https://www.bilibili.com/video/BV1xx",
                    bvid = "BV1xx",
                ),
            ),
        )
        withServer(onPush = { data, remoteIp ->
            received.set(data to remoteIp)
            true
        }) { _, port ->
            val response = request(port, "POST", "/follow/push", encodeLanPushPayload(payload))
            assertEquals(200, response.code)
            assertEquals("""{"status":"ok"}""", response.body)
            val recorded = received.get()
            assertTrue(recorded != null)
            assertEquals(payload, recorded!!.first)
            assertTrue(recorded.second.isNotBlank())
        }
    }

    @Test
    fun pushEndpointReturnsForbiddenWhenReceiveDisabled() {
        var invoked = false
        withServer(
            canReceive = { false },
            onPush = { _, _ ->
                invoked = true
                true
            },
        ) { _, port ->
            val response = request(port, "POST", "/follow/push", "")
            assertEquals(403, response.code)
            assertEquals("receive_disabled", JSONObject(response.body).getString("error"))
            assertFalse(invoked)
        }
    }

    @Test
    fun pushEndpointRejectsMalformedJson() {
        withServer { _, port ->
            val response = request(port, "POST", "/follow/push", """{"version":1,"tracks":[""")
            assertEquals(400, response.code)
            assertEquals("invalid_payload", JSONObject(response.body).getString("error"))
        }
    }

    @Test
    fun pushEndpointRejectsEmptyBody() {
        withServer { _, port ->
            val response = rawRequest(
                port,
                "POST /follow/push HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\n" +
                    "Content-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: 0\r\n" +
                    "Connection: close\r\n\r\n",
            )
            assertEquals(400, response.code)
            assertEquals("invalid_payload", JSONObject(response.body).getString("error"))
        }
    }

    @Test
    fun pushEndpointRejectsOversizedBody() {
        withServer { _, port ->
            val response = rawRequest(
                port,
                "POST /follow/push HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\n" +
                    "Content-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: ${LAN_PUSH_MAX_BODY_BYTES + 1}\r\n" +
                    "Connection: close\r\n\r\n",
            )
            assertEquals(413, response.code)
            assertEquals("payload_too_large", JSONObject(response.body).getString("error"))
        }
    }

    @Test
    fun pushEndpointReturnsTooManyRequestsWhenQueueRejects() {
        val payload = LanPushPayload(
            senderName = "手机",
            tracks = listOf(LanPushTrack(title = "稻香", artist = "周杰伦")),
        )
        withServer(onPush = { _, _ -> false }) { _, port ->
            val response = request(port, "POST", "/follow/push", encodeLanPushPayload(payload))
            assertEquals(429, response.code)
            assertEquals("queue_full", JSONObject(response.body).getString("error"))
        }
    }

    @Test
    fun unknownPathReturnsNotFound() {
        withServer { _, port ->
            val response = request(port, "GET", "/follow/unknown")
            assertEquals(404, response.code)
            assertEquals("not_found", JSONObject(response.body).getString("error"))
        }
    }

    @Test
    fun getOnPushEndpointReturnsMethodNotAllowed() {
        withServer { _, port ->
            val response = request(port, "GET", "/follow/push")
            assertEquals(405, response.code)
            assertEquals("method_not_allowed", JSONObject(response.body).getString("error"))
        }
    }

    @Test
    fun postOnInfoEndpointReturnsMethodNotAllowed() {
        withServer { _, port ->
            val response = request(port, "POST", "/follow/info", "{}")
            assertEquals(405, response.code)
            assertEquals("method_not_allowed", JSONObject(response.body).getString("error"))
        }
    }

    private fun <T> withServer(
        canReceive: () -> Boolean = { true },
        onPush: (LanPushPayload, String) -> Boolean = { _, _ -> true },
        block: (HttpPushServer, Int) -> T,
    ): T {
        val server = HttpPushServer(
            deviceInfo = { deviceInfo },
            canReceive = canReceive,
            onPush = onPush,
        )
        val preferredPort = ServerSocket(0).use { it.localPort }
        val port = server.start(preferredPort)
        try {
            return block(server, port)
        } finally {
            server.stop()
        }
    }

    private fun request(port: Int, method: String, path: String, body: String? = null): HttpResponse {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 2_000
            connection.readTimeout = 3_000
            connection.useCaches = false
            if (method == "POST") {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { output ->
                    output.write((body ?: "").toByteArray(Charsets.UTF_8))
                }
            }
            val code = connection.responseCode
            val stream = if (code >= 400) {
                connection.errorStream ?: runCatching { connection.inputStream }.getOrNull()
            } else {
                connection.inputStream
            }
            val text = stream?.use { String(it.readBytes(), Charsets.UTF_8) }.orEmpty()
            return HttpResponse(code, text)
        } finally {
            connection.disconnect()
        }
    }

    private fun rawRequest(port: Int, headText: String): HttpResponse {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 3_000
            socket.getOutputStream().write(headText.toByteArray(Charsets.ISO_8859_1))
            socket.getOutputStream().flush()
            val text = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
            val headerEnd = text.indexOf("\r\n\r\n")
            val head = if (headerEnd >= 0) text.substring(0, headerEnd) else text
            val body = if (headerEnd >= 0) text.substring(headerEnd + 4) else ""
            val status = head.lineSequence().first().split(' ')[1].toInt()
            return HttpResponse(status, body)
        }
    }

    private data class HttpResponse(val code: Int, val body: String)
}
