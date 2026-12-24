package dev.follow.music

import dev.follow.music.core.LAN_LINK_AUTH_HEADER
import dev.follow.music.core.LAN_LINK_PIN_LENGTH
import dev.follow.music.core.LanPushTrack
import dev.follow.music.core.LinkCommand
import dev.follow.music.core.LinkCommandType
import dev.follow.music.core.LinkPairAccept
import dev.follow.music.core.LinkPairRequest
import dev.follow.music.core.LinkPlayback
import dev.follow.music.core.LinkPlaylistRequest
import dev.follow.music.core.LinkPlaylistResponse
import dev.follow.music.core.LinkPlaylistSummary
import dev.follow.music.core.LinkPushEnvelope
import dev.follow.music.core.LinkStateResponse
import dev.follow.music.core.LanPushPayload
import dev.follow.music.core.Playlist
import dev.follow.music.core.Track
import dev.follow.music.core.decodeLinkCommand
import dev.follow.music.core.decodeLinkPairAccept
import dev.follow.music.core.decodeLinkPairRequest
import dev.follow.music.core.decodeLinkPlaylistRequest
import dev.follow.music.core.decodeLinkPlaylistResponse
import dev.follow.music.core.decodeLinkPushEnvelope
import dev.follow.music.core.decodeLinkStateResponse
import dev.follow.music.core.encodeLinkCommand
import dev.follow.music.core.encodeLinkPairAccept
import dev.follow.music.core.encodeLinkPairRequest
import dev.follow.music.core.encodeLinkPlaylistRequest
import dev.follow.music.core.encodeLinkPlaylistResponse
import dev.follow.music.core.encodeLinkPushEnvelope
import dev.follow.music.core.encodeLinkStateResponse
import dev.follow.music.core.linkAuthHeaderValue
import dev.follow.music.core.linkKeyFor
import dev.follow.music.core.linkPairAcceptProof
import dev.follow.music.core.linkPairProof
import dev.follow.music.core.linkPlaylistSummaries
import dev.follow.music.core.parseLinkAuthHeader
import dev.follow.music.core.verifyLinkAuth
import dev.follow.music.lan.LanLinkHttpRequest
import dev.follow.music.lan.LanPushServer
import dev.follow.music.lan.MdnsWire
import dev.follow.music.lan.linkOk
import dev.follow.music.core.FollowLanDeviceInfo
import kotlinx.coroutines.runBlocking
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MdnsWireTest {

    @Test
    fun queryAndResponseRoundTrip() {
        val query = MdnsWire.buildQuery("_follow._tcp.local.", MdnsWire.TYPE_PTR)
        val parsedQuery = MdnsWire.parsePacket(query)
        assertNotNull(parsedQuery)
        assertTrue(!parsedQuery.isResponse)
        assertEquals(1, parsedQuery.questions.size)
        assertEquals("_follow._tcp.local.", parsedQuery.questions.single().name)
        assertEquals(MdnsWire.TYPE_PTR, parsedQuery.questions.single().type)

        val response = MdnsWire.buildResponse(
            listOf(
                MdnsWire.ptrRecord("_follow._tcp.local.", "follow-abc._follow._tcp.local."),
                MdnsWire.srvRecord("follow-abc._follow._tcp.local.", 47831, "follow-abc.local."),
                MdnsWire.txtRecord(
                    "follow-abc._follow._tcp.local.",
                    listOf(
                        "id" to "abc",
                        "name" to "手机",
                        "platform" to "Android",
                        "proto" to "1",
                        "link" to "1",
                    ),
                ),
                MdnsWire.aRecord("follow-abc.local.", byteArrayOf(192.toByte(), 168.toByte(), 124.toByte(), 1)),
            ),
        )
        val parsed = MdnsWire.parsePacket(response)
        assertNotNull(parsed)
        assertTrue(parsed.isResponse)
        assertEquals(4, parsed.records.size)
        val txt = parsed.records.first { it.type == MdnsWire.TYPE_TXT }
        assertEquals("手机", txt.txtEntries.toMap()["name"])
        assertEquals("1", txt.txtEntries.toMap()["link"])
        val srv = parsed.records.first { it.type == MdnsWire.TYPE_SRV }
        assertEquals(47831, srv.srvPort)
        assertEquals("follow-abc.local.", srv.srvTarget)
        val a = parsed.records.first { it.type == MdnsWire.TYPE_A }
        assertEquals("192.168.124.1", a.address)
    }
}

class LanLinkProtocolTest {

    @Test
    fun pairingProofAndKeyAgreeOnBothSides() {
        val requestId = "req-1"
        val code = "042817"
        val requester = "device-a"
        val responder = "device-b"
        val requestProof = linkPairProof(requestId, code, requester, responder)
        val acceptProof = linkPairAcceptProof(requestId, code, requester, responder)
        assertTrue(requestProof.length == 64)
        assertTrue(acceptProof.length == 64)
        assertTrue(requestProof != acceptProof)
        assertEquals(
            linkKeyFor(requestId, code, requester, responder),
            linkKeyFor(requestId, code, requester, responder),
        )
        assertTrue(
            linkKeyFor(requestId, code, requester, responder) !=
                linkKeyFor(requestId, "042818", requester, responder),
        )
    }

    @Test
    fun signedRequestVerifiesAndRejectsTampering() {
        val key = linkKeyFor("req-1", "123456", "device-a", "device-b")
        val now = 1_700_000_000_000L
        val header = linkAuthHeaderValue("device-a", key, "POST", "/follow/link/command", now, "{\"type\":\"toggle\"}")
        val parsed = parseLinkAuthHeader(header)
        assertNotNull(parsed)
        assertEquals("device-a", parsed.deviceId)
        assertEquals(now, parsed.timestampMs)
        assertNotNull(
            verifyLinkAuth(key, "POST", "/follow/link/command", header, "{\"type\":\"toggle\"}", now + 1000L),
        )
        assertNull(
            verifyLinkAuth(key, "POST", "/follow/link/command", header, "{\"type\":\"pause\"}", now + 1000L),
        )
        assertNull(
            verifyLinkAuth("0000", "POST", "/follow/link/command", header, "{\"type\":\"toggle\"}", now + 1000L),
        )
        assertNull(
            verifyLinkAuth(
                key,
                "POST",
                "/follow/link/command",
                header,
                "{\"type\":\"toggle\"}",
                now + 10 * 60_000L,
            ),
        )
        assertNull(verifyLinkAuth(key, "POST", "/follow/link/command", "bad-header", "", now))
    }

    @Test
    fun modelsRoundTripAndRejectInvalidValues() {
        val request = LinkPairRequest(
            requestId = "req-1",
            fromId = "device-a",
            fromName = "手机",
            fromPlatform = "Android",
            fromPort = 47831,
            proof = linkPairProof("req-1", "123456", "device-a", "device-b"),
        )
        assertEquals(request, decodeLinkPairRequest(encodeLinkPairRequest(request)))
        assertNull(decodeLinkPairRequest("""{"version":99,"requestId":"r","fromId":"a","proof":"x"}"""))
        assertNull(decodeLinkPairRequest(encodeLinkPairRequest(request.copy(proof = "short"))))

        val accept = LinkPairAccept(
            requestId = "req-1",
            fromId = "device-b",
            fromName = "电脑",
            fromPlatform = "Windows",
            fromPort = 47832,
            proof = linkPairAcceptProof("req-1", "123456", "device-a", "device-b"),
        )
        assertEquals(accept, decodeLinkPairAccept(encodeLinkPairAccept(accept)))

        val state = LinkStateResponse(
            deviceId = "device-a",
            deviceName = "手机",
            platform = "Android",
            playback = LinkPlayback(trackId = "BV1", title = "晴天", artist = "周杰伦", isPlaying = true, positionMs = 1200L),
            playlists = listOf(
                LinkPlaylistSummary(
                    id = "pl-1",
                    name = "通勤",
                    tracks = listOf(LanPushTrack(title = "晴天", artist = "周杰伦")),
                ),
            ),
        )
        assertEquals(state, decodeLinkStateResponse(encodeLinkStateResponse(state)))

        val command = LinkCommand(
            type = LinkCommandType.HANDOFF,
            positionMs = 4200L,
            handoff = LinkPlayback(trackId = "BV1", title = "晴天", positionMs = 4200L),
        )
        assertEquals(command, decodeLinkCommand(encodeLinkCommand(command)))
        assertNull(decodeLinkCommand("""{"version":1,"type":"unknown"}"""))

        val envelope = LinkPushEnvelope(
            payload = LanPushPayload(
                senderName = "手机",
                tracks = listOf(LanPushTrack(title = "晴天", artist = "周杰伦")),
            ),
        )
        assertEquals(envelope, decodeLinkPushEnvelope(encodeLinkPushEnvelope(envelope)))

        val playlistRequest = LinkPlaylistRequest(playlistId = "pl-1")
        assertEquals(playlistRequest, decodeLinkPlaylistRequest(encodeLinkPlaylistRequest(playlistRequest)))
        val playlistResponse = LinkPlaylistResponse(playlist = state.playlists.single())
        assertEquals(
            playlistResponse,
            decodeLinkPlaylistResponse(encodeLinkPlaylistResponse(playlistResponse)),
        )
    }

    @Test
    fun playlistSummaryCarriesMetadataWithoutAudioUrls() {
        val tracks = listOf(
            Track(
                id = "t1",
                bvid = "BV1",
                pageUrl = "https://www.bilibili.com/video/BV1",
                title = "晴天",
                artist = "周杰伦",
                album = "叶惠美",
                localAudioUri = "file:///music/a.mp3",
            ),
        )
        val playlists = listOf(Playlist(id = "pl-1", name = "通勤", description = "早上", trackIds = listOf("t1", "missing")))
        val summaries = linkPlaylistSummaries(playlists, tracks.associateBy { it.id })
        assertEquals(1, summaries.size)
        val summary = summaries.single()
        assertEquals("通勤", summary.name)
        assertEquals(1, summary.trackCount)
        assertEquals("BV1", summary.tracks.single().bvid)
        val metadataOnly = linkPlaylistSummaries(
            playlists = playlists,
            tracksById = tracks.associateBy { it.id },
            includeTracks = false,
        ).single()
        assertEquals(1, metadataOnly.trackCount)
        assertTrue(metadataOnly.tracks.isEmpty())
    }

    @Test
    fun pinAndRandomHexUseExpectedShape() {
        val pin = dev.follow.music.core.linkRandomPin(LAN_LINK_PIN_LENGTH)
        assertEquals(LAN_LINK_PIN_LENGTH, pin.length)
        assertTrue(pin.all { it.isDigit() })
        val hex = dev.follow.music.core.linkRandomHex(8)
        assertEquals(16, hex.length)
        assertTrue(hex.all { it in "0123456789abcdef" })
    }
}

class LanLinkServerRouteTest {

    @Test
    fun serverForwardsLinkRequestsWithHeadersAndBody() = runBlocking {
        val port = freePort()
        val received = mutableListOf<LanLinkHttpRequest>()
        val server = LanPushServer(
            deviceInfo = { FollowLanDeviceInfo(id = "self-1", name = "测试设备", platform = "桌面端") },
            canReceive = { true },
            onPush = { _, _ -> true },
            openMedia = { _, _ -> null },
            linkHandler = { request ->
                received += request
                linkOk()
            },
        )
        try {
            assertEquals(port, server.start(preferredPort = port))
            val base = "http://127.0.0.1:$port"
            val body = encodeLinkCommand(LinkCommand(type = LinkCommandType.TOGGLE))
            val (status, responseText) = postJson("$base/follow/link/command", body, "v1:device-a:123:sig")
            assertEquals(200, status)
            assertTrue(responseText.contains("ok"))
            val request = received.single()
            assertEquals("POST", request.method)
            assertEquals("/follow/link/command", request.path)
            assertEquals(body, request.body)
            assertEquals("v1:device-a:123:sig", request.headers[LAN_LINK_AUTH_HEADER])
            assertTrue(request.headers.containsKey(LAN_LINK_AUTH_HEADER))
            assertTrue(request.remoteAddress.isNotBlank())

            val stateResult = get("$base/follow/link/state")
            assertEquals(200, stateResult.first)
            assertEquals("GET", received.last().method)
            assertEquals("", received.last().body)

            val playlistResult = postJson("$base/follow/link/playlist", "{\"playlistId\":\"pl-1\"}", "v1:device-a:123:sig")
            assertEquals(200, playlistResult.first)
            assertEquals("/follow/link/playlist", received.last().path)
            assertEquals("{\"playlistId\":\"pl-1\"}", received.last().body)

            val pairResult = postJson("$base/follow/link/pair/request", "{}", "")
            assertEquals(200, pairResult.first)
            assertEquals("/follow/link/pair/request", received.last().path)
            val acceptResult = postJson("$base/follow/link/pair/accept", "{}", "")
            assertEquals(200, acceptResult.first)
            assertEquals("/follow/link/pair/accept", received.last().path)
            val pushResult = postJson("$base/follow/link/push", "{}", "")
            assertEquals(200, pushResult.first)
            assertEquals("/follow/link/push", received.last().path)
        } finally {
            server.stop()
        }
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun postJson(url: String, body: String, auth: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty(LAN_LINK_AUTH_HEADER, auth)
        connection.outputStream.use { it.write(body.encodeToByteArray()) }
        val status = connection.responseCode
        val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        return status to text
    }

    private fun get(url: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        val status = connection.responseCode
        val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        return status to text
    }
}
