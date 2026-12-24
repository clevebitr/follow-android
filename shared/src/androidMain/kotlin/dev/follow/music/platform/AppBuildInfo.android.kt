package dev.follow.music.platform

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build

actual fun appBuildInfo(): AppBuildInfo {
    val context = runCatching { AppContextHolder.context }.getOrNull() ?: return AppBuildInfo.Unknown
    return runCatching {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
        val applicationInfo = context.applicationInfo
        val metadata = context.packageManager
            .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            .metaData
        AppBuildInfo(
            versionName = packageInfo.versionName ?: AppBuildInfo.Unknown.versionName,
            versionCode = versionCode,
            // 以系统记录的调试标记判断构建类型，不依赖 Gradle 额外注入常量。
            isDebug = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            debugToolsEnabled = metadata?.getBoolean(DEBUG_TOOLS_META_KEY, false) == true,
        )
    }.getOrDefault(AppBuildInfo.Unknown)
}

private const val DEBUG_TOOLS_META_KEY = "dev.follow.music.DEBUG_TOOLS"
