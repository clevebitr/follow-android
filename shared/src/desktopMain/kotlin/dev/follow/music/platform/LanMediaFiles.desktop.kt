package dev.follow.music.platform

import dev.follow.music.lan.LanByteSource
import dev.follow.music.lan.audioContentTypeForFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.URI

/** 桌面端本地音频读取：本地曲目与音频缓存都使用 file URI，直接打开文件并跳到偏移。 */
actual object LanMediaFiles {

    actual suspend fun length(uri: String): Long? = withContext(Dispatchers.IO) {
        runCatching { fileOf(uri)?.takeIf(File::isFile)?.length() }.getOrNull()
    }

    actual suspend fun contentType(uri: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = fileOf(uri)
            audioContentTypeForFileName(file?.name ?: uri)
        }.getOrNull()
    }

    actual suspend fun open(uri: String, start: Long): LanByteSource? = withContext(Dispatchers.IO) {
        if (start < 0L) return@withContext null
        val file = runCatching { fileOf(uri) }.getOrNull() ?: return@withContext null
        if (!file.isFile || start > file.length()) return@withContext null
        val stream = runCatching {
            FileInputStream(file).apply { if (start > 0L) channel.position(start) }
        }.getOrNull() ?: return@withContext null
        DesktopByteSource(stream)
    }

    private fun fileOf(uri: String): File? =
        runCatching { File(URI(uri)) }.getOrNull()

    private class DesktopByteSource(private val input: InputStream) : LanByteSource {
        override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            withContext(Dispatchers.IO) { input.read(buffer, offset, length) }

        override suspend fun close() {
            withContext(Dispatchers.IO) { runCatching { input.close() } }
        }
    }
}
