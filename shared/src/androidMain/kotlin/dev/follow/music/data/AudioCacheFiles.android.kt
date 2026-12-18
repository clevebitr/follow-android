package dev.follow.music.data

import dev.follow.music.platform.StoragePaths
import java.io.File

/** 音频缓存目录为 `filesDir/follow/audio-cache`，文件名取曲目 id 的可用字符。 */
actual object AudioCacheFiles {

    private val directory: File
        get() = File(StoragePaths.root(), "audio-cache").apply { mkdirs() }

    actual fun uriOf(trackId: String): String? {
        val file = File(directory, fileNameOf(trackId))
        if (!file.isFile || file.length() <= 0L) return null
        return file.toURI().toString()
    }

    actual fun write(trackId: String, bytes: ByteArray) {
        val target = File(directory, fileNameOf(trackId))
        val temp = File(directory, target.name + ".tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            target.writeBytes(bytes)
            temp.delete()
        }
    }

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
}
