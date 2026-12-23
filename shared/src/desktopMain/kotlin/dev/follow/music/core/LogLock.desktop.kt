package dev.follow.music.core

private val logLock = Any()

internal actual fun <T> synchronizedLog(block: () -> T): T = synchronized(logLock) { block() }
