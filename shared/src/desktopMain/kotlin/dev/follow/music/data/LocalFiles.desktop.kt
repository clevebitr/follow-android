package dev.follow.music.data

import dev.follow.music.platform.StoragePaths
import java.io.File

/**
 * 桌面端实现：文件统一放在应用数据目录下；
 * 路径中包含 `/` 时（例如 `lyrics/xxx.json`），写入前会自动创建子目录。
 */
actual object LocalFiles {

    private val root: File
        get() = StoragePaths.root().apply { mkdirs() }

    actual fun read(name: String): String? {
        val file = resolve(name)
        if (!file.isFile) return null
        return runCatching { file.readText() }.getOrNull()
    }

    actual fun write(name: String, text: String) {
        val file = resolve(name)
        file.parentFile?.mkdirs()
        runCatching { file.writeText(text) }
    }

    actual fun writeAtomic(name: String, text: String) {
        val file = resolve(name)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        runCatching {
            temp.writeText(text)
            if (!temp.renameTo(file)) {
                // 目标文件已存在时部分文件系统不支持覆盖式重命名，先删除再改名。
                file.delete()
                if (!temp.renameTo(file)) {
                    file.writeText(text)
                    temp.delete()
                }
            }
        }
    }

    actual fun append(name: String, text: String) {
        val file = resolve(name)
        file.parentFile?.mkdirs()
        runCatching { file.appendText(text) }
    }

    actual fun remove(name: String) {
        runCatching { resolve(name).delete() }
    }

    actual fun byteSize(name: String): Long {
        val file = resolve(name)
        return if (file.isFile) runCatching { file.length() }.getOrDefault(0L) else 0L
    }

    actual fun list(prefix: String): List<String> {
        val parent = File(root, prefix.substringBeforeLast('/', ""))
        val namePrefix = prefix.substringAfterLast('/')
        return parent.listFiles()
            ?.filter { it.isFile && it.name.startsWith(namePrefix) }
            ?.map { it.name }
            ?: emptyList()
    }

    private fun resolve(name: String): File = File(root, name)
}
