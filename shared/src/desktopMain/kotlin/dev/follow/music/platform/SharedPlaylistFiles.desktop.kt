package dev.follow.music.platform

import java.awt.FileDialog
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File

/**
 * 桌面端实现：导入通过系统文件对话框读取文本；分享改为写入系统剪贴板。
 */
actual fun pickSharedPlaylistFile(onLoaded: (String?) -> Unit) {
    val chosen = runCatching {
        showFileDialog(title = "选择歌单文件", mode = FileDialog.LOAD)
    }.getOrNull()?.firstOrNull()
    val text = chosen?.let { file -> runCatching { file.readText() }.getOrNull() }
    onLoaded(text)
}

actual fun shareSharedPlaylistFile(fileName: String, content: String): Boolean = runCatching {
    // 桌面端没有分享面板：把内容复制到剪贴板，用户可直接粘贴为文件。
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(content), null)
    true
}.getOrDefault(false)
