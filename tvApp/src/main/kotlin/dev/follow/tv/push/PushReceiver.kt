package dev.follow.tv.push

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import dev.follow.tv.core.FollowDeviceInfo
import dev.follow.tv.core.LanPushPayload
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

private const val MULTICAST_LOCK_TAG = "follow-tv-lan"
private const val DEFAULT_ROUTE_PROBE_HOST = "8.8.8.8"
private const val DEFAULT_ROUTE_PROBE_PORT = 80
private val EXCLUDED_INTERFACE_MARKERS = listOf(
    "rmnet",
    "ccmni",
    "clat",
    "pdp",
    "tun",
    "tap",
    "docker",
    "veth",
    "virbr",
    "dummy",
)

/** TV 端局域网推送服务的当前状态，供界面展示。 */
data class PushStatus(
    val running: Boolean = false,
    val advertising: Boolean = false,
    val port: Int? = null,
    val address: String? = null,
    val deviceName: String = "",
    val error: String? = null,
)

/**
 * TV 端推送接收宿主。
 *
 * [configure] 按前台与接收开关的期望状态在控制线程顺序启停 HTTP 服务与 mDNS 响应器，
 * 仅在两者都满足时运行并持有组播锁；状态变化通过主线程回调 [onStatusChanged]。
 */
class PushReceiver(
    context: Context,
    private val deviceInfo: () -> FollowDeviceInfo,
    private val onIncoming: (LanPushPayload, String) -> Boolean,
    private val onStatusChanged: (PushStatus) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val controlLock = Any()
    private val statusLock = Any()
    private val worker: ExecutorService = Executors.newSingleThreadExecutor(ThreadFactory { runnable ->
        Thread(runnable, "follow-push-control").apply { isDaemon = true }
    })

    @Volatile
    private var desiredForeground = false

    @Volatile
    private var desiredReceive = false

    @Volatile
    private var desiredVersion = 0L

    @Volatile
    private var shutdownRequested = false

    @Volatile
    private var statusValue = PushStatus(deviceName = currentDeviceName())

    // 以下字段只在控制线程读写
    private var httpServer: HttpPushServer? = null
    private var mdnsResponder: MdnsResponder? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    val status: PushStatus
        get() = statusValue

    /** 记录期望状态并排队同步服务；须在主线程调用。 */
    fun configure(foreground: Boolean, receiveEnabled: Boolean) {
        synchronized(controlLock) {
            if (shutdownRequested) return
            desiredForeground = foreground
            desiredReceive = receiveEnabled
            desiredVersion++
        }
        runCatching { worker.execute { syncToLatest() } }
    }

    /** 排队停止全部服务并关闭控制线程；供 Activity 销毁时调用。 */
    fun shutdown() {
        val queued = synchronized(controlLock) {
            if (shutdownRequested) return
            shutdownRequested = true
            desiredForeground = false
            desiredReceive = false
            desiredVersion++
            runCatching { worker.execute { syncToLatest() } }.isSuccess
        }
        if (queued) {
            runCatching { worker.shutdown() }
        } else {
            runCatching { worker.shutdownNow() }
        }
    }

    private fun syncToLatest() {
        while (true) {
            val version: Long
            val shouldRun: Boolean
            synchronized(controlLock) {
                version = desiredVersion
                shouldRun = desiredForeground && desiredReceive
            }
            if (shouldRun) startServices() else stopServices()
            synchronized(controlLock) {
                if (desiredVersion == version) return
            }
        }
    }

    private fun startServices() {
        if (httpServer != null && mdnsResponder != null) return
        if (httpServer != null || mdnsResponder != null) stopServices()
        val info = runCatching { deviceInfo() }.getOrNull()
        if (info == null) {
            publishStatus(
                PushStatus(
                    deviceName = currentDeviceName(),
                    error = "无法读取设备信息",
                )
            )
            return
        }
        val address = findLocalIpv4()
        if (address == null) {
            publishStatus(
                PushStatus(
                    deviceName = info.name,
                    error = "未找到可用的局域网地址",
                )
            )
            return
        }
        val lock = acquireMulticastLock()
        var server: HttpPushServer? = null
        var responder: MdnsResponder? = null
        try {
            val createdServer = HttpPushServer(
                deviceInfo = { deviceInfo() },
                canReceive = { canReceiveNow() },
                onPush = { payload, remoteIp -> onIncoming(payload, remoteIp) },
            )
            val port = createdServer.start()
            server = createdServer
            val createdResponder = MdnsResponder(
                info = info,
                servicePort = port,
                localAddress = address,
            )
            createdResponder.start()
            responder = createdResponder
            httpServer = createdServer
            mdnsResponder = createdResponder
            multicastLock = lock
            publishStatus(
                PushStatus(
                    running = true,
                    advertising = createdResponder.isRunning,
                    port = port,
                    address = address,
                    deviceName = info.name,
                    error = null,
                )
            )
        } catch (error: Exception) {
            runCatching { responder?.stop() }
            runCatching { server?.stop() }
            releaseMulticastLock(lock)
            publishStatus(
                PushStatus(
                    deviceName = info.name,
                    error = describeError("推送服务启动失败", error),
                )
            )
        }
    }

    private fun stopServices() {
        val responder = mdnsResponder
        val server = httpServer
        val lock = multicastLock
        mdnsResponder = null
        httpServer = null
        multicastLock = null
        if (responder != null) runCatching { responder.stop() }
        if (server != null) runCatching { server.stop() }
        releaseMulticastLock(lock)
        publishStatus(
            PushStatus(
                running = false,
                advertising = false,
                port = null,
                address = null,
                deviceName = currentDeviceName(),
                error = null,
            )
        )
    }

    private fun canReceiveNow(): Boolean =
        desiredForeground && desiredReceive && !shutdownRequested

    private fun publishStatus(next: PushStatus) {
        synchronized(statusLock) {
            if (statusValue == next) return
            statusValue = next
        }
        runCatching {
            mainHandler.post { runCatching { onStatusChanged(next) } }
        }
    }

    private fun currentDeviceName(): String =
        runCatching { deviceInfo().name }.getOrDefault("")

    private fun describeError(prefix: String, error: Throwable): String {
        val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        return "$prefix：$detail"
    }

    private fun acquireMulticastLock(): WifiManager.MulticastLock? {
        val wifi = runCatching {
            appContext.getApplicationContext().getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull() ?: return null
        return runCatching {
            val lock = wifi.createMulticastLock(MULTICAST_LOCK_TAG)
            lock.setReferenceCounted(false)
            lock.acquire()
            lock
        }.getOrNull()
    }

    private fun releaseMulticastLock(lock: WifiManager.MulticastLock?) {
        if (lock == null) return
        runCatching {
            if (lock.isHeld) lock.release()
        }
    }

    private fun findLocalIpv4(): String? {
        var bestRank = Int.MAX_VALUE
        var bestAddress: String? = null
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
        if (interfaces != null) {
            while (interfaces.hasMoreElements()) {
                val iface = runCatching { interfaces.nextElement() }.getOrNull() ?: continue
                val name = runCatching { iface.name }.getOrNull().orEmpty()
                if (isExcludedInterface(name)) continue
                if (!runCatching { iface.isUp }.getOrDefault(false)) continue
                if (runCatching { iface.isLoopback }.getOrDefault(false)) continue
                val pointToPoint = runCatching { iface.isPointToPoint }.getOrDefault(false)
                val addresses = runCatching { iface.inetAddresses }.getOrNull() ?: continue
                while (addresses.hasMoreElements()) {
                    val address = runCatching { addresses.nextElement() }.getOrNull() ?: continue
                    if (address !is Inet4Address) continue
                    if (address.isLoopbackAddress || address.isLinkLocalAddress ||
                        address.isAnyLocalAddress || address.isMulticastAddress
                    ) {
                        continue
                    }
                    val host = runCatching { address.hostAddress }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: continue
                    val rank = when {
                        address.isSiteLocalAddress && !pointToPoint -> 0
                        address.isSiteLocalAddress -> 1
                        !pointToPoint -> 2
                        else -> 3
                    }
                    if (rank < bestRank) {
                        bestRank = rank
                        bestAddress = host
                    }
                }
            }
        }
        return bestAddress ?: defaultRouteAddress()
    }

    private fun isExcludedInterface(name: String): Boolean {
        if (name.isEmpty()) return false
        val lower = name.lowercase(Locale.US)
        return EXCLUDED_INTERFACE_MARKERS.any { lower.contains(it) }
    }

    private fun defaultRouteAddress(): String? {
        val socket = runCatching { DatagramSocket() }.getOrNull() ?: return null
        return try {
            socket.connect(InetSocketAddress(DEFAULT_ROUTE_PROBE_HOST, DEFAULT_ROUTE_PROBE_PORT))
            val address = socket.localAddress
            if (address is Inet4Address && !address.isAnyLocalAddress &&
                !address.isLoopbackAddress && !address.isLinkLocalAddress
            ) {
                address.hostAddress
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { socket.close() }
        }
    }
}
