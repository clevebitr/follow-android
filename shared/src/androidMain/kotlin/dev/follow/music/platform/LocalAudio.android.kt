package dev.follow.music.platform

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import dev.follow.music.core.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// 本地音频用持久化 URI 引用，封面写私有目录并转 file://
// agents see: .agents/memories/codes/platform-LocalAudio.md#本地音频导入与播放
/**
 * 本地音频文件选择器的结果桥。
 *
 * 系统文件选择器必须在 Activity 进入 STARTED 前注册，由 MainActivity 注册到启动器上；
 * 选择结果回到这里时立刻申请持久化读权限，再把 URI 字符串交给共享层。
 */
object LocalAudioPicker {
    private var launcher: ActivityResultLauncher<Array<String>>? = null
    private var pending: ((List<String>) -> Unit)? = null

    fun attach(launcher: ActivityResultLauncher<Array<String>>) {
        this.launcher = launcher
    }

    fun launch(onPicked: (List<String>) -> Unit) {
        val target = launcher
        if (target == null) {
            onPicked(emptyList())
            return
        }
        pending = onPicked
        runCatching { target.launch(arrayOf("audio/*")) }
            .onFailure {
                pending = null
                onPicked(emptyList())
            }
    }

    /** 选择器返回：空列表表示用户取消；每个文件都尝试拿持久化读权限。 */
    fun deliver(uris: List<Uri>) {
        val callback = pending ?: return
        pending = null
        if (uris.isEmpty()) {
            callback(emptyList())
            return
        }
        val resolver = AppContextHolder.context.contentResolver
        var persistFailed = false
        val strings = uris.map { uri ->
            val granted = runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (!granted) {
                persistFailed = true
                AppLog.warn("import", "本地音频未能取得持久化读权限：$uri")
            }
            uri.toString()
        }
        if (persistFailed) {
            // 拿不到长期读权限的文件重启后会打不开，当场提醒用户自行确认。
            runCatching {
                Toast.makeText(
                    AppContextHolder.context,
                    "部分文件未能获得长期读取权限，重启应用后可能需要重新导入",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        callback(strings)
    }
}

actual fun pickLocalAudioFiles(onPicked: (List<String>) -> Unit) = LocalAudioPicker.launch(onPicked)

actual suspend fun readLocalAudioMetadata(uri: String, coverName: String): LocalAudioMetadata? =
    withContext(Dispatchers.IO) {
        runCatching { readMetadata(uri, coverName) }.getOrNull()
    }

private fun readMetadata(uri: String, coverName: String): LocalAudioMetadata? {
    val context = AppContextHolder.context
    val parsed = Uri.parse(uri)
    val displayName = queryDisplayName(context, parsed)
    val fallbackTitle = displayName
        ?.substringBeforeLast('.')
        ?.trim()
        .orEmpty()
        .ifBlank { "本地音频" }

    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, parsed)
        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: fallbackTitle
        val artist = (
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            ).orEmpty().trim()
        val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?: 0L
        // 个别文件的封面标签损坏时不让整首导入失败，只丢封面。
        val coverUrl = runCatching { retriever.embeddedPicture }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { bytes -> saveLocalCover(context, coverName, bytes) }

        LocalAudioMetadata(
            title = title,
            artist = artist,
            album = album,
            durationMs = duration,
            coverUrl = coverUrl,
        )
    } finally {
        runCatching { retriever.release() }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) cursor.getString(index) else null
        }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

private fun saveLocalCover(context: Context, coverName: String, bytes: ByteArray): String? = runCatching {
    val dir = coversDirectory(context).apply { mkdirs() }
    val extension = if (isPng(bytes)) "png" else "jpg"
    val file = File(dir, "$coverName.$extension")
    listOf("jpg", "png")
        .filter { it != extension }
        .map { File(dir, "$coverName.$it") }
        .filter { it.exists() }
        .forEach { it.delete() }
    file.writeBytes(bytes)
    Uri.fromFile(file).toString()
}.getOrNull()

private fun coversDirectory(context: Context): File =
    File(context.filesDir, "follow/$COVER_DIR")

private fun isPng(bytes: ByteArray): Boolean =
    bytes.size >= 4 &&
        bytes[0] == 0x89.toByte() &&
        bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() &&
        bytes[3] == 0x47.toByte()

actual fun deleteLocalCover(coverUrl: String?) {
    val raw = coverUrl?.takeIf { it.isNotBlank() } ?: return
    val uri = Uri.parse(raw)
    if (uri.scheme != "file") return
    val path = uri.path ?: return
    val directory = coversDirectory(AppContextHolder.context).canonicalFile
    val file = File(path).canonicalFile
    if (file.parentFile == directory) {
        runCatching { file.delete() }
    }
}

actual fun clearLocalCovers() {
    runCatching { coversDirectory(AppContextHolder.context).deleteRecursively() }
}

private const val COVER_DIR = "covers"
