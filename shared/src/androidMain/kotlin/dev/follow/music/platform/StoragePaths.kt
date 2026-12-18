package dev.follow.music.platform

import java.io.File

/** 应用私有目录布局：所有数据都放在 filesDir/follow 下。 */
internal object StoragePaths {
    const val ROOT_NAME = "follow"
    const val LOG_FILE = "logs/follow.log"
    const val LYRICS_DIR = "lyrics"
    const val REMOTE_DIR = "remote"
    const val LIBRARY_FILE = "library.json"
    const val COVER_DIR = "covers"

    /** 根目录，不存在时创建。 */
    fun root(): File = File(AppContextHolder.context.filesDir, ROOT_NAME)
}
