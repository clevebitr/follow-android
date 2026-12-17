package dev.follow.music.platform

import coil3.SingletonImageLoader
import dev.follow.music.data.LocalFiles
import java.io.File

/**
 * Android 侧实现：统计规则固定为三类——歌词、日志、曲库文件，
 * 图片占用单独取 Coil 的磁盘缓存，避免把同一批文件重复计算；
 * 音乐资料缓存体积不大，不单独列项，随「清理歌词与封面」一起删除。
 */
actual object StorageAdmin {

    private val root: File
        get() = File(AppContextHolder.context.filesDir, "follow")

    actual fun rootPath(): String = root.absolutePath

    actual fun logPath(): String = File(root, "logs/follow.log").absolutePath

    actual fun usage(): List<StorageUsage> = listOf(
        StorageUsage(
            label = "歌词缓存",
            bytes = directorySize(File(root, "lyrics")),
            detail = "每首曲目一份解析结果",
        ),
        StorageUsage(
            label = "封面缓存",
            bytes = imageCacheSize(),
            detail = "图片库磁盘缓存",
        ),
        StorageUsage(
            label = "运行日志",
            bytes = File(root, "logs/follow.log").takeIf { it.isFile }?.length() ?: 0L,
            detail = "超过 256KB 自动截断",
        ),
        StorageUsage(
            label = "曲库数据",
            bytes = File(root, "library.json").takeIf { it.isFile }?.length() ?: 0L,
            detail = "曲目、歌单与播放进度",
        ),
    )

    actual fun clearMediaCaches(): Long {
        val before = directorySize(File(root, "lyrics")) + imageCacheSize() + remoteCatalogSize()
        File(root, "lyrics").deleteRecursively()
        File(root, "remote").deleteRecursively()
        SingletonImageLoader.get(AppContextHolder.context).diskCache?.clear()
        val after = directorySize(File(root, "lyrics")) + imageCacheSize() + remoteCatalogSize()
        return (before - after).coerceAtLeast(0L)
    }

    actual fun clearImageCache(): Long {
        val before = imageCacheSize()
        SingletonImageLoader.get(AppContextHolder.context).diskCache?.clear()
        return (before - imageCacheSize()).coerceAtLeast(0L)
    }

    actual fun clearLogs() {
        LocalFiles.remove("logs/follow.log")
    }

    private fun imageCacheSize(): Long =
        runCatching { SingletonImageLoader.get(AppContextHolder.context).diskCache?.size ?: 0L }
            .getOrDefault(0L)

    /** 歌手、专辑与歌曲目录的缓存：并入「清理歌词与封面」一并清除。 */
    private fun remoteCatalogSize(): Long = directorySize(File(root, "remote"))

    private fun directorySize(directory: File): Long {
        if (!directory.exists()) return 0L
        return directory.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }
}
