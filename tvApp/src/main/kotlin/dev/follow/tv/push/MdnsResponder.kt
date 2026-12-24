package dev.follow.tv.push

import dev.follow.tv.core.FollowDeviceInfo
import dev.follow.tv.core.LAN_PUSH_PROPERTY_PROTOCOL
import dev.follow.tv.core.LAN_PUSH_SERVICE_TYPE
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketAddress
import java.net.SocketTimeoutException
import java.nio.charset.Charset
import java.util.Locale

private const val MDNS_GROUP = "224.0.0.251"
private const val MDNS_PORT = 5353
private const val MDNS_TTL = 120
private const val RECEIVE_TIMEOUT_MS = 500
private const val ANNOUNCE_INTERVAL_MS = 60_000L
private const val SECOND_ANNOUNCE_DELAY_MS = 1_000L
private const val DNS_SD_META_SERVICE = "_services._dns-sd._udp.local."
private val MDNS_UTF8: Charset = Charset.forName("UTF-8")

/**
 * 局域网 mDNS 响应器。
 *
 * 使用标准 DNS wire format 回应服务发现查询，供 JmDNS 客户端解析设备信息与端口；
 * 组播收发都放在后台线程，停止时关闭套接字唤醒接收循环。
 */
// 手写 DNS wire 响应与定时公告
// agents see: .agents/memories/codes/tv-mDNS响应器与HTTP服务.md#手写发现响应器与公告
class MdnsResponder(
    private val info: FollowDeviceInfo,
    private val servicePort: Int,
    private val localAddress: String,
    private val serviceType: String = LAN_PUSH_SERVICE_TYPE,
) {
    private val instanceLabel: String = sanitizeDnsLabel("follow-" + info.id.take(16))
    private val serviceTypeName: String = ensureTrailingDot(serviceType)
    private val instanceFullName: String = "$instanceLabel.$serviceTypeName"
    private val hostName: String = "$instanceLabel.local."
    private val normalizedServiceType: String = MdnsWire.normalizeName(serviceTypeName)
    private val normalizedInstanceName: String = MdnsWire.normalizeName(instanceFullName)
    private val normalizedHostName: String = MdnsWire.normalizeName(hostName)

    @Volatile
    private var socket: MulticastSocket? = null

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var running: Boolean = false

    val isRunning: Boolean
        get() = running && socket?.isClosed == false

    /** 启动组播监听与公告线程；端口或组播加入失败时抛出 [IllegalStateException]。 */
    @Synchronized
    fun start() {
        if (running) return
        val created = MulticastSocket(null as SocketAddress?)
        try {
            created.setReuseAddress(true)
            created.bind(InetSocketAddress(MDNS_PORT))
            created.setTimeToLive(4)
            created.setSoTimeout(RECEIVE_TIMEOUT_MS)
            val group = InetAddress.getByName(MDNS_GROUP)
            val groupSocketAddress = InetSocketAddress(group, MDNS_PORT)
            val iface = findInterface()
            // setNetworkInterface 在部分设备上不可用，失败时退回系统默认组播接口
            if (iface != null) runCatching { created.setNetworkInterface(iface) }
            val joined = if (iface != null) {
                runCatching { created.joinGroup(groupSocketAddress, iface) }.isSuccess
            } else {
                false
            }
            if (!joined) created.joinGroup(group)
            socket = created
            running = true
            val thread = Thread({ runLoop(created) }, "follow-mdns")
            thread.isDaemon = true
            worker = thread
            thread.start()
        } catch (error: Exception) {
            running = false
            socket = null
            worker = null
            runCatching { created.close() }
            throw IllegalStateException("mDNS 服务启动失败", error)
        }
    }

    /** 停止公告与监听并关闭套接字；关闭后接收循环会立即退出。 */
    @Synchronized
    fun stop() {
        running = false
        val current = socket
        socket = null
        runCatching { current?.close() }
        val thread = worker
        worker = null
        if (thread != null && thread !== Thread.currentThread()) {
            runCatching { thread.join(1500L) }
        }
    }

    private fun runLoop(active: MulticastSocket) {
        val startedAt = System.currentTimeMillis()
        var nextAnnounceAt = startedAt
        var nextPeriodicAt = startedAt + ANNOUNCE_INTERVAL_MS
        var announcementIndex = 0
        try {
            while (running && !active.isClosed) {
                val now = System.currentTimeMillis()
                if (now >= nextAnnounceAt) {
                    sendAnnouncement(active)
                    if (announcementIndex == 0) {
                        announcementIndex = 1
                        nextAnnounceAt = now + SECOND_ANNOUNCE_DELAY_MS
                    } else {
                        announcementIndex = 2
                        nextAnnounceAt = Long.MAX_VALUE
                    }
                }
                if (now >= nextPeriodicAt) {
                    sendAnnouncement(active)
                    nextPeriodicAt = now + ANNOUNCE_INTERVAL_MS
                }
                val packet = DatagramPacket(ByteArray(4096), 4096)
                try {
                    active.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    if (!running || active.isClosed) break
                    continue
                }
                val message = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                val questions = MdnsWire.parseQuery(message) ?: continue
                if (questions.isEmpty()) continue
                handleQuestions(active, questions)
            }
        } finally {
            if (socket === active) {
                running = false
                socket = null
            }
        }
    }

    private fun handleQuestions(active: MulticastSocket, questions: List<MdnsWire.Question>) {
        val answers = ArrayList<MdnsWire.Record>()
        val additionals = ArrayList<MdnsWire.Record>()
        for (question in questions) {
            val questionClass = question.questionClass and 0x7FFF
            if (questionClass != MdnsWire.CLASS_IN && questionClass != MdnsWire.CLASS_ANY) continue
            val response = buildResponse(question) ?: continue
            answers.addAll(response.first)
            additionals.addAll(response.second)
        }
        if (answers.isEmpty() && additionals.isEmpty()) return
        sendPacket(active, MdnsWire.buildResponse(answers, additionals))
    }

    private fun buildResponse(question: MdnsWire.Question): Pair<List<MdnsWire.Record>, List<MdnsWire.Record>>? {
        val type = question.type
        return when (question.name) {
            DNS_SD_META_SERVICE -> if (type == MdnsWire.TYPE_PTR || type == MdnsWire.TYPE_ANY) {
                listOf(MdnsWire.ptrRecord(DNS_SD_META_SERVICE, serviceTypeName, MDNS_TTL)) to emptyList()
            } else {
                null
            }
            normalizedServiceType -> if (type == MdnsWire.TYPE_PTR || type == MdnsWire.TYPE_ANY) {
                listOf(ptrRecord()) to serviceRecords()
            } else {
                null
            }
            normalizedInstanceName -> when (type) {
                MdnsWire.TYPE_SRV -> listOf(srvRecord()) to listOfNotNull(txtRecord(), aRecord())
                MdnsWire.TYPE_TXT -> listOf(txtRecord()) to listOfNotNull(srvRecord(), aRecord())
                MdnsWire.TYPE_ANY -> listOf(srvRecord(), txtRecord()) to listOfNotNull(aRecord())
                else -> null
            }
            normalizedHostName -> when (type) {
                MdnsWire.TYPE_A, MdnsWire.TYPE_ANY -> aRecord()?.let { listOf(it) to emptyList() }
                else -> null
            }
            else -> null
        }
    }

    private fun serviceRecords(): List<MdnsWire.Record> =
        listOfNotNull(srvRecord(), txtRecord(), aRecord())

    private fun ptrRecord(): MdnsWire.Record =
        MdnsWire.ptrRecord(serviceTypeName, instanceFullName, MDNS_TTL)

    private fun srvRecord(): MdnsWire.Record =
        MdnsWire.srvRecord(instanceFullName, servicePort, hostName, ttl = MDNS_TTL)

    private fun txtRecord(): MdnsWire.Record =
        MdnsWire.txtRecord(instanceFullName, txtEntries(), ttl = MDNS_TTL)

    private fun aRecord(): MdnsWire.Record? =
        ipv4Bytes()?.let { MdnsWire.aRecord(hostName, it, ttl = MDNS_TTL) }

    private fun txtEntries(): List<Pair<String, String>> = listOf(
        "id" to info.id,
        "name" to info.name,
        "platform" to info.platform,
        LAN_PUSH_PROPERTY_PROTOCOL to info.protocolVersion.toString(),
    )

    private fun sendAnnouncement(active: MulticastSocket) {
        val records = ArrayList<MdnsWire.Record>()
        records += ptrRecord()
        records += srvRecord()
        records += txtRecord()
        aRecord()?.let { records += it }
        sendPacket(active, MdnsWire.buildResponse(records, emptyList()))
    }

    private fun sendPacket(active: MulticastSocket, data: ByteArray) {
        runCatching {
            val group = InetAddress.getByName(MDNS_GROUP)
            active.send(DatagramPacket(data, data.size, group, MDNS_PORT))
        }
    }

    private fun findInterface(): NetworkInterface? = runCatching {
        val address = InetAddress.getByName(localAddress)
        if (address.isLoopbackAddress) return@runCatching null
        NetworkInterface.getByInetAddress(address)
    }.getOrNull()

    private fun ipv4Bytes(): ByteArray? = runCatching {
        val address = InetAddress.getByName(localAddress)
        val raw = address.address
        if (raw != null && raw.size == 4) raw else null
    }.getOrNull()
}

/** DNS wire format 编解码与记录构造，供响应器与单元测试共用。 */
internal object MdnsWire {

    const val TYPE_A = 1
    const val TYPE_PTR = 12
    const val TYPE_TXT = 16
    const val TYPE_SRV = 33
    const val TYPE_ANY = 255
    const val CLASS_IN = 1
    const val CLASS_ANY = 255

    data class ParsedName(val name: String, val nextOffset: Int)

    data class Question(val name: String, val type: Int, val questionClass: Int)

    data class Record(
        val name: String,
        val type: Int,
        val rdata: ByteArray,
        val ttl: Int = 120,
        val recordClass: Int = CLASS_IN,
    )

    /** 将域名编码为不带压缩指针的 DNS 名称字节。 */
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

    /** 解析指定偏移处的 DNS 名称，支持标签序列与压缩指针。 */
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

    /** 统一为小写并保留末尾点，用于查询名匹配。 */
    fun normalizeName(name: String): String {
        val trimmed = name.trim().trimEnd('.')
        return if (trimmed.isEmpty()) "." else trimmed.lowercase(Locale.US) + "."
    }

    /** 解析 DNS 查询报文；响应报文或格式错误时返回 null。 */
    fun parseQuery(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): List<Question>? {
        val end = offset + length
        if (offset < 0 || length < 12 || end > data.size) return null
        val flags = readU16(data, offset + 2)
        if ((flags and 0x8000) != 0) return null
        val questionCount = readU16(data, offset + 4)
        if (questionCount <= 0) return emptyList()
        var cursor = offset + 12
        val questions = ArrayList<Question>(minOf(questionCount, 16))
        repeat(questionCount) {
            if (cursor >= end) return null
            val parsed = runCatching { parseName(data, cursor) }.getOrNull() ?: return null
            cursor = parsed.nextOffset
            if (cursor + 4 > end) return null
            val type = readU16(data, cursor)
            val questionClass = readU16(data, cursor + 2)
            cursor += 4
            questions += Question(normalizeName(parsed.name), type, questionClass)
        }
        return questions
    }

    /** 构造响应报文；问题区留空，记录依次写入回答区与附加区。 */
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
        return Record(name = name, type = TYPE_SRV, rdata = rdata, ttl = ttl)
    }

    fun txtRecord(name: String, entries: List<Pair<String, String>>, ttl: Int = 120): Record {
        val rdata = ByteArrayOutputStream()
        for ((key, value) in entries) {
            val raw = "$key=$value".toByteArray(MDNS_UTF8)
            val length = txtChunkLength(raw)
            rdata.write(length)
            rdata.write(raw, 0, length)
        }
        return Record(name = name, type = TYPE_TXT, rdata = rdata.toByteArray(), ttl = ttl)
    }

    fun aRecord(name: String, address: ByteArray, ttl: Int = 120): Record {
        require(address.size == 4) { "A 记录地址必须是 4 字节 IPv4" }
        return Record(name = name, type = TYPE_A, rdata = address.copyOf(), ttl = ttl)
    }

    private fun txtChunkLength(raw: ByteArray): Int {
        if (raw.size <= 255) return raw.size
        var end = 255
        // 避免截断在多字节 UTF-8 字符中间
        while (end > 0 && (raw[end].toInt() and 0xC0) == 0x80) end--
        return if (end > 0) end else 255
    }

    private fun ByteArrayOutputStream.writeRecord(record: Record) {
        write(encodeName(record.name))
        writeU16(record.type)
        writeU16(record.recordClass and 0x7FFF)
        writeU32(record.ttl)
        writeU16(record.rdata.size)
        write(record.rdata)
    }

    private fun ByteArrayOutputStream.writeU16(value: Int) {
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeU32(value: Int) {
        write((value ushr 24) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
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
