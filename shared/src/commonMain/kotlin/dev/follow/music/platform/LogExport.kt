package dev.follow.music.platform

/**
 * 把运行日志导出到用户能拿到的地方。
 *
 * 日志平时留在应用私有目录，用户既不方便取，也没法直接发出来；
 * 导出到系统「下载」目录后，文件管理器和电脑都能读到。
 *
 * 返回写好的文件路径；失败（例如旧系统没有存储权限）时返回 null。
 */
expect fun exportLogToDownloads(fileName: String, content: String): String?
