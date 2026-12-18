package dev.follow.music.core

/** 串行化运行日志写入：网络线程、主线程与后台写盘会同时写同一份日志。 */
internal expect fun <T> synchronizedLog(block: () -> T): T
