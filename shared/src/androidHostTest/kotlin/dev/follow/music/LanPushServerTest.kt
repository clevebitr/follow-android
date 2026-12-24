package dev.follow.music

import dev.follow.music.core.FollowLanDeviceInfo
import dev.follow.music.core.LAN_PUSH_MAX_BODY_BYTES
import dev.follow.music.core.LanPushPayload
import dev.follow.music.core.LanPushTrack
import dev.follow.music.core.decodeLanPushPayload
import dev.follow.music.core.encodeLanPushPayload
import dev.follow.music.lan.ByteRangeResult
import dev.follow.music.lan.LanByteSource
import dev.follow.music.lan.LanMediaResponse
import dev.follow.music.lan.LanPushServer
import dev.follow.music.lan.dlnaDidlMetadata
import dev.follow.music.lan.parseByteRange
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LanPushProtocolTest {

    @Test
    fun parseByteRangeCoversCommonForms() {
        assertEquals(ByteRangeResult.Full, parseByteRange(null, 100L))
        assertEquals(ByteRangeResult.Full, parseByteRange("", 100L))
        assertEquals(ByteRangeResult.Partial(0L, 9L), parseByteRange("bytes=0-9", 100L))
        assertEquals(ByteRangeResult.Partial(90L, 99L), parseByteRange("bytes=90-", 100L))
        assertEquals(ByteRangeResult.Partial(90L, 99L), parseByteRange("bytes=-10", 100L))
        assertEquals(ByteRangeResult.Partial(0L, 99L), parseByteRange("bytes=0-200", 100L))
        assertEquals(ByteRangeResult.Unsatisfiable, parseByteRange("bytes=100-", 100L))
        assertEquals(ByteRangeResult.Unsatisfiable, parseByteRange("bytes=5-2", 100L))
        assertEquals(ByteRangeResult.Full, parseByteRange("items=0-1", 100L))
        assertEquals(ByteRangeResult.Full, parseByteRange("bytes=0-1,3-4", 100L))
        assertEquals(ByteRangeResult.Partial(0L, null), parseByteRange("bytes=0-", null))
    }

    @Test
    fun didlMetadataEscapesTextAndUrl() {
        val metadata = dlnaDidlMetadata(
            title = "A & B <Live>",
            artist = "\"Singer\"",
            mediaUrl = "http://192.168.1.2:47831/dlna/audio/abc?x=1&y=2",
            contentType = "audio/mp4",
        )
        assertTrue(metadata.contains("<dc:title>A &amp; B &lt;Live&gt;</dc:title>"))
        assertTrue(metadata.contains("<dc:creator>&quot;Singer&quot;</dc:creator>"))
        assertTrue(metadata.contains("abc?x=1&amp;y=2"))
        assertTrue(metadata.contains("http-get:*:audio/mp4:*"))
    }
}

class LanPushServerTest {

    @Test
    fun serverServesInfoPushAndMediaRange() = runBlocking {
        val port = freePort()
        var receiveEnabled = true
        var acceptPush = true
        val received = mutableListOf<LanPushPayload>()
        var mediaRangeHeader: String? = null
        val mediaBody = "hello".encodeToByteArray()

        val server = LanPushServer(
            deviceInfo = {
                FollowLanDeviceInfo(
                    id = "self-1",
                    name = "测试设备",
                    platform = "桌面端",
                )
            },
            canReceive = { receiveEnabled },
            onPush = { payload, _ ->
                if (!acceptPush) return@LanPushServer false
                received += payload
                true
            },
            openMedia = { token, rangeHeader ->
                mediaRangeHeader = rangeHeader
                if (token != "media-1") {
                    null
                } else {
                    LanMediaResponse(
                        status = if (rangeHeader == null) HttpStatusCode.OK else HttpStatusCode.PartialContent,
                        contentType = "audio/mpeg",
                        contentLength = mediaBody.size.toLong(),
                        contentRange = rangeHeader?.let { "bytes 0-4/5" },
                        body = bytesSource(mediaBody),
                    )
                }
            },
        )

        try {
            assertEquals(port, server.start(preferredPort = port))
            val base = "http://127.0.0.1:$port"

            val info = request("$base/follow/info", "GET", null, null)
            assertEquals(200, info.first)
            val infoText = info.second.decodeToString()
            assertTrue(infoText.contains("测试设备"))

            val payload = LanPushPayload(
                senderName = "手机",
                tracks = listOf(
                    LanPushTrack(
                        title = "晴天",
                        artist = "周杰伦",
                        pageUrl = "https://www.bilibili.com/video/BV1xx",
                        bvid = "BV1xx",
                    ),
                ),
            )
            val encoded = encodeLanPushPayload(payload)
            val push = request("$base/follow/push", "POST", encoded.encodeToByteArray(), "application/json")
            assertEquals(200, push.first)
            val got = received.single()
            assertEquals("手机", got.senderName)
            assertEquals("晴天", got.items.single().title)
            assertNotNull(decodeLanPushPayload(encoded))

            val invalid = request("$base/follow/push", "POST", "{}".encodeToByteArray(), "application/json")
            assertEquals(400, invalid.first)

            val tooLarge = request(
                "$base/follow/push",
                "POST",
                ByteArray(LAN_PUSH_MAX_BODY_BYTES + 1) { ' '.code.toByte() },
                "application/json",
            )
            assertEquals(413, tooLarge.first)

            acceptPush = false
            val queueFull = request("$base/follow/push", "POST", encoded.encodeToByteArray(), "application/json")
            assertEquals(429, queueFull.first)
            acceptPush = true

            receiveEnabled = false
            val forbidden = request("$base/follow/push", "POST", encoded.encodeToByteArray(), "application/json")
            assertEquals(403, forbidden.first)

            val media = request("$base/dlna/audio/media-1", "GET", null, null, "bytes=0-4")
            assertEquals(206, media.first)
            assertEquals("hello", media.second.decodeToString())
            assertEquals("bytes=0-4", mediaRangeHeader)

            val missing = request("$base/dlna/audio/unknown", "GET", null, null)
            assertEquals(404, missing.first)

            val head = request("$base/dlna/audio/media-1", "HEAD", null, null)
            assertEquals(200, head.first)
            assertEquals(0, head.second.size)
        } finally {
            server.stop()
        }
    }

    private fun bytesSource(bytes: ByteArray): LanByteSource = object : LanByteSource {
        private var offset = 0

        override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (this.offset >= bytes.size) return -1
            val count = minOf(length, bytes.size - this.offset)
            bytes.copyInto(buffer, offset, this.offset, this.offset + count)
            this.offset += count
            return count
        }

        override suspend fun close() = Unit
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun request(
        url: String,
        method: String,
        body: ByteArray?,
        contentType: String?,
        range: String? = null,
    ): Pair<Int, ByteArray> {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = method
            connection.connectTimeout = 3000
            connection.readTimeout = 3000
            if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
            if (range != null) connection.setRequestProperty("Range", range)
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val bytes = stream?.use { input ->
                val output = ByteArrayOutputStream()
                input.copyTo(output)
                output.toByteArray()
            } ?: ByteArray(0)
            code to bytes
        } finally {
            connection.disconnect()
        }
    }
}
