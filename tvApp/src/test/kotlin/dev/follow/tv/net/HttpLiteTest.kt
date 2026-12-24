package dev.follow.tv.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class HttpLiteTest {

    @Test
    fun getReturnsStatusBodyAndSendsHeaders() {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        LocalHttpServer { request ->
            requests += request
            LocalResponse(200, """{"status":"ok"}""")
        }.use { server ->
            val response = HttpLite.get(
                url = "${server.baseUrl}/follow/info",
                headers = mapOf("X-Test-Token" to "abc"),
                connectTimeoutMs = 2_000,
                readTimeoutMs = 2_000,
            )
            assertEquals(200, response.code)
            assertEquals("""{"status":"ok"}""", response.body)
            assertNull(response.location)
            val request = requests.single()
            assertEquals("GET", request.method)
            assertEquals("/follow/info", request.path)
            assertEquals("abc", request.headers["x-test-token"])
        }
    }

    @Test
    fun postJsonSendsJsonBodyAndContentType() {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        LocalHttpServer { request ->
            requests += request
            LocalResponse(200, request.body)
        }.use { server ->
            val json = """{"version":1,"senderName":"手机","tracks":[{"title":"晴天"}]}"""
            val response = HttpLite.postJson(
                url = "${server.baseUrl}/follow/push",
                json = json,
                connectTimeoutMs = 2_000,
                readTimeoutMs = 2_000,
            )
            assertEquals(200, response.code)
            assertEquals(json, response.body)
            val request = requests.single()
            assertEquals("POST", request.method)
            assertEquals("/follow/push", request.path)
            assertEquals(json, request.body)
            assertEquals("application/json; charset=utf-8", request.headers["content-type"])
        }
    }

    @Test
    fun httpErrorStatusReturnsResponseWithoutException() {
        LocalHttpServer { request ->
            if (request.path == "/missing") {
                LocalResponse(404, """{"error":"not_found"}""")
            } else {
                LocalResponse(500, """{"error":"internal_error"}""")
            }
        }.use { server ->
            val notFound = HttpLite.get(
                url = "${server.baseUrl}/missing",
                connectTimeoutMs = 2_000,
                readTimeoutMs = 2_000,
            )
            assertEquals(404, notFound.code)
            assertEquals("""{"error":"not_found"}""", notFound.body)

            val failed = HttpLite.get(
                url = "${server.baseUrl}/boom",
                connectTimeoutMs = 2_000,
                readTimeoutMs = 2_000,
            )
            assertEquals(500, failed.code)
            assertEquals("""{"error":"internal_error"}""", failed.body)
        }
    }

    @Test
    fun nonHttpUrlThrowsHttpLiteException() {
        assertThrows(HttpLiteException::class.java) {
            HttpLite.get("ftp://example.com/file")
        }
        assertThrows(HttpLiteException::class.java) {
            HttpLite.postJson("file:///tmp/data", "{}")
        }
        assertThrows(HttpLiteException::class.java) {
            HttpLite.get("not-a-url")
        }
    }
}

private data class RecordedRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: String,
)

private data class LocalResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
)

private class LocalHttpServer(
    private val handler: (RecordedRequest) -> LocalResponse,
) : AutoCloseable {
    private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "http-lite-test-client").apply { isDaemon = true }
    }
    private val acceptThread = Thread({ acceptLoop() }, "http-lite-test-accept").apply {
        isDaemon = true
        start()
    }

    val baseUrl: String get() = "http://127.0.0.1:${serverSocket.localPort}"

    private fun acceptLoop() {
        while (!serverSocket.isClosed) {
            val socket = try {
                serverSocket.accept()
            } catch (_: SocketException) {
                break
            } catch (_: Exception) {
                if (serverSocket.isClosed) break
                continue
            }
            try {
                executor.execute {
                    socket.use { client ->
                        runCatching {
                            client.soTimeout = 2_000
                            val request = readRequest(client.getInputStream())
                            if (request != null) {
                                writeResponse(client, handler(request))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                runCatching { socket.close() }
            }
        }
    }

    private fun writeResponse(client: Socket, response: LocalResponse) {
        val bodyBytes = response.body.toByteArray(Charsets.UTF_8)
        val head = StringBuilder()
            .append("HTTP/1.1 ${response.status} ${reasonPhrase(response.status)}\r\n")
            .append("Content-Type: application/json; charset=utf-8\r\n")
            .append("Content-Length: ${bodyBytes.size}\r\n")
        for ((name, value) in response.headers) {
            head.append("$name: $value\r\n")
        }
        head.append("Connection: close\r\n\r\n")
        val output = client.getOutputStream()
        output.write(head.toString().toByteArray(Charsets.ISO_8859_1))
        output.write(bodyBytes)
        output.flush()
    }

    override fun close() {
        runCatching { serverSocket.close() }
        executor.shutdownNow()
        runCatching { acceptThread.join(1_000L) }
        runCatching { executor.awaitTermination(500L, TimeUnit.MILLISECONDS) }
    }
}

private fun readRequest(input: InputStream): RecordedRequest? {
    val headerBytes = ByteArrayOutputStream()
    var tail = 0
    while (true) {
        val next = input.read()
        if (next < 0) return null
        headerBytes.write(next)
        tail = (tail shl 8) or next
        if (tail == 0x0D0A0D0A) break
    }
    val headerText = String(headerBytes.toByteArray(), Charsets.ISO_8859_1)
    val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
    val requestLine = lines.firstOrNull() ?: return null
    val parts = requestLine.split(' ')
    if (parts.size < 2) return null
    val headers = HashMap<String, String>()
    for (line in lines.drop(1)) {
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        val name = line.substring(0, colon).trim().lowercase(Locale.US)
        headers[name] = line.substring(colon + 1).trim()
    }
    val length = headers["content-length"]?.toIntOrNull() ?: 0
    val bodyBytes = ByteArray(length)
    var readTotal = 0
    while (readTotal < length) {
        val read = input.read(bodyBytes, readTotal, length - readTotal)
        if (read < 0) break
        readTotal += read
    }
    val body = String(bodyBytes, 0, readTotal, Charsets.UTF_8)
    return RecordedRequest(
        method = parts[0],
        path = parts[1].substringBefore('?'),
        headers = headers,
        body = body,
    )
}

private fun reasonPhrase(status: Int): String = when (status) {
    200 -> "OK"
    404 -> "Not Found"
    500 -> "Internal Server Error"
    else -> "Status"
}
