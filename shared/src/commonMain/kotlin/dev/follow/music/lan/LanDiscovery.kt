package dev.follow.music.lan

import dev.follow.music.core.FollowLanDeviceInfo

/** 局域网中发现的一台 Follow 设备：名称、平台与推送服务地址。 */
data class LanFollowPeer(
    val id: String,
    val name: String,
    val platform: String,
    val address: String,
    val port: Int,
    val protocolVersion: Int,
    /** 对方是否已开启局域网互联，用于在设备列表中提示能否发起配对。 */
    val linkEnabled: Boolean = false,
)

/** 局域网中发现的一台 DLNA 媒体渲染器及其 AVTransport 控制地址。 */
data class DlnaRenderer(
    val id: String,
    val name: String,
    val address: String,
    val controlUrl: String,
    val location: String,
)

/**
 * 局域网设备发现与广告。
 *
 * Follow 设备通过 mDNS 服务广告自身并互相发现；DLNA 设备通过 SSDP 发现，
 * 再读取设备描述定位 AVTransport 控制地址。实现只在 JVM 侧存在，
 * Android 与桌面端共用同一份实现。
 */
interface LanDiscovery {
    /** 注册 mDNS 服务；重复调用时先撤销旧注册。 */
    suspend fun advertise(info: FollowLanDeviceInfo, port: Int)

    /** 撤销 mDNS 注册并释放底层资源。 */
    fun stopAdvertising()

    /** 在超时时间内监听 mDNS 服务并返回除 [selfId] 外的 Follow 设备。 */
    suspend fun discoverFollowDevices(timeoutMs: Long, selfId: String): List<LanFollowPeer>

    /** 通过 SSDP 查找同一网络内的 DLNA 媒体渲染器。 */
    suspend fun discoverDlnaRenderers(timeoutMs: Long): List<DlnaRenderer>

    /** 本机用于局域网互通的 IPv4 地址；找不到时返回 null。 */
    fun localAddress(): String?

    /** 释放广告与发现使用的全部资源。 */
    fun close()
}

/** 创建平台共享的局域网发现实现。 */
expect fun createLanDiscovery(): LanDiscovery

/**
 * 获取 Android 的 WifiManager 多播锁；其他平台返回 null。
 *
 * 返回的 [AutoCloseable] 在关闭时释放锁，调用方必须在广告或扫描结束后关闭。
 */
expect fun acquireLanMulticastLock(): AutoCloseable?

/** 把已创建的局域网组播 socket 绑定到指定网卡对应的系统网络；桌面端无额外绑定返回 true。 */
expect fun bindLanSocketToNetwork(socket: Any, interfaceName: String): Boolean

/** 当前系统 Wi-Fi 或以太网接口名；无法取得时返回 null。 */
expect fun preferredLanInterfaceName(): String?

/** 本机在局域网中展示的设备名称。 */
expect fun lanDeviceName(): String

/** 本机平台名称，用于设备列表与接收面板展示。 */
expect fun lanPlatformLabel(): String
