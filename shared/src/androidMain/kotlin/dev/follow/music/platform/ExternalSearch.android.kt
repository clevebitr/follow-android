package dev.follow.music.platform

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import dev.follow.music.core.AppLog

/**
 * Android 侧：优先打开哔哩哔哩客户端的搜索页，装不了再退回浏览器。
 *
 * 目标进程可能不存在（未安装、被停用），因此每一步失败后都要继续尝试下一种方式，
 * 全部失败时只写日志，不打断用户当前操作。
 */
actual fun openBilibiliSearch(keyword: String) {
    val query = keyword.trim()
    if (query.isEmpty()) return

    val context = AppContextHolder.context
    val encoded = Uri.encode(query)

    val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("bilibili://search?keyword=$encoded"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://search.bilibili.com/all?keyword=$encoded"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    for (intent in listOf(appIntent, webIntent)) {
        try {
            context.startActivity(intent)
            return
        } catch (error: ActivityNotFoundException) {
            // 换下一种方式
        } catch (error: SecurityException) {
            // 换下一种方式
        }
    }

    AppLog.warn("external", "无法唤起哔哩哔哩搜索：$query")
}
