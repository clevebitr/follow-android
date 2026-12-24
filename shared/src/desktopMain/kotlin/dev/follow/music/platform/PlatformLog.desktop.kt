package dev.follow.music.platform

/**
 * 桌面端实现：把运行日志写到标准错误输出，便于在终端查看。
 *
 * 文件日志仍由 `AppLog` 负责，平台实现不读写文件。
 */
actual fun writePlatformLog(level: String, tag: String, message: String) {
    System.err.println("[$level] $tag: $message")
}
