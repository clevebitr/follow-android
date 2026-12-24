package dev.follow.music.lan

import dev.follow.music.core.FollowLanDeviceInfo
import dev.follow.music.core.LAN_PUSH_PROPERTY_PROTOCOL
import dev.follow.music.core.LAN_PUSH_PROTOCOL_VERSION
import dev.follow.music.core.LAN_PUSH_SERVICE_TYPE
import dev.follow.music.net.FollowHttp
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

/**
 * JVM 侧局域网发现：Follow 设备通过 mDNS，DLNA 渲染器通过 SSDP。
 *
 * 只在 Android 与桌面端共用此实现；广告、扫描与描述请求都在 IO 线程执行，
 * 组播锁由平台入口提供并在操作结束后释放。
 */
// 局域网网卡优先，避免组播误走蜂窝或虚拟网卡
// agents see: .agents/memories/codes/lan-JvmLanDiscovery.md#网卡选择与组播
private class JvmLanDiscovery : LanDiscovery {

    private var jmdns: JmDNS? = null
    private var registeredService: ServiceInfo? = null
    private var advertiseLock: AutoCloseable? = null

    override suspend fun advertise(info: FollowLanDeviceInfo, port: Int) = withContext(Dispatchers.IO) {
        stopAdvertisingInternal()
        if (port <= 0) throw IllegalArgumentException("端口必须大于 0")
        val lock = acquireLanMulticastLock()
        val address = preferredLocalAddress()
        val created = try {
            runCatching { if (address != null) JmDNS.create(address) else JmDNS.create() }.getOrThrow()
        } catch (error: Throwable) {
            lock?.close()
            throw error
        }
        try {
            val props = mapOf(
                "id" to info.id,
                "name" to info.name,
                "platform" to info.platform,
                LAN_PUSH_PROPERTY_PROTOCOL to info.protocolVersion.toString(),
            )
            val instanceName = "follow-${info.id.take(16)}"
            val service = ServiceInfo.create(LAN_PUSH_SERVICE_TYPE, instanceName, port, 0, 0, props)
            created.registerService(service)
            jmdns = created
            registeredService = service
            advertiseLock = lock
        } catch (error: Throwable) {
            runCatching { created.close() }
            lock?.close()
            throw error
        }
    }

    override fun stopAdvertising() {
        stopAdvertisingInternal()
    }

    private fun stopAdvertisingInternal() {
        val service = registeredService
        val client = jmdns
        registeredService = null
        jmdns = null
        if (client != null) {
            if (service != null) runCatching { client.unregisterService(service) }
            runCatching { client.close() }
        }
        runCatching { advertiseLock?.close() }
        advertiseLock = null
    }

    override suspend fun discoverFollowDevices(timeoutMs: Long, selfId: String): List<LanFollowPeer> =
        withContext(Dispatchers.IO) {
            if (timeoutMs <= 0L) return@withContext emptyList()
            val lock = acquireLanMulticastLock()
            val client = try {
                val address = preferredLocalAddress()
                runCatching { if (address != null) JmDNS.create(address) else JmDNS.create() }.getOrNull()
            } catch (_: Throwable) {
                null
            }
            if (client == null) {
                lock?.close()
                return@withContext emptyList()
            }
            val peers = ConcurrentHashMap<String, LanFollowPeer>()
            val listener = object : ServiceListener {
                override fun serviceAdded(event: ServiceEvent) {
                    runCatching { client.requestServiceInfo(event.type, event.name, true) }
                    addPeer(peers, event.info, selfId)
                }

                override fun serviceRemoved(event: ServiceEvent) = Unit

                override fun serviceResolved(event: ServiceEvent) {
                    addPeer(peers, event.info, selfId)
                }
            }
            try {
                client.addServiceListener(LAN_PUSH_SERVICE_TYPE, listener)
                delay(timeoutMs)
                client.removeServiceListener(LAN_PUSH_SERVICE_TYPE, listener)
                peers.values.toList()
            } finally {
                runCatching { client.close() }
                runCatching { lock?.close() }
            }
        }

    override suspend fun discoverDlnaRenderers(timeoutMs: Long): List<DlnaRenderer> {
        if (timeoutMs <= 0L) return emptyList()
        val lock = acquireLanMulticastLock()
        val responses = try {
            withContext(Dispatchers.IO) { ssdpSearch(timeoutMs) }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            emptyList()
        } finally {
            runCatching { lock?.close() }
        }
        if (responses.isEmpty()) return emptyList()
        return coroutineScope {
            responses.map { response -> async { fetchRenderer(response) } }.awaitAll().filterNotNull().distinctBy { it.location }
        }
    }

    override fun localAddress(): String? = preferredLocalAddress()?.hostAddress

    override fun close() {
        stopAdvertisingInternal()
    }

    private fun addPeer(target: MutableMap<String, LanFollowPeer>, info: ServiceInfo?, selfId: String) {
        val peer = info?.let { serviceInfoToPeer(it, selfId) } ?: return
        target[peer.id] = peer
    }

    private fun serviceInfoToPeer(info: ServiceInfo, selfId: String): LanFollowPeer? {
        // JmDNS 会从缓存发出缺少 TXT 记录的 serviceResolved 事件；不能退回到实例名，
        // 否则会把本机广告当成另一台设备，也会产生重复条目。
        val id = info.getPropertyString("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (id == selfId) return null
        val protocol = info.getPropertyString(LAN_PUSH_PROPERTY_PROTOCOL)?.toIntOrNull() ?: return null
        if (protocol <= 0 || protocol > LAN_PUSH_PROTOCOL_VERSION) return null
        val port = info.port
        if (port <= 0) return null
        val address = info.inet4Addresses.firstOrNull { it.hostAddress?.startsWith("169.254.") != true }?.hostAddress
            ?: info.inetAddresses.firstOrNull { it is Inet4Address && !it.isLinkLocalAddress }?.hostAddress
            ?: return null
        val name = info.getPropertyString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: "Follow 设备"
        val platform = info.getPropertyString("platform")?.trim().orEmpty()
        return LanFollowPeer(
            id = id,
            name = name,
            platform = platform,
            address = address,
            port = port,
            protocolVersion = protocol,
        )
    }

    private suspend fun fetchRenderer(response: SsdpResponse): DlnaRenderer? {
        val body = try {
            val reply = FollowHttp.get(response.location) {
                timeout {
                    requestTimeoutMillis = 2200L
                    connectTimeoutMillis = 1200L
                    socketTimeoutMillis = 2200L
                }
            }
            if (reply.status.value !in 200..299) return null
            reply.bodyAsText()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            return null
        }
        val friendlyName = FriendlyName.find(body)?.groupValues?.getOrNull(1)
            ?.let(::unescapeXml)?.trim()?.takeIf { it.isNotEmpty() }
        val udn = Udn.find(body)?.groupValues?.getOrNull(1)?.let(::unescapeXml)?.trim()
        val control = ServiceBlock.findAll(body).firstNotNullOfOrNull { match ->
            val block = match.groupValues.getOrNull(1).orEmpty()
            val type = ServiceType.find(block)?.groupValues?.getOrNull(1).orEmpty()
            if (!type.contains("AVTransport", ignoreCase = true)) return@firstNotNullOfOrNull null
            ControlUrl.find(block)?.groupValues?.getOrNull(1)?.let(::unescapeXml)?.trim()?.takeIf { it.isNotEmpty() }
        } ?: return null
        val location = response.location
        val controlUrl = resolveAgainst(location, control) ?: return null
        val host = runCatching { URI(location).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: response.address
        val id = udn?.takeIf { it.isNotEmpty() } ?: location
        return DlnaRenderer(
            id = id,
            name = friendlyName ?: host,
            address = host,
            controlUrl = controlUrl,
            location = location,
        )
    }

    private fun resolveAgainst(base: String, relative: String): String? = runCatching {
        URI(base).resolve(relative).toString()
    }.getOrNull()
}

private data class SsdpResponse(
    val location: String,
    val address: String,
)

private val FriendlyName = Regex(
    """<(?:[\w-]+:)?friendlyName(?:\s[^>]*)?>(.*?)</(?:[\w-]+:)?friendlyName>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)
private val Udn = Regex(
    """<(?:[\w-]+:)?UDN(?:\s[^>]*)?>(.*?)</(?:[\w-]+:)?UDN>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)
private val ServiceBlock = Regex(
    """<(?:[\w-]+:)?service(?:\s[^>]*)?>(.*?)</(?:[\w-]+:)?service>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)
private val ServiceType = Regex(
    """<(?:[\w-]+:)?serviceType(?:\s[^>]*)?>(.*?)</(?:[\w-]+:)?serviceType>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)
private val ControlUrl = Regex(
    """<(?:[\w-]+:)?controlURL(?:\s[^>]*)?>(.*?)</(?:[\w-]+:)?controlURL>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
)

private fun unescapeXml(text: String): String = text
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&amp;", "&")

private const val SSDP_ADDRESS = "239.255.255.250"
private const val SSDP_PORT = 1900

private suspend fun ssdpSearch(timeoutMs: Long): List<SsdpResponse> {
    val socket = runCatching { MulticastSocket(0) }.getOrNull() ?: return emptyList()
    return try {
        socket.timeToLive = 4
        val local = preferredLocalAddress()
        val nic = local?.let { runCatching { NetworkInterface.getByInetAddress(it) }.getOrNull() }
        if (nic != null) runCatching { socket.networkInterface = nic }
        val group = InetAddress.getByName(SSDP_ADDRESS)
        val searches = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:service:AVTransport:1",
        )
        val packets = searches.map { searchTarget ->
            val text = buildString {
                append("M-SEARCH * HTTP/1.1\r\n")
                append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
                append("MAN: \"ssdp:discover\"\r\n")
                append("MX: 1\r\n")
                append("ST: $searchTarget\r\n")
                append("\r\n")
            }
            DatagramPacket(text.encodeToByteArray(), text.encodeToByteArray().size, group, SSDP_PORT)
        }
        packets.forEach { packet -> runCatching { socket.send(packet) } }

        val results = LinkedHashMap<String, SsdpResponse>()
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        var sentAgain = false
        val buffer = ByteArray(4096)
        while (true) {
            currentCoroutineContext().ensureActive()
            val remainingMs = ((deadline - System.nanoTime()) / 1_000_000L)
            if (remainingMs <= 0L) break
            if (!sentAgain && remainingMs < timeoutMs - 600L) {
                packets.forEach { packet -> runCatching { socket.send(packet) } }
                sentAgain = true
            }
            socket.soTimeout = remainingMs.coerceAtMost(100L).toInt().coerceAtLeast(1)
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: Throwable) {
                continue
            }
            val text = packet.data.decodeToString(packet.offset, packet.offset + packet.length)
            val headers = text.lineSequence()
                .mapNotNull { line ->
                    val index = line.indexOf(':')
                    if (index <= 0) null else line.substring(0, index).trim().lowercase() to line.substring(index + 1).trim()
                }
                .toMap()
            val location = headers["location"]?.takeIf { it.startsWith("http", ignoreCase = true) } ?: continue
            if (location !in results) {
                results[location] = SsdpResponse(
                    location = location,
                    address = packet.address?.hostAddress.orEmpty(),
                )
            }
        }
        results.values.toList()
    } finally {
        runCatching { socket.close() }
    }
}

/** 优先使用默认路由所在网卡的 IPv4 地址，失败时退回第一个可用的站点本地地址。 */
private val VirtualInterfaceName = Regex(
    """(?i)^(lo|docker|veth|vmnet|vboxnet|virbr|br-|tun|tap|utun|rmnet|ccmni|clat|pdp|dummy|zt|tailscale)""",
)
private val LanInterfaceName = Regex(
    """(?i)^(wl|wlan|wifi|wi-fi|eth|en\d|en[a-z]|wlp|以太|本地连接|ethernet)""",
)

private fun preferredLocalAddress(): Inet4Address? {
    val interfaces = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
    }.getOrDefault(emptyList())
    val candidates = mutableListOf<Pair<NetworkInterface, Inet4Address>>()
    for (nic in interfaces) {
        if (!runCatching { nic.isUp }.getOrDefault(false)) continue
        if (runCatching { nic.isLoopback }.getOrDefault(false)) continue
        val name = nic.name.orEmpty()
        if (VirtualInterfaceName.containsMatchIn(name)) continue
        val addresses = runCatching { nic.inetAddresses.toList() }.getOrDefault(emptyList())
        for (address in addresses) {
            if (address !is Inet4Address) continue
            if (address.isLoopbackAddress || address.isLinkLocalAddress) continue
            candidates += nic to address
        }
    }
    val siteLocal = candidates.filter { it.second.isSiteLocalAddress }
    val pool = if (siteLocal.isNotEmpty()) siteLocal else candidates
    val chosen = pool.firstOrNull { (nic, _) ->
        LanInterfaceName.containsMatchIn(nic.name.orEmpty()) && !runCatching { nic.isPointToPoint }.getOrDefault(false)
    } ?: pool.firstOrNull { (nic, _) ->
        !runCatching { nic.isPointToPoint }.getOrDefault(false)
    } ?: pool.firstOrNull()
    if (chosen != null) return chosen.second
    return runCatching {
        DatagramSocket().use { socket ->
            socket.connect(InetSocketAddress("8.8.8.8", 80))
            (socket.localAddress as? Inet4Address)?.takeIf { !it.isLoopbackAddress && !it.isLinkLocalAddress }
        }
    }.getOrNull()
}

actual fun createLanDiscovery(): LanDiscovery = JvmLanDiscovery()
