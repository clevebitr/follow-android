package dev.follow.music.platform

/**
 * 将运行日志导出到用户可访问的位置。
 *
 * 日志默认保存在应用私有目录，用户难以取出或直接发送；
 * 导出到系统「下载」目录后，可通过文件管理器或连接电脑读取。
 *
 * 返回导出后的文件路径；失败（例如旧系统缺少存储权限）时返回 null。
 */
expect fun exportLogToDownloads(fileName: String, content: String): String?

/** 唤起系统分享面板发送纯文本；没有可用目标或启动失败时返回 false。 */
expect fun sharePlainText(text: String, chooserTitle: String): Boolean
