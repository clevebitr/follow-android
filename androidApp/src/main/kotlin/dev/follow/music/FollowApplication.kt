package dev.follow.music

import android.app.Application
import dev.follow.music.core.AppLog
import dev.follow.music.platform.AppContextHolder

/**
 * 应用入口：共享层需要文件目录与播放上下文，这里注入一次即可。
 */
class FollowApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.init(this)
        installCrashLogger()
        // 每次启动记一行版本：拿到日志时先能确认是不是当前这版。
        runCatching {
            val info = packageManager.getPackageInfo(packageName, 0)
            AppLog.info("app", "启动 ${info.versionName}（${info.versionCode}）")
        }
    }

    /**
     * 崩溃处理：把堆栈写入运行日志，再交回系统处理。
     *
     * 用户报「闪退」时，设置里的运行日志就是唯一的现场；
     * 没有堆栈只能靠猜，有了行号才能定位。
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { AppLog.stack("crash", "未捕获异常（${thread.name}）", error) }
            previous?.uncaughtException(thread, error)
        }
    }
}
