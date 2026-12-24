package dev.follow.music.platform

/**
 * 当前安装包的版本信息与调试标记。
 *
 * 版本号由 Gradle 在构建时配置，运行时从系统包管理器读取，避免在源码里再维护一份版本常量。
 */
data class AppBuildInfo(
    val versionName: String,
    val versionCode: Long,
    val isDebug: Boolean,
    /** 是否显示调试面板与性能工具；debug 与 profile 性能包开启，正式 release 关闭。 */
    val debugToolsEnabled: Boolean = isDebug,
) {
    companion object {
        /** 宿主上下文不可用时的保底值，界面仍需能正常显示。 */
        val Unknown = AppBuildInfo(versionName = "未知", versionCode = 0L, isDebug = false)
    }
}

/** 读取当前安装包的版本信息；读取失败时返回 [AppBuildInfo.Unknown]。 */
expect fun appBuildInfo(): AppBuildInfo
