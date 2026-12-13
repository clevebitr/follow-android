package dev.follow.music.platform

import android.content.Context

/**
 * 应用上下文持有者。
 *
 * 共享层需要在没有 Activity 的场景（后台播放、歌词缓存）访问文件目录，
 * 由 Application 在启动时注入一次，避免各处传参。
 */
object AppContextHolder {
    private var appContext: Context? = null

    val context: Context
        get() = appContext ?: error("AppContextHolder 尚未初始化")

    fun init(context: Context) {
        appContext = context.applicationContext
    }
}
