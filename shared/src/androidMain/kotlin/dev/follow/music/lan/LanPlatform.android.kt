package dev.follow.music.lan

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import dev.follow.music.platform.AppContextHolder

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
