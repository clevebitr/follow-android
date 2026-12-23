package dev.follow.music.platform

import android.net.Uri
import android.provider.OpenableColumns
import dev.follow.music.lan.LanByteSource
import dev.follow.music.lan.audioContentTypeForFileName
import dev.follow.music.lan.normalizeAudioContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Android 本地音频读取：file URI 直接打开文件，content URI 通过 ContentResolver 打开。
 *
 * Range 请求由调用方先算出起始偏移，这里跳过后返回剩余字节流；
 * 无法取得长度的 content URI 返回 null，由代理按完整内容返回。
 */
actual object LanMediaFiles {

    actual suspend fun length(uri: String): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(uri)
            when (parsed.scheme?.lowercase()) {
                "file" -> parsed.path?.let { File(it).takeIf(File::isFile)?.length() }
                "content" -> AppContextHolder.context.contentResolver
                    .openAssetFileDescriptor(parsed, "r")
                    ?.use { descriptor -> descriptor.length.takeIf { it >= 0L } }
                else -> null
            }
        }.getOrNull()
    }

    actual suspend fun contentType(uri: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(uri)
            when (parsed.scheme?.lowercase()) {
                "file" -> parsed.path?.let { audioContentTypeForFileName(it) }
                "content" -> {
                    val resolver = AppContextHolder.context.contentResolver
                    val mime = normalizeAudioContentType(resolver.getType(parsed))
                    mime ?: displayName(parsed)?.let { audioContentTypeForFileName(it) }
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun displayName(uri: Uri): String? = runCatching {
        AppContextHolder.context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            }
    }.getOrNull()

    actual suspend fun open(uri: String, start: Long): LanByteSource? = withContext(Dispatchers.IO) {
        if (start < 0L) return@withContext null
        val stream = runCatching {
            val parsed = Uri.parse(uri)
            when (parsed.scheme?.lowercase()) {
                "file" -> parsed.path?.let { path ->
                    val file = File(path)
                    if (!file.isFile) return@runCatching null
                    FileInputStream(file).apply {
                        if (start > 0L) channel.position(start)
                    }
                }
                "content" -> AppContextHolder.context.contentResolver.openInputStream(parsed)?.also { input ->
                    skipFully(input, start)
                }
                else -> null
            }
        }.getOrNull() ?: return@withContext null
        AndroidByteSource(stream)
    }

    /** InputStream.skip 可能一次跳不满，循环跳到目标偏移或流末尾。 */
    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else if (input.read() < 0) {
                return
            } else {
                remaining--
            }
        }
    }

    private class AndroidByteSource(private val input: InputStream) : LanByteSource {
        override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            withContext(Dispatchers.IO) { input.read(buffer, offset, length) }

        override suspend fun close() {
            withContext(Dispatchers.IO) { runCatching { input.close() } }
        }
    }
}
