package dev.follow.music.lan

import java.net.InetAddress

/** 桌面端没有 Android 的 WifiManager 多播锁，组播由系统网络栈直接处理。 */
actual fun acquireLanMulticastLock(): AutoCloseable? = null

actual fun lanDeviceName(): String =
    System.getenv("COMPUTERNAME")?.trim()?.takeIf { it.isNotEmpty() }
        ?: runCatching { InetAddress.getLocalHost().hostName }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        ?: "Follow 桌面端"

actual fun lanPlatformLabel(): String =
    System.getProperty("os.name").orEmpty().trim().ifEmpty { "桌面端" }

actual fun preferredLanInterfaceName(): String? = null

actual fun bindLanSocketToNetwork(socket: Any, interfaceName: String): Boolean = true
