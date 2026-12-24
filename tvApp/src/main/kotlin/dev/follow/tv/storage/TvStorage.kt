package dev.follow.tv.storage

import android.content.Context
import dev.follow.tv.core.TvJsonCodec
import dev.follow.tv.core.TvLibrary
import dev.follow.tv.core.TvLyricDocument
import dev.follow.tv.core.TvSettings
import java.io.File
import java.util.Random

/**
 * TV 端本地文件存储。
 *
 * 曲库、设置与歌词缓存都放在应用私有目录 `files/follow-tv` 下，使用 JSON 文本保存；
 * 写入先落到临时文件再改名，避免进程中断留下半截文件。
 */
class TvStorage(context: Context) {

    private val appContext = context.applicationContext
    private val root: File = File(appContext.filesDir, ROOT_NAME).apply { mkdirs() }
    private val libraryFile = File(root, LIBRARY_FILE)
    private val settingsFile = File(root, SETTINGS_FILE)
    private val lyricsDir = File(root, LYRICS_DIR).apply { mkdirs() }
    private val coversDir = File(root, COVERS_DIR).apply { mkdirs() }
    private val audioDir = File(root, AUDIO_DIR).apply { mkdirs() }

    @Synchronized
    fun loadLibrary(): TvLibrary {
        val text = readText(libraryFile) ?: return TvLibrary()
        return TvJsonCodec.decodeLibrary(text)
    }

    @Synchronized
    fun saveLibrary(library: TvLibrary) {
        writeTextAtomic(libraryFile, TvJsonCodec.encodeLibrary(library))
    }

    @Synchronized
    fun loadSettings(): TvSettings {
        val loaded = readText(settingsFile)?.let { TvJsonCodec.decodeSettings(it) }
        val current = loaded ?: TvSettings()
        if (current.deviceId.isNotBlank()) return current
        val created = current.copy(deviceId = newDeviceId())
        saveSettings(created)
        return created
    }

    @Synchronized
    fun saveSettings(settings: TvSettings) {
        writeTextAtomic(settingsFile, TvJsonCodec.encodeSettings(settings))
    }

    @Synchronized
    fun readLyrics(trackId: String): TvLyricDocument? {
        val text = readText(File(lyricsDir, fileName(trackId, "json"))) ?: return null
        return TvJsonCodec.decodeLyricDocument(text)
    }

    @Synchronized
    fun writeLyrics(trackId: String, document: TvLyricDocument) {
        writeTextAtomic(File(lyricsDir, fileName(trackId, "json")), TvJsonCodec.encodeLyricDocument(document))
    }

    @Synchronized
    fun deleteLyrics(trackId: String) {
        runCatching { File(lyricsDir, fileName(trackId, "json")).delete() }
    }

    fun audioCacheFile(trackId: String): File = File(audioDir, fileName(trackId, "m4a"))

    fun coverCacheFile(url: String): File {
        val key = Integer.toHexString(url.hashCode()) + "_" + Integer.toHexString(url.length)
        return File(coversDir, "$key.img")
    }

    fun rootPath(): String = root.absolutePath

    fun cacheSummary(): String = buildString {
        append("曲库文件：${libraryFile.absolutePath}\n")
        append("歌词缓存：${lyricsDir.absolutePath}\n")
        append("封面缓存：${coversDir.absolutePath}\n")
        append("音频缓存：${audioDir.absolutePath}")
    }

    fun clearAudioCache() {
        audioDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun clearCoverCache() {
        coversDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun readText(file: File): String? {
        if (!file.isFile) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun writeTextAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        runCatching {
            temp.writeText(text, Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) {
                    target.writeText(text, Charsets.UTF_8)
                    temp.delete()
                }
            }
        }
    }

    private fun fileName(trackId: String, extension: String): String {
        val safe = trackId.map { ch ->
            if (ch.isLetterOrDigit() && ch.code < 128 || ch == '-' || ch == '_') ch else '_'
        }.joinToString("")
        val suffix = Integer.toHexString(trackId.hashCode())
        val base = if (safe.length <= 40) safe else safe.take(32)
        return "${base}_$suffix.$extension"
    }

    private fun newDeviceId(): String {
        val random = Random()
        return buildString(32) {
            repeat(32) { append("0123456789abcdef"[random.nextInt(16)]) }
        }
    }

    private companion object {
        const val ROOT_NAME = "follow-tv"
        const val LIBRARY_FILE = "library.json"
        const val SETTINGS_FILE = "settings.json"
        const val LYRICS_DIR = "lyrics"
        const val COVERS_DIR = "covers"
        const val AUDIO_DIR = "audio-cache"
    }
}
