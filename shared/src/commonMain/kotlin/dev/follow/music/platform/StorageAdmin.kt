package dev.follow.music.platform

/** 一项存储占用，包含标题、字节数与补充说明。 */
data class StorageUsage(
    val label: String,
    val bytes: Long,
    val detail: String = "",
)

/**
 * 缓存与文件系统的管理接口。
 *
 * 需要访问应用私有目录与图片库的磁盘缓存，因此由平台实现并提供实际路径；
 * 共享层只负责展示数据与触发清理。
 */
expect object StorageAdmin {
    fun rootPath(): String

    fun logPath(): String

    fun usage(): List<StorageUsage>

    /** 清理歌词与封面缓存，返回释放的字节数。 */
    fun clearMediaCaches(): Long

    /** 清理图片库磁盘缓存，返回释放的字节数。 */
    fun clearImageCache(): Long

    /** 清空运行日志。 */
    fun clearLogs()
}
