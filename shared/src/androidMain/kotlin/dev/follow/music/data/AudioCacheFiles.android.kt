package dev.follow.music.data

import dev.follow.music.platform.StoragePaths
import java.io.File
import java.io.FileOutputStream

/** 音频缓存目录为 `filesDir/follow/audio-cache`，文件名取曲目 id 的可用字符。 */
actual object AudioCacheFiles {

    private val directory: File
        get() = File(StoragePaths.root(), "audio-cache").apply { mkdirs() }

    actual fun uriOf(trackId: String): String? {
        val file = File(directory, fileNameOf(trackId))
        if (!file.isFile || file.length() <= 0L) return null
        return file.toURI().toString()
    }

    actual fun openWriter(trackId: String): AudioCacheWriter =
        FileCacheWriter(File(directory, fileNameOf(trackId)))

    actual fun delete(trackId: String) {
        runCatching { File(directory, fileNameOf(trackId)).delete() }
    }

    actual fun totalBytes(): Long = directory.listFiles()
        ?.filter { it.isFile && !it.name.endsWith(".tmp") }
        ?.sumOf { it.length() }
        ?: 0L

    actual fun clear(): Long {
        val before = totalBytes()
        directory.listFiles()?.forEach { runCatching { it.delete() } }
        return before
    }

    /** 只保留字母、数字、连字符与下划线，其余字符替换成下划线，长度超限时追加哈希避免重名。 */
    private fun fileNameOf(trackId: String): String {
        val safe = trackId.map { char ->
            if (char.isLetterOrDigit() && char.code < 128 || char == '-' || char == '_') char else '_'
        }.joinToString("")
        return if (safe.length <= 64) safe else safe.take(48) + "_" + trackId.hashCode().toUInt().toString(16)
    }

    /** 先写同目录的 `.tmp` 临时文件，写完改名为正式文件，中断时不会留下半个音频。 */
    private class FileCacheWriter(private val target: File) : AudioCacheWriter {
        private val temp = File(target.parentFile, target.name + ".tmp")
        private val stream = FileOutputStream(temp)
        private var bytes = 0L
        private var closed = false

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            stream.write(buffer, offset, length)
            bytes += length
        }

        override fun close(): Long {
            if (closed) return bytes
            closed = true
            stream.flush()
            stream.close()
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return 0L
                }
            }
            return bytes
        }

        override fun abort() {
            if (closed) return
            closed = true
            runCatching { stream.close() }
            runCatching { temp.delete() }
        }
    }
}
