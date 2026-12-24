package dev.follow.music.platform

import dev.follow.music.core.AppLog
import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder

/**
 * 桌面端实现：用系统默认浏览器打开哔哩哔哩搜索页。
 *
 * 只把关键词交给网页，由用户选择视频后再分享回本应用；
 * 打开失败时只记录日志，不中断用户当前操作。
 */
actual fun openBilibiliSearch(keyword: String) {
    val query = keyword.trim()
    if (query.isEmpty()) return
    val encoded = URLEncoder.encode(query, "UTF-8")
    val url = "https://search.bilibili.com/all?keyword=$encoded"
    val opened = runCatching {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
            true
        } else {
            false
        }
    }.getOrDefault(false)
    if (!opened) {
        val fallback = runCatching {
            ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start()
            true
        }.getOrDefault(false)
        if (!fallback) AppLog.warn("external", "无法打开哔哩哔哩搜索：$query")
    }
}
