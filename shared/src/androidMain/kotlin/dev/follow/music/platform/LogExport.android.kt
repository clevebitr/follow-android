package dev.follow.music.platform

import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * 导出日志的 Android 实现。
 *
 * API 29 及以上通过 MediaStore 的 Downloads 集合写入，不需要存储权限；
 * 更低版本直接写入公共下载目录，写入失败时返回 null，由界面提示改用分享。
 */
actual fun exportLogToDownloads(fileName: String, content: String): String? {
    val context = AppContextHolder.context

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }
            .getOrNull() ?: return null

        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray())
            } ?: return null
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                null,
                null,
            )
        }.isSuccess
        if (!ok) return null

        return "${Environment.DIRECTORY_DOWNLOADS}/$fileName"
    }

    // Android 10 以下直接写入公共下载目录；缺少存储权限时会失败，由外层返回 null。
    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val file = File(dir, fileName)
    return runCatching {
        dir.mkdirs()
        file.writeText(content)
        file.absolutePath
    }.getOrNull()
}

actual fun sharePlainText(text: String, chooserTitle: String): Boolean {
    val context = AppContextHolder.context
    return runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
}
