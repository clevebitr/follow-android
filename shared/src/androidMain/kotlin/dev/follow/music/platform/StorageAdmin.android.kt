package dev.follow.music.platform

import coil3.SingletonImageLoader
import dev.follow.music.data.AudioCache
import dev.follow.music.data.FollowDatabase
import dev.follow.music.core.AppLog
import dev.follow.music.net.flushNetworkLogs
import dev.follow.music.data.RemoteCatalogStore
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
            label = "音频缓存",
            bytes = AudioCache.totalBytes(),
            detail = "已下载的曲目音频，离线可播",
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
            bytes = listOf("follow.db", "follow.db-wal", "follow.db-shm")
                .map { File(root, it) }
                .filter { it.isFile }
                .sumOf { it.length() },
            detail = "曲目、歌单、缓存与设置都在数据库里",
        ),
        StorageUsage(
            label = "旧版缓存文件",
            bytes = legacyCacheBytes(),
            detail = "升级后残留的 JSON 缓存",
        ),
    )

    actual fun clearMediaCaches(): Long {
        val before = AudioCache.totalBytes() + imageCacheSize() + legacyCacheBytes()
        AudioCache.clear()
        SingletonImageLoader.get(AppContextHolder.context).diskCache?.clear()
        RemoteCatalogStore.clear()
        FollowDatabase.exec("DELETE FROM lyrics")
        FollowDatabase.exec("DELETE FROM audio_source")
        File(root, StoragePaths.LYRICS_DIR).deleteRecursively()
        File(root, StoragePaths.REMOTE_DIR).deleteRecursively()
        val after = AudioCache.totalBytes() + imageCacheSize() + legacyCacheBytes()
        return (before - after).coerceAtLeast(0L)
    }

    actual fun clearImageCache(): Long {
        val before = imageCacheSize()
        SingletonImageLoader.get(AppContextHolder.context).diskCache?.clear()
        return (before - imageCacheSize()).coerceAtLeast(0L)
    }

    actual fun clearLogs() {
        flushNetworkLogs()
        AppLog.clear()
    }

    private fun imageCacheSize(): Long =
        runCatching { SingletonImageLoader.get(AppContextHolder.context).diskCache?.size ?: 0L }
            .getOrDefault(0L)

    /** 升级前留下的歌词与远端目录 JSON 文件，导入后会被删除，残留部分可一次清掉。 */
    private fun legacyCacheBytes(): Long =
        directorySize(File(root, StoragePaths.LYRICS_DIR)) + directorySize(File(root, StoragePaths.REMOTE_DIR))

    private fun directorySize(directory: File): Long {
        if (!directory.exists()) return 0L
        return directory.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }
}
