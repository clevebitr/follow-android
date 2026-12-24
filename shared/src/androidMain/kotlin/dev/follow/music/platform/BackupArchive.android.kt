package dev.follow.music.platform

import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 读取备份压缩包允许的最大字节数，避免选中异常大的文件占满内存。 */
private const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024

/** 解压后总字节数上限，防止压缩包用小体积放大出大量数据。 */
private const val MAX_UNZIPPED_BYTES = 128L * 1024 * 1024

/** 单个压缩包允许的最大条目数。 */
private const val MAX_ZIP_ENTRIES = 512

/**
 * 本地备份使用的系统文件选择器入口。
 *
 * 保存选择器与读取选择器必须在 Activity 进入 STARTED 前注册，由 MainActivity 绑定到这里；
 * 共享层的操作先取得 URI 字符串，再在 IO 线程读写内容。
 */
object BackupArchiveLauncher {
    private var saveLauncher: ActivityResultLauncher<String>? = null
    private var openLauncher: ActivityResultLauncher<Array<String>>? = null
    private var pendingSave: ((String?) -> Unit)? = null
    private var pendingOpen: ((String?) -> Unit)? = null

    fun attach(
        save: ActivityResultLauncher<String>,
        open: ActivityResultLauncher<Array<String>>,
    ) {
        saveLauncher = save
        openLauncher = open
    }

    fun launchSave(suggestedName: String, onPicked: (String?) -> Unit) {
        val launcher = saveLauncher
        if (launcher == null) {
            onPicked(null)
            return
        }
        pendingSave = onPicked
        runCatching { launcher.launch(suggestedName) }.onFailure {
            pendingSave = null
            onPicked(null)
        }
    }

    fun deliverSave(uri: Uri?) {
        val callback = pendingSave ?: return
        pendingSave = null
        callback(uri?.toString())
    }

    fun launchOpen(onPicked: (String?) -> Unit) {
        val launcher = openLauncher
        if (launcher == null) {
            onPicked(null)
            return
        }
        pendingOpen = onPicked
        runCatching { launcher.launch(arrayOf("*/*")) }.onFailure {
            pendingOpen = null
            onPicked(null)
        }
    }

    fun deliverOpen(uri: Uri?) {
        val callback = pendingOpen ?: return
        pendingOpen = null
        callback(uri?.toString())
    }
}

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
            // 少数文件系统不支持目录替换，改用直接写入目标目录。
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
        Uri.fromFile(File(coversDirectory(), fileName)).toString()

    private fun coversDirectory(): File = File(StoragePaths.root(), StoragePaths.COVER_DIR)
}

actual fun pickBackupSaveFile(suggestedName: String, onPicked: (String?) -> Unit) =
    BackupArchiveLauncher.launchSave(suggestedName, onPicked)

actual fun pickBackupRestoreFile(onPicked: (String?) -> Unit) =
    BackupArchiveLauncher.launchOpen(onPicked)

actual suspend fun writeBackupToDocument(uri: String, bytes: ByteArray): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val target = Uri.parse(uri)
            AppContextHolder.context.contentResolver.openOutputStream(target, "w")?.use { stream ->
                stream.write(bytes)
            } != null
        }.getOrDefault(false)
    }

actual suspend fun readBackupFromDocument(uri: String): ByteArray? =
    withContext(Dispatchers.IO) {
        runCatching {
            val target = Uri.parse(uri)
            AppContextHolder.context.contentResolver.openInputStream(target)?.use { stream ->
                readLimited(stream)
            }
        }.getOrNull()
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
