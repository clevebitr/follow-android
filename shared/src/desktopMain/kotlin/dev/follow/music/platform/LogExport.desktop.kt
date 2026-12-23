package dev.follow.music.platform

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File

/**
 * 桌面端实现：日志导出到用户下载目录；分享改为写入系统剪贴板。
 *
 * 桌面端没有系统分享面板，复制到剪贴板后由用户自行粘贴。
 */
actual fun exportLogToDownloads(fileName: String, content: String): String? = runCatching {
    val dir = StoragePaths.downloads()
    val file = File(dir, fileName)
    file.writeText(content)
    file.absolutePath
}.getOrNull()

actual fun sharePlainText(text: String, chooserTitle: String): Boolean = runCatching {
    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
    clipboard.setContents(StringSelection(text), null)
    true
}.getOrDefault(false)
