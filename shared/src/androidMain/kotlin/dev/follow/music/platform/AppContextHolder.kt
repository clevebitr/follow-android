package dev.follow.music.platform

import android.content.Context

/**
 * 应用上下文的持有者。
 *
 * 共享层在没有 Activity 的场景（如后台播放、歌词缓存）中需要访问文件目录；
 * 由 Application 启动时注入一次，避免逐处传递 Context。
 */
object AppContextHolder {
    private var appContext: Context? = null

    val context: Context
        get() = appContext ?: error("AppContextHolder 尚未初始化")

    fun init(context: Context) {
        appContext = context.applicationContext
    }
}
