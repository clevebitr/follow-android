package dev.follow.music

import android.app.Application
import dev.follow.music.core.AppLog
import dev.follow.music.platform.AppContextHolder

/**
 * 应用入口，向共享层注入文件目录与播放上下文所需的 Context。
 */
class FollowApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.init(this)
        installCrashLogger()
        // 每次启动记录一行版本信息，便于根据日志确认对应的应用版本。
        runCatching {
            val info = packageManager.getPackageInfo(packageName, 0)
            AppLog.info("app", "启动 ${info.versionName}（${info.versionCode}）")
        }
    }

    /**
     * 崩溃处理：将堆栈写入运行日志，再交给系统原有处理器处理。
     *
     * 用户反馈闪退时，设置中的运行日志是主要排查依据；
     * 没有堆栈无法定位，有行号才能对应到具体代码。
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { AppLog.stack("crash", "未捕获异常（${thread.name}）", error) }
            previous?.uncaughtException(thread, error)
        }
    }
}
