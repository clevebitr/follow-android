package dev.follow.music.platform

import coil3.SingletonImageLoader
import dev.follow.music.data.LocalFiles
import java.io.File

/**
 * Android 侧的存储占用实现：占用列表包含歌词缓存、封面缓存、运行日志与曲库数据。
 * 封面缓存读取 Coil 的磁盘缓存，避免与文件统计重复计算；
 * 远程目录缓存体积不大，不单独列项，随「清理歌词与封面」一并删除。
 */
actual object StorageAdmin {

    private val root: File
        get() = StoragePaths.root()

    actual fun rootPath(): String = root.absolutePath

    actual fun logPath(): String = File(root, StoragePaths.LOG_FILE).absolutePath

    actual fun usage(): List<StorageUsage> = listOf(
        StorageUsage(
            label = "歌词缓存",
            bytes = directorySize(File(root, StoragePaths.LYRICS_DIR)),
            detail = "每首曲目一份解析结果",
        ),
        StorageUsage(
            label = "封面缓存",
            bytes = imageCacheSize(),
            detail = "图片库磁盘缓存",
        ),
        StorageUsage(
            label = "运行日志",
            bytes = File(root, StoragePaths.LOG_FILE).takeIf { it.isFile }?.length() ?: 0L,
            detail = "超过 256KB 自动截断",
        ),
        StorageUsage(
            label = "曲库数据",
            bytes = File(root, StoragePaths.LIBRARY_FILE).takeIf { it.isFile }?.length() ?: 0L,
            detail = "曲目、歌单与播放进度",
        ),
    )

    actual fun clearMediaCaches(): Long {
        val before = directorySize(File(root, StoragePaths.LYRICS_DIR)) + imageCacheSize() + remoteCatalogSize()
        File(root, StoragePaths.LYRICS_DIR).deleteRecursively()
        File(root, StoragePaths.REMOTE_DIR).deleteRecursively()
        SingletonImageLoader.get(AppContextHolder.context).diskCache?.clear()
        val after = directorySize(File(root, StoragePaths.LYRICS_DIR)) + imageCacheSize() + remoteCatalogSize()
        return (before - after).coerceAtLeast(0L)
    }

    actual fun clearImageCache(): Long {
        val before = imageCacheSize()
        SingletonImageLoader.get(AppContextHolder.context).diskCache?.clear()
        return (before - imageCacheSize()).coerceAtLeast(0L)
    }

    actual fun clearLogs() {
        LocalFiles.remove(StoragePaths.LOG_FILE)
    }

    private fun imageCacheSize(): Long =
        runCatching { SingletonImageLoader.get(AppContextHolder.context).diskCache?.size ?: 0L }
            .getOrDefault(0L)

    /** 歌手、专辑与歌曲目录的缓存，随媒体缓存一并清除，不在占用列表中单独显示。 */
    private fun remoteCatalogSize(): Long = directorySize(File(root, StoragePaths.REMOTE_DIR))

    private fun directorySize(directory: File): Long {
        if (!directory.exists()) return 0L
        return directory.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }
}
