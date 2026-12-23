package dev.follow.music.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 读取备份压缩包允许的最大字节数，避免选中异常大的文件占满内存。 */
private const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024

/** 解压后总字节数上限，防止压缩包用小体积放大出大量数据。 */
private const val MAX_UNZIPPED_BYTES = 128L * 1024 * 1024

/** 单个压缩包允许的最大条目数。 */
private const val MAX_ZIP_ENTRIES = 512

actual object BackupArchive {

    actual fun zip(entries: Map<String, ByteArray>): ByteArray? = runCatching {
        if (entries.size > MAX_ZIP_ENTRIES) return null
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, bytes) in entries) {
                val entry = ZipEntry(name)
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        output.toByteArray()
    }.getOrNull()

    actual fun unzip(bytes: ByteArray): Map<String, ByteArray>? = runCatching {
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                if (entries.size >= MAX_ZIP_ENTRIES) return null
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_UNZIPPED_BYTES) return null
                    output.write(buffer, 0, read)
                }
                entries[entry.name] = output.toByteArray()
                zip.closeEntry()
            }
        }
        entries
    }.getOrNull()

    actual fun readLocalCovers(): Map<String, ByteArray> = runCatching {
        val directory = coversDirectory()
        if (!directory.isDirectory) return emptyMap()
        directory.listFiles().orEmpty()
            .filter { it.isFile && it.length() > 0L }
            .associate { it.name to it.readBytes() }
    }.getOrDefault(emptyMap())

    actual fun writeLocalCovers(covers: Map<String, ByteArray>): Boolean = runCatching {
        val target = coversDirectory()
        val staging = File(target.parentFile, target.name + ".restore")
        staging.deleteRecursively()
        if (covers.isEmpty()) {
            target.deleteRecursively()
            return true
        }
        staging.mkdirs()
        for ((name, bytes) in covers) {
            if (name.isBlank() || name.contains('/') || name.contains('\\')) return false
            File(staging, name).writeBytes(bytes)
        }
        target.deleteRecursively()
        if (!staging.renameTo(target)) {
            // 目标目录已存在时部分文件系统不支持目录替换，改为直接写入目标目录。
            val copied = runCatching {
                target.mkdirs()
                covers.forEach { (name, bytes) -> File(target, name).writeBytes(bytes) }
                true
            }.getOrDefault(false)
            staging.deleteRecursively()
            return copied
        }
        true
    }.getOrDefault(false)

    actual fun localCoverUrl(fileName: String): String =
        File(coversDirectory(), fileName).toURI().toString()

    private fun coversDirectory(): File = File(StoragePaths.root(), StoragePaths.COVER_DIR)
}

actual fun pickBackupSaveFile(suggestedName: String, onPicked: (String?) -> Unit) {
    val chosen = showFileDialog(title = "保存备份", mode = FileDialog.SAVE, suggestedName = suggestedName)
    onPicked(chosen?.firstOrNull()?.toURI()?.toString())
}

actual fun pickBackupRestoreFile(onPicked: (String?) -> Unit) {
    val chosen = showFileDialog(title = "选择备份文件", mode = FileDialog.LOAD)
    onPicked(chosen?.firstOrNull()?.toURI()?.toString())
}

actual suspend fun writeBackupToDocument(uri: String, bytes: ByteArray): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val target = fileOf(uri) ?: return@runCatching false
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

actual suspend fun readBackupFromDocument(uri: String): ByteArray? =
    withContext(Dispatchers.IO) {
        runCatching {
            val target = fileOf(uri) ?: return@runCatching null
            target.inputStream().use { readLimited(it) }
        }.getOrNull()
    }

/** 把文件选择器返回的地址还原为文件；只接受本地路径与 file 地址。 */
internal fun fileOf(uri: String): File? = runCatching {
    if (uri.startsWith("file:", ignoreCase = true)) {
        File(URI(uri))
    } else {
        File(uri)
    }
}.getOrNull()

/** 弹出系统文件对话框，返回所选文件；取消时返回 null。 */
internal fun showFileDialog(
    title: String,
    mode: Int,
    suggestedName: String? = null,
    multiple: Boolean = false,
): List<File>? {
    val dialog = FileDialog(null as Frame?, title, mode)
    if (suggestedName != null) dialog.file = suggestedName
    dialog.isMultipleMode = multiple
    dialog.isVisible = true
    val files = dialog.files?.toList().orEmpty()
    val directory = dialog.directory ?: return null
    return files.map { File(directory, it.name) }.takeIf { it.isNotEmpty() }
}

private fun readLimited(stream: InputStream): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var total = 0L
    while (true) {
        val read = stream.read(buffer)
        if (read < 0) break
        total += read
        if (total > MAX_ARCHIVE_BYTES) return null
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}
