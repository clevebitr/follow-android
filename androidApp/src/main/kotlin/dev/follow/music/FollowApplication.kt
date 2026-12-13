package dev.follow.music

import android.app.Application
import dev.follow.music.platform.AppContextHolder

/**
 * 应用入口：共享层需要文件目录与播放上下文，这里注入一次即可。
 */
class FollowApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.init(this)
    }
}
