package dev.follow.music.lan

import dev.follow.music.core.AppLog
import dev.follow.music.core.FollowLanDeviceInfo
import dev.follow.music.core.LAN_LINK_PROPERTY_ENABLED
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
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val MDNS_GROUP = "224.0.0.251"
private const val MDNS_PORT = 5353
private const val MDNS_TTL = 120
private const val MDNS_ANNOUNCE_INTERVAL_MS = 60_000L
private const val MDNS_SECOND_ANNOUNCE_DELAY_MS = 1_000L
private const val DNS_SD_META_SERVICE = "_services._dns-sd._udp.local."
private const val MDNS_PEER_CACHE_TTL_MS = 120_000L
private val MDNS_UTF8 = StandardCharsets.UTF_8

/**
 * JVM 侧局域网发现：Follow 设备通过自带的 mDNS 收发器，DLNA 渲染器通过 SSDP。
 *
 * 不使用 JmDNS 收发组播：设备存在虚拟网卡或 VPN 时默认路由会让组播走到错误网卡，
 * 这里显式绑定局域网网卡与 224.0.0.251:5353，广告与发现共用同一套 DNS wire 编解码。
 * 广告与扫描都在后台线程执行，组播锁由平台入口提供并在操作结束后释放。
 */
// 组播绑定 Wi-Fi 网络并依赖 Android 17 本地网络权限
// agents see: .agents/memories/codes/lan-JvmLanDiscovery.md#手写mDNS与本地网络权限
private class JvmLanDiscovery : LanDiscovery {

    @Volatile
    private var advertiseInfo: FollowLanDeviceInfo? = null

    @Volatile
    private var advertisePort: Int = 0

    @Volatile
    private var advertiseAddress: Inet4Address? = null

    @Volatile
    private var advertiseRunning: Boolean = false

    @Volatile
    private var advertiseSocket: MulticastSocket? = null

    private var advertiseThread: Thread? = null
    private var advertiseLock: AutoCloseable? = null

    override suspend fun advertise(info: FollowLanDeviceInfo, port: Int) = withContext(Dispatchers.IO) {
        stopAdvertisingInternal()
        if (port <= 0) throw IllegalArgumentException("端口必须大于 0")
        val address = preferredLocalAddress() ?: throw IllegalStateException("没有可用的局域网地址")
        val interfaceName = preferredLanInterfaceName() ?: runCatching {
            NetworkInterface.getByInetAddress(address)?.name
        }.getOrNull().orEmpty()
        val lock = acquireLanMulticastLock()
        val socket = try {
            openMdnsSocket(address, interfaceName)
        } catch (error: Throwable) {
            lock?.close()
            throw error
        }
        advertiseInfo = info
        advertisePort = port
        advertiseAddress = address
        advertiseRunning = true
        advertiseSocket = socket
        advertiseLock = lock
        val thread = Thread({ advertiseLoop(socket, address) }, "follow-mdns-advertise").apply {
            isDaemon = true
        }
        advertiseThread = thread
        thread.start()
    }

    override fun stopAdvertising() {
        stopAdvertisingInternal()
    }

    @Synchronized
    private fun stopAdvertisingInternal() {
        advertiseRunning = false
        val socket = advertiseSocket
        advertiseSocket = null
        runCatching { socket?.close() }
        val thread = advertiseThread
        advertiseThread = null
        if (thread != null && thread !== Thread.currentThread()) {
            runCatching { thread.join(1200L) }
        }
        advertiseInfo = null
        advertisePort = 0
        advertiseAddress = null
        runCatching { advertiseLock?.close() }
        advertiseLock = null
    }

    override suspend fun discoverFollowDevices(timeoutMs: Long, selfId: String): List<LanFollowPeer> =
        withContext(Dispatchers.IO) {
            if (timeoutMs <= 0L) return@withContext emptyList()
            val address = preferredLocalAddress() ?: return@withContext emptyList()
            val interfaceName = preferredLanInterfaceName() ?: runCatching {
                NetworkInterface.getByInetAddress(address)?.name
            }.getOrNull().orEmpty()
            val lock = acquireLanMulticastLock()
            val socket = try {
                openMdnsSocket(address, interfaceName)
            } catch (error: Throwable) {
                AppLog.warn("lan", "打开 mDNS 扫描套接字失败：${error.message}")
                lock?.close()
                return@withContext emptyList()
            }
            try {
                val query = MdnsWire.buildQuery(LAN_PUSH_SERVICE_TYPE, MdnsWire.TYPE_PTR)
                val group = InetAddress.getByName(MDNS_GROUP)
                val packet = DatagramPacket(query, query.size, group, MDNS_PORT)
                runCatching { socket.send(packet) }.onFailure {
                    AppLog.warn("lan", "发送 mDNS 查询失败：${it.message}")
                }
                val serviceSuffix = "." + MdnsWire.normalizeName(LAN_PUSH_SERVICE_TYPE)
                val txtByOwner = mutableMapOf<String, List<Pair<String, String>>>()
                val srvByOwner = mutableMapOf<String, Pair<Int, String>>()
                val aByHost = mutableMapOf<String, String>()
                val sourceByOwner = mutableMapOf<String, String>()
                val deadline = System.nanoTime() + timeoutMs * 1_000_000L
                var resent = false
                val buffer = ByteArray(4096)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val remainingMs = (deadline - System.nanoTime()) / 1_000_000L
                    if (remainingMs <= 0L) break
                    if (!resent && remainingMs < timeoutMs - 500L) {
                        runCatching { socket.send(packet) }.onFailure {
                            AppLog.warn("lan", "重发 mDNS 查询失败：${it.message}")
                        }
                        resent = true
                    }
                    socket.soTimeout = remainingMs.coerceAtMost(80L).toInt().coerceAtLeast(1)
                    val receive = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(receive)
                    } catch (_: SocketTimeoutException) {
                        continue
                    } catch (_: Throwable) {
                        continue
                    }
                    val parsed = MdnsWire.parsePacket(
                        receive.data.copyOfRange(receive.offset, receive.offset + receive.length),
                    ) ?: continue
                    val source = receive.address?.hostAddress.orEmpty()
                    for (record in parsed.records) {
                        val owner = MdnsWire.normalizeName(record.name)
                        when (record.type) {
                            MdnsWire.TYPE_TXT -> {
                                txtByOwner[owner] = record.txtEntries
                                sourceByOwner[owner] = source
                            }
                            MdnsWire.TYPE_SRV -> {
                                val port = record.srvPort ?: continue
                                val target = MdnsWire.normalizeName(record.srvTarget.orEmpty())
                                srvByOwner[owner] = port to target
                            }
                            MdnsWire.TYPE_A -> record.address?.let { aByHost[owner] = it }
                        }
                    }
                }
                val peers = mutableListOf<LanFollowPeer>()
                for ((owner, txt) in txtByOwner) {
                    if (owner == MdnsWire.normalizeName(LAN_PUSH_SERVICE_TYPE) || !owner.endsWith(serviceSuffix)) {
                        continue
                    }
                    val props = txt.toMap()
                    val id = props["id"]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    if (id == selfId) continue
                    val protocol = props[LAN_PUSH_PROPERTY_PROTOCOL]?.trim()?.toIntOrNull() ?: continue
                    if (protocol <= 0 || protocol > LAN_PUSH_PROTOCOL_VERSION) continue
                    val srv = srvByOwner[owner] ?: continue
                    val peerAddress = aByHost[srv.second]
                        ?: sourceByOwner[owner]?.takeIf { it.isNotBlank() }
                        ?: continue
                    if (peerAddress.startsWith("169.254.")) continue
                    val name = props["name"]?.trim()?.takeIf { it.isNotEmpty() } ?: "Follow 设备"
                    val platform = props["platform"]?.trim().orEmpty()
                    val linkEnabled = props[LAN_LINK_PROPERTY_ENABLED]?.trim() == "1"
                    peers += LanFollowPeer(
                        id = id,
                        name = name,
                        platform = platform,
                        address = peerAddress,
                        port = srv.first,
                        protocolVersion = protocol,
                        linkEnabled = linkEnabled,
                    )
                }
                val now = System.currentTimeMillis()
                val resolved = peers.distinctBy { it.id }
                for (peer in resolved) {
                    peerCache[peer.id] = now to peer
                }
                peerCache.entries.removeIf { (_, value) ->
                    now - value.first > MDNS_PEER_CACHE_TTL_MS
                }
                val combined = LinkedHashMap<String, LanFollowPeer>()
                for ((_, value) in peerCache) {
                    val (_, peer) = value
                    if (peer.id != selfId) combined[peer.id] = peer
                }
                combined.values.toList()
            } finally {
                runCatching { socket.close() }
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

    private val peerCache = ConcurrentHashMap<String, Pair<Long, LanFollowPeer>>()

    private fun openMdnsSocket(address: Inet4Address, interfaceName: String): MulticastSocket {
        val socket = MulticastSocket(null)
        try {
            // Android 上必须把 socket 绑定到 Wi-Fi/以太网对应的系统网络，
            // 否则默认网络为 VPN 时组播会落到错误网络，查询发不出去也收不到响应。
            val bound = bindLanSocketToNetwork(socket, interfaceName)
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(MDNS_PORT))
            socket.timeToLive = 4
            socket.soTimeout = 300
            val nic = NetworkInterface.getByInetAddress(address)
                ?: error("找不到局域网网卡")
            runCatching { socket.networkInterface = nic }.onFailure {
                AppLog.warn("lan", "设置 mDNS 组播网卡失败：${it.message}")
            }
            val group = InetAddress.getByName(MDNS_GROUP)
            val joined = runCatching {
                socket.joinGroup(InetSocketAddress(group, MDNS_PORT), nic)
            }.onFailure {
                AppLog.warn("lan", "按网卡加入 mDNS 组播组失败：${it.message}")
            }.isSuccess || runCatching { socket.joinGroup(group) }.isSuccess
            if (!joined) error("无法加入 mDNS 组播组")
            if (!bound) AppLog.warn("lan", "未能绑定局域网网络，组播可能走错网卡：${nic.name}")
            return socket
        } catch (error: Throwable) {
            runCatching { socket.close() }
            throw error
        }
    }

    private fun advertiseLoop(socket: MulticastSocket, address: Inet4Address) {
        var nextAnnounceAt = System.currentTimeMillis()
        var secondSent = false
        var nextPeriodicAt = Long.MAX_VALUE
        val buffer = ByteArray(4096)
        try {
            while (advertiseRunning && !socket.isClosed) {
                val now = System.currentTimeMillis()
                if (now >= nextAnnounceAt) {
                    sendAnnouncement(socket, address)
                    if (!secondSent) {
                        secondSent = true
                        nextAnnounceAt = now + MDNS_SECOND_ANNOUNCE_DELAY_MS
                    } else {
                        nextAnnounceAt = Long.MAX_VALUE
                        nextPeriodicAt = now + MDNS_ANNOUNCE_INTERVAL_MS
                    }
                }
                if (now >= nextPeriodicAt) {
                    sendAnnouncement(socket, address)
                    nextPeriodicAt = now + MDNS_ANNOUNCE_INTERVAL_MS
                }
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Throwable) {
                    if (!advertiseRunning || socket.isClosed) break
                    continue
                }
                val parsed = MdnsWire.parsePacket(
                    packet.data.copyOfRange(packet.offset, packet.offset + packet.length),
                ) ?: continue
                if (parsed.isResponse || parsed.questions.isEmpty()) continue
                // 忽略本机扫描 socket 发出的查询，避免自己应答自己产生噪声。
                if (packet.address?.hostAddress == address.hostAddress) continue
                replyToQuestions(
                    socket = socket,
                    address = address,
                    questions = parsed.questions,
                    sourceAddress = packet.address,
                    sourcePort = packet.port,
                )
            }
        } catch (error: Throwable) {
            if (advertiseRunning) AppLog.warn("lan", "mDNS 广告线程退出：${error.message}")
        }
    }

    private fun replyToQuestions(
        socket: MulticastSocket,
        address: Inet4Address,
        questions: List<MdnsWire.Question>,
        sourceAddress: InetAddress?,
        sourcePort: Int,
    ) {
        val info = advertiseInfo ?: return
        val port = advertisePort
        if (port <= 0) return
        val serviceType = ensureTrailingDot(LAN_PUSH_SERVICE_TYPE)
        val normalizedServiceType = MdnsWire.normalizeName(serviceType)
        val instanceLabel = sanitizeDnsLabel("follow-" + info.id.take(16))
        val instanceName = "$instanceLabel.$serviceType"
        val hostName = "$instanceLabel.local."
        val normalizedInstance = MdnsWire.normalizeName(instanceName)
        val normalizedHost = MdnsWire.normalizeName(hostName)
        val answers = LinkedHashMap<String, MdnsWire.Record>()
        val additionals = LinkedHashMap<String, MdnsWire.Record>()
        fun ptrRecord() = MdnsWire.ptrRecord(serviceType, instanceName, MDNS_TTL)
        fun srvRecord() = MdnsWire.srvRecord(instanceName, port, hostName, ttl = MDNS_TTL)
        fun txtRecord() = MdnsWire.txtRecord(instanceName, txtEntries(info), ttl = MDNS_TTL)
        fun aRecord() = MdnsWire.aRecord(hostName, address.address, ttl = MDNS_TTL)
        fun add(target: MutableMap<String, MdnsWire.Record>, record: MdnsWire.Record) {
            target[record.name + "/" + record.type] = record
        }
        for (question in questions) {
            val questionClass = question.questionClass and 0x7FFF
            if (questionClass != MdnsWire.CLASS_IN && questionClass != MdnsWire.CLASS_ANY) continue
            when (question.name) {
                DNS_SD_META_SERVICE -> if (question.type == MdnsWire.TYPE_PTR || question.type == MdnsWire.TYPE_ANY) {
                    add(answers, MdnsWire.ptrRecord(DNS_SD_META_SERVICE, serviceType, MDNS_TTL))
                }
                normalizedServiceType -> if (question.type == MdnsWire.TYPE_PTR || question.type == MdnsWire.TYPE_ANY) {
                    add(answers, ptrRecord())
                    add(additionals, srvRecord())
                    add(additionals, txtRecord())
                    add(additionals, aRecord())
                }
                normalizedInstance -> when (question.type) {
                    MdnsWire.TYPE_SRV -> {
                        add(answers, srvRecord())
                        add(additionals, txtRecord())
                        add(additionals, aRecord())
                    }
                    MdnsWire.TYPE_TXT -> {
                        add(answers, txtRecord())
                        add(additionals, srvRecord())
                        add(additionals, aRecord())
                    }
                    MdnsWire.TYPE_ANY -> {
                        add(answers, srvRecord())
                        add(answers, txtRecord())
                        add(additionals, aRecord())
                    }
                }
                normalizedHost -> if (question.type == MdnsWire.TYPE_A || question.type == MdnsWire.TYPE_ANY) {
                    add(answers, aRecord())
                }
            }
        }
        if (answers.isEmpty() && additionals.isEmpty()) return
        val response = MdnsWire.buildResponse(answers.values.toList(), additionals.values.toList())
        val unicast = sourceAddress != null && (sourcePort != MDNS_PORT ||
            questions.any { (it.questionClass and 0x8000) != 0 })
        if (unicast) {
            runCatching {
                socket.send(DatagramPacket(response, response.size, sourceAddress, sourcePort))
            }
        } else {
            sendPacket(socket, response)
        }
    }

    private fun sendAnnouncement(socket: MulticastSocket, address: Inet4Address) {
        val info = advertiseInfo ?: return
        val port = advertisePort
        if (port <= 0) return
        val serviceType = ensureTrailingDot(LAN_PUSH_SERVICE_TYPE)
        val instanceLabel = sanitizeDnsLabel("follow-" + info.id.take(16))
        val instanceName = "$instanceLabel.$serviceType"
        val hostName = "$instanceLabel.local."
        val records = listOf(
            MdnsWire.ptrRecord(serviceType, instanceName, MDNS_TTL),
            MdnsWire.srvRecord(instanceName, port, hostName, ttl = MDNS_TTL),
            MdnsWire.txtRecord(instanceName, txtEntries(info), ttl = MDNS_TTL),
            MdnsWire.aRecord(hostName, address.address, ttl = MDNS_TTL),
        )
        sendPacket(socket, MdnsWire.buildResponse(records, emptyList()))
    }

    private fun txtEntries(info: FollowLanDeviceInfo): List<Pair<String, String>> = listOf(
        "id" to info.id,
        "name" to info.name,
        "platform" to info.platform,
        LAN_PUSH_PROPERTY_PROTOCOL to info.protocolVersion.toString(),
        LAN_LINK_PROPERTY_ENABLED to if (info.linkEnabled) "1" else "0",
    )

    private fun sendPacket(socket: MulticastSocket, data: ByteArray) {
        runCatching {
            val group = InetAddress.getByName(MDNS_GROUP)
            socket.send(DatagramPacket(data, data.size, group, MDNS_PORT))
        }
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

/** 手写 mDNS（DNS wire format）收发器，避免系统默认路由把组播发到虚拟网卡。 */
internal object MdnsWire {

    const val TYPE_A = 1
    const val TYPE_PTR = 12
    const val TYPE_TXT = 16
    const val TYPE_SRV = 33
    const val TYPE_ANY = 255
    const val CLASS_IN = 1
    const val CLASS_ANY = 255
    const val CLASS_IN_UNIQUE = 0x8001

    data class ParsedName(val name: String, val nextOffset: Int)

    data class Question(val name: String, val type: Int, val questionClass: Int)

    data class Record(
        val name: String,
        val type: Int,
        val rdata: ByteArray,
        val ttl: Int = 120,
        val recordClass: Int = CLASS_IN,
    )

    data class ParsedRecord(
        val name: String,
        val type: Int,
        val ttl: Int,
        val address: String? = null,
        val srvPort: Int? = null,
        val srvTarget: String? = null,
        val txtEntries: List<Pair<String, String>> = emptyList(),
    )

    data class ParsedPacket(
        val isResponse: Boolean,
        val questions: List<Question>,
        val records: List<ParsedRecord>,
    )

    fun encodeName(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        val trimmed = name.trim().trimEnd('.')
        if (trimmed.isNotEmpty()) {
            for (label in trimmed.split('.')) {
                if (label.isEmpty()) continue
                val bytes = label.toByteArray(MDNS_UTF8)
                require(bytes.size <= 63) { "DNS 标签长度超过 63 字节" }
                out.write(bytes.size)
                out.write(bytes)
            }
        }
        out.write(0)
        return out.toByteArray()
    }

    fun parseName(data: ByteArray, start: Int): ParsedName {
        val labels = ArrayList<String>()
        var cursor = start
        var nextOffset = -1
        var jumps = 0
        while (true) {
            if (cursor < 0 || cursor >= data.size) throw IllegalArgumentException("DNS 名称越界")
            val length = data[cursor].toInt() and 0xFF
            if (length == 0) {
                if (nextOffset < 0) nextOffset = cursor + 1
                break
            }
            if ((length and 0xC0) == 0xC0) {
                if (cursor + 1 >= data.size) throw IllegalArgumentException("DNS 压缩指针不完整")
                val pointer = ((length and 0x3F) shl 8) or (data[cursor + 1].toInt() and 0xFF)
                if (nextOffset < 0) nextOffset = cursor + 2
                jumps++
                if (jumps > 32) throw IllegalArgumentException("DNS 压缩指针层级过深")
                if (pointer < 0 || pointer >= data.size) throw IllegalArgumentException("DNS 压缩指针越界")
                cursor = pointer
                continue
            }
            if ((length and 0xC0) != 0) throw IllegalArgumentException("不支持的 DNS 标签类型")
            if (cursor + 1 + length > data.size) throw IllegalArgumentException("DNS 标签越界")
            labels += String(data, cursor + 1, length, MDNS_UTF8)
            cursor += 1 + length
        }
        val name = if (labels.isEmpty()) "." else labels.joinToString(".") + "."
        return ParsedName(name, nextOffset)
    }

    fun normalizeName(name: String): String {
        val trimmed = name.trim().trimEnd('.')
        return if (trimmed.isEmpty()) "." else trimmed.lowercase(Locale.US) + "."
    }

    fun buildQuery(name: String, type: Int = TYPE_PTR): ByteArray {
        val out = ByteArrayOutputStream()
        out.writeU16(0)
        out.writeU16(0)
        out.writeU16(1)
        out.writeU16(0)
        out.writeU16(0)
        out.writeU16(0)
        out.write(encodeName(name))
        out.writeU16(type)
        out.writeU16(CLASS_IN)
        return out.toByteArray()
    }

    fun buildResponse(answers: List<Record>, additionals: List<Record> = emptyList()): ByteArray {
        val out = ByteArrayOutputStream()
        out.writeU16(0)
        out.writeU16(0x8400)
        out.writeU16(0)
        out.writeU16(answers.size)
        out.writeU16(0)
        out.writeU16(additionals.size)
        for (record in answers) out.writeRecord(record)
        for (record in additionals) out.writeRecord(record)
        return out.toByteArray()
    }

    fun parsePacket(data: ByteArray): ParsedPacket? {
        if (data.size < 12) return null
        val flags = readU16(data, 2)
        val questionCount = readU16(data, 4)
        val answerCount = readU16(data, 6)
        val authorityCount = readU16(data, 8)
        val additionalCount = readU16(data, 10)
        var cursor = 12
        val questions = ArrayList<Question>(minOf(questionCount, 16))
        repeat(questionCount) {
            val parsed = runCatching { parseName(data, cursor) }.getOrNull() ?: return null
            cursor = parsed.nextOffset
            if (cursor + 4 > data.size) return null
            val type = readU16(data, cursor)
            val questionClass = readU16(data, cursor + 2)
            cursor += 4
            questions += Question(normalizeName(parsed.name), type, questionClass)
        }
        val records = ArrayList<ParsedRecord>()
        val recordCount = answerCount + authorityCount + additionalCount
        repeat(recordCount) {
            val parsed = runCatching { parseName(data, cursor) }.getOrNull() ?: return null
            cursor = parsed.nextOffset
            if (cursor + 10 > data.size) return null
            val type = readU16(data, cursor)
            val ttl = readU32(data, cursor + 4).toInt()
            val length = readU16(data, cursor + 8)
            val dataStart = cursor + 10
            cursor = dataStart + length
            if (cursor > data.size) return null
            when (type) {
                TYPE_A -> if (length == 4) {
                    val ip = (data[dataStart].toInt() and 0xFF).toString() + "." +
                        (data[dataStart + 1].toInt() and 0xFF) + "." +
                        (data[dataStart + 2].toInt() and 0xFF) + "." +
                        (data[dataStart + 3].toInt() and 0xFF)
                    records += ParsedRecord(parsed.name, type, ttl, address = ip)
                }
                TYPE_PTR -> {
                    val target = runCatching { parseName(data, dataStart).name }.getOrNull()
                    records += ParsedRecord(parsed.name, type, ttl, srvTarget = target)
                }
                TYPE_SRV -> if (length >= 7) {
                    val port = readU16(data, dataStart + 4)
                    val target = runCatching { parseName(data, dataStart + 6).name }.getOrNull()
                    records += ParsedRecord(parsed.name, type, ttl, srvPort = port, srvTarget = target)
                }
                TYPE_TXT -> {
                    val entries = ArrayList<Pair<String, String>>()
                    var position = dataStart
                    val end = dataStart + length
                    while (position < end) {
                        val chunkLength = data[position].toInt() and 0xFF
                        position++
                        if (position + chunkLength > end) break
                        val chunk = String(data, position, chunkLength, MDNS_UTF8)
                        position += chunkLength
                        val separator = chunk.indexOf('=')
                        if (separator > 0) {
                            entries += chunk.substring(0, separator) to chunk.substring(separator + 1)
                        }
                    }
                    records += ParsedRecord(parsed.name, type, ttl, txtEntries = entries)
                }
            }
        }
        return ParsedPacket(
            isResponse = (flags and 0x8000) != 0,
            questions = questions,
            records = records,
        )
    }

    fun ptrRecord(name: String, target: String, ttl: Int = 120): Record =
        Record(name = name, type = TYPE_PTR, rdata = encodeName(target), ttl = ttl)

    fun srvRecord(
        name: String,
        port: Int,
        target: String,
        priority: Int = 0,
        weight: Int = 0,
        ttl: Int = 120,
    ): Record {
        val rdata = ByteArrayOutputStream().apply {
            writeU16(priority and 0xFFFF)
            writeU16(weight and 0xFFFF)
            writeU16(port and 0xFFFF)
            write(encodeName(target))
        }.toByteArray()
        return Record(name = name, type = TYPE_SRV, rdata = rdata, ttl = ttl, recordClass = CLASS_IN_UNIQUE)
    }

    fun txtRecord(name: String, entries: List<Pair<String, String>>, ttl: Int = 120): Record {
        val rdata = ByteArrayOutputStream()
        for ((key, value) in entries) {
            val raw = "$key=$value".toByteArray(MDNS_UTF8)
            val length = if (raw.size <= 255) raw.size else findSafeTxtChunkLength(raw)
            rdata.write(length)
            rdata.write(raw, 0, length)
        }
        return Record(name = name, type = TYPE_TXT, rdata = rdata.toByteArray(), ttl = ttl, recordClass = CLASS_IN_UNIQUE)
    }

    fun aRecord(name: String, address: ByteArray, ttl: Int = 120): Record {
        require(address.size == 4) { "A 记录地址必须是 4 字节 IPv4" }
        return Record(name = name, type = TYPE_A, rdata = address.copyOf(), ttl = ttl, recordClass = CLASS_IN_UNIQUE)
    }

    private fun findSafeTxtChunkLength(raw: ByteArray): Int {
        var end = 255
        while (end > 0 && (raw[end].toInt() and 0xC0) == 0x80) end--
        return if (end > 0) end else 255
    }

    private fun ByteArrayOutputStream.writeRecord(record: Record) {
        write(encodeName(record.name))
        writeU16(record.type)
        writeU16(record.recordClass and 0xFFFF)
        writeU32(record.ttl.toLong())
        writeU16(record.rdata.size)
        write(record.rdata)
    }

    private fun ByteArrayOutputStream.writeU16(value: Int) {
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeU32(value: Long) {
        write(((value ushr 24) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write((value and 0xFF).toInt())
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readU32(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
}

private fun ensureTrailingDot(name: String): String {
    val trimmed = name.trim().trimEnd('.')
    return if (trimmed.isEmpty()) "." else "$trimmed."
}

private fun sanitizeDnsLabel(raw: String): String {
    val builder = StringBuilder(raw.length)
    for (ch in raw) {
        val safe = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch == '-' || ch == '_'
        builder.append(if (safe) ch else '-')
    }
    return if (builder.isEmpty()) "device" else builder.toString()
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
        if (nic != null) {
            val ifaceName = preferredLanInterfaceName() ?: nic.name.orEmpty()
            runCatching { bindLanSocketToNetwork(socket, ifaceName) }
            runCatching { socket.networkInterface = nic }
        }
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
    val preferredName = preferredLanInterfaceName()
    val chosen = pool.firstOrNull { (nic, _) ->
        preferredName != null && nic.name.orEmpty() == preferredName
    } ?: pool.firstOrNull { (nic, _) ->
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
