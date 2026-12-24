package dev.follow.music.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/**
 * 桌面端实现：用系统文件对话框选择本地音频，用 jaudiotagger 读取标签与内嵌封面。
 *
 * 选择结果转换为 `file://` 地址交给共享层，与 Android 的 content URI 在共享层内同样处理。
 */
actual fun pickLocalAudioFiles(onPicked: (List<String>) -> Unit) {
    val chosen = runCatching {
        showFileDialog(title = "选择音频文件", mode = java.awt.FileDialog.LOAD, multiple = true)
    }.getOrNull()
    onPicked(chosen.orEmpty().map { it.toURI().toString() })
}

actual suspend fun readLocalAudioMetadata(uri: String, coverName: String): LocalAudioMetadata? =
    withContext(Dispatchers.IO) {
        runCatching { readMetadata(uri, coverName) }.getOrNull()
    }

private fun readMetadata(uri: String, coverName: String): LocalAudioMetadata? {
    val file = fileOf(uri) ?: return null
    if (!file.isFile) return null
    val fallbackTitle = file.nameWithoutExtension.trim().ifBlank { "本地音频" }

    val audioFile = runCatching { AudioFileIO.read(file) }.getOrNull()
    val tag = runCatching { audioFile?.tag }.getOrNull()

    val title = runCatching { tag?.getFirst(FieldKey.TITLE) }.getOrNull()
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: fallbackTitle
    val artist = runCatching {
        tag?.getFirst(FieldKey.ARTIST)?.takeIf { it.isNotBlank() }
            ?: tag?.getFirst(FieldKey.ALBUM_ARTIST)
    }.getOrNull().orEmpty().trim()
    val album = runCatching { tag?.getFirst(FieldKey.ALBUM) }.getOrNull().orEmpty().trim()
    val durationMs = runCatching {
        audioFile?.audioHeader?.trackLength?.toLong()?.times(1000L) ?: 0L
    }.getOrDefault(0L)

    // 封面标签损坏时只忽略封面，不影响整首曲目导入。
    val coverUrl = runCatching { tag?.firstArtwork?.binaryData }.getOrNull()
        ?.takeIf { it.isNotEmpty() }
        ?.let { bytes -> saveLocalCover(coverName, bytes) }

    return LocalAudioMetadata(
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        coverUrl = coverUrl,
    )
}

private fun saveLocalCover(coverName: String, bytes: ByteArray): String? = runCatching {
    val dir = coversDirectory().apply { mkdirs() }
    val extension = if (isPng(bytes)) "png" else "jpg"
    val file = File(dir, "$coverName.$extension")
    listOf("jpg", "png")
        .filter { it != extension }
        .map { File(dir, "$coverName.$it") }
        .filter { it.exists() }
        .forEach { it.delete() }
    file.writeBytes(bytes)
    file.toURI().toString()
}.getOrNull()

private fun coversDirectory(): File = File(StoragePaths.root(), StoragePaths.COVER_DIR)

private fun isPng(bytes: ByteArray): Boolean =
    bytes.size >= 4 &&
        bytes[0] == 0x89.toByte() &&
        bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() &&
        bytes[3] == 0x47.toByte()

actual fun deleteLocalCover(coverUrl: String?) {
    val raw = coverUrl?.takeIf { it.isNotBlank() } ?: return
    val file = runCatching { fileOf(raw) }.getOrNull() ?: return
    val directory = runCatching { coversDirectory().canonicalFile }.getOrNull() ?: return
    val target = runCatching { file.canonicalFile }.getOrNull() ?: return
    if (target.parentFile == directory) {
        runCatching { target.delete() }
    }
}

actual fun clearLocalCovers() {
    runCatching { coversDirectory().deleteRecursively() }
}
