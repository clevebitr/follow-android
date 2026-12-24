package dev.follow.music.lan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import dev.follow.music.platform.AppContextHolder
import java.net.DatagramSocket

/**
 * Android 侧平台入口：设备名称取机型，多播锁通过 WifiManager 获取。
 *
 * 部分机型与路由器会丢弃组播包，持有 [WifiManager.MulticastLock] 才能稳定收到
 * mDNS 与 SSDP 的组播响应；锁只在广告或扫描期间持有，避免常驻耗电。
 */
actual fun acquireLanMulticastLock(): AutoCloseable? {
    val wifi = runCatching {
        AppContextHolder.context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as? WifiManager
    }.getOrNull() ?: return null
    val lock = runCatching {
        wifi.createMulticastLock("follow-lan-discovery").apply {
            setReferenceCounted(false)
            acquire()
        }
    }.getOrNull() ?: return null
    return AutoCloseable { runCatching { lock.release() } }
}

actual fun lanDeviceName(): String = Build.MODEL?.trim().orEmpty().ifEmpty { "Android 设备" }

actual fun lanPlatformLabel(): String = "Android"

/**
 * 从系统网络列表中定位 Wi-Fi 或以太网对应的 [android.net.Network]。
 *
 * 设备存在 VPN 或虚拟网卡时，应用默认网络可能不是局域网所在网络，
 * 必须把组播 socket 绑定到实际的 Wi-Fi/以太网网络，组播才能收发。
 */
private fun wifiOrEthernetNetworks(): List<Pair<android.net.Network, String>> {
    val context = AppContextHolder.context.applicationContext
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return emptyList()
    val networks = runCatching { manager.allNetworks }.getOrDefault(emptyArray())
    val result = mutableListOf<Pair<android.net.Network, String>>()
    for (network in networks) {
        val caps = runCatching { manager.getNetworkCapabilities(network) }.getOrNull() ?: continue
        val isLanTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        if (!isLanTransport) continue
        val interfaceName = runCatching { manager.getLinkProperties(network)?.interfaceName }.getOrNull()
        if (!interfaceName.isNullOrBlank()) result += network to interfaceName
    }
    return result
}

actual fun preferredLanInterfaceName(): String? = wifiOrEthernetNetworks().firstOrNull()?.second

actual fun bindLanSocketToNetwork(socket: Any, interfaceName: String): Boolean {
    val datagram = socket as? DatagramSocket ?: return false
    val candidates = wifiOrEthernetNetworks()
    val matched = candidates.firstOrNull { it.second == interfaceName } ?: candidates.firstOrNull() ?: return false
    return runCatching { matched.first.bindSocket(datagram) }.isSuccess
}
