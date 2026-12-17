package dev.follow.music.platform

import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.FileProvider
import java.io.File

/**
 * 文件选择器的回调入口。
 *
 * 系统文件选择器必须在 Activity 进入 STARTED 之前注册，因此由 MainActivity 注册后保存到这里；
 * 共享层的按钮只发起一次选择并接收文本回调，无法取得选择器时按取消处理。
 */
object SharedPlaylistPicker {
    private var launcher: ActivityResultLauncher<Array<String>>? = null
    private var pending: ((String?) -> Unit)? = null

    fun attach(launcher: ActivityResultLauncher<Array<String>>) {
        this.launcher = launcher
    }

    fun launch(onLoaded: (String?) -> Unit) {
        val target = launcher
        if (target == null) {
            onLoaded(null)
            return
        }
        pending = onLoaded
        runCatching { target.launch(arrayOf("application/json", "text/plain")) }
            .onFailure {
                pending = null
                onLoaded(null)
            }
    }

    /** 选择器返回后取出文本；[uri] 为空表示用户取消。 */
    fun deliver(uri: Uri?) {
        val callback = pending ?: return
        pending = null
        callback(uri?.let { readText(it) })
    }

    private fun readText(uri: Uri): String? = runCatching {
        AppContextHolder.context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader().readText()
        }
    }.getOrNull()
}

actual fun pickSharedPlaylistFile(onLoaded: (String?) -> Unit) = SharedPlaylistPicker.launch(onLoaded)

actual fun shareSharedPlaylistFile(fileName: String, content: String): Boolean {
    val context = AppContextHolder.context
    return runCatching {
        // 分享面板异步读取文件：先把内容写入缓存目录，再通过 FileProvider 授予读权限。
        val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(content)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "分享歌单").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
}

/** 与 file_paths.xml 中的 cache-path 保持一致。 */
private const val SHARE_DIR = "share"
