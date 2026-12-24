package dev.follow.music.platform

/**
 * 桌面端的构建信息，由入口在启动时按构建配置写入。
 *
 * 桌面端没有系统包管理器可查询，版本号来自 Gradle 构建配置。
 */
object DesktopBuildConfig {
    var versionName: String = "1.2.1"
    var versionCode: Long = 10201L
    var isDebug: Boolean = true
    var debugToolsEnabled: Boolean = true
}

actual fun appBuildInfo(): AppBuildInfo = AppBuildInfo(
    versionName = DesktopBuildConfig.versionName,
    versionCode = DesktopBuildConfig.versionCode,
    isDebug = DesktopBuildConfig.isDebug,
    debugToolsEnabled = DesktopBuildConfig.debugToolsEnabled,
)
