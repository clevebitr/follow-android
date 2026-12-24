package dev.follow.music

import android.app.Application
import dev.follow.music.core.AppLog
import dev.follow.music.data.LogSettingsStore
import dev.follow.music.platform.AppContextHolder
import dev.follow.music.platform.appBuildInfo
import dev.follow.music.platform.configureImageLoader
import dev.follow.music.ui.state.AppState

/**
 * 应用入口，向共享层注入文件目录与播放上下文所需的 Context。
 */
class FollowApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.init(this)
        installCrashLogger()
        configureImageLoader()
        // 曲库与设置在进程入口就开始后台读取，首帧组合前通常已经拿到结果。
        AppState.preload()
        // 版本日志的写入放到后台线程，避免启动阶段占用主线程。
        Thread(
            {
                // 每次启动记录一行版本信息，便于根据日志确认对应的应用版本；
                // 预读尚未完成时先按设置应用日志开关，避免开启日志后漏记这一行。
                runCatching {
                    val info = appBuildInfo()
                    AppLog.setEnabled(LogSettingsStore.load(info.isDebug).enabled)
                    AppLog.info("app", "启动 ${info.versionName}（${info.versionCode}）")
                }
            },
            "startup-log",
        ).start()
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
