package dev.follow.music.platform

import java.io.File

/**
 * 桌面端的数据目录布局。
 *
 * 所有数据放在 `%APPDATA%/Follow` 下；环境变量缺失时退到用户主目录的隐藏目录。
 */
internal object StoragePaths {
    const val LOG_FILE = "logs/follow.log"
    const val LYRICS_DIR = "lyrics"
    const val REMOTE_DIR = "remote"
    const val COVER_DIR = "covers"

    /** 根目录，不存在时创建。 */
    fun root(): File {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        val base = if (appData != null) File(appData) else File(System.getProperty("user.home"), ".config")
        return File(base, "Follow").apply { mkdirs() }
    }

    /** 用户下载目录，用于导出日志与备份。 */
    fun downloads(): File {
        val home = File(System.getProperty("user.home"))
        return File(home, "Downloads").takeIf { it.isDirectory } ?: home
    }
}
