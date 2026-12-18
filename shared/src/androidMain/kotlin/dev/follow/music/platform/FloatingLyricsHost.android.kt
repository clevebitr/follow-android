package dev.follow.music.platform

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dev.follow.music.overlay.FloatingLyricsService

/**
 * 悬浮歌词的平台入口（Android）。
 *
 * 只负责权限查询、服务启停与通知服务重新读取设置；
 * 窗口与手势由 [FloatingLyricsService] 及其持有的宿主负责。
 */
actual object FloatingLyricsHost {

    actual fun overlayPermissionGranted(): Boolean =
        Settings.canDrawOverlays(AppContextHolder.context)

    actual fun openOverlayPermissionSettings() {
        val context = AppContextHolder.context
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    actual fun start(): Boolean {
        // 不以 canDrawOverlays 作为前置条件：部分 ROM 的授权状态读取不准确，
        // 实际结果由添加窗口时判定，失败会写入运行日志。
        val context = AppContextHolder.context
        return runCatching {
            context.startForegroundService(
                BASE_INTENT(context).setAction(FloatingLyricsService.ACTION_START),
            )
        }.isSuccess
    }

    actual fun stop() {
        val context = AppContextHolder.context
        // 直接调用 stopService，而不向服务发送指令：关闭动作不应依赖后台启动是否被允许。
        context.stopService(BASE_INTENT(context))
    }

    actual fun refresh() {
        if (!FloatingLyricsService.isRunning) return
        val context = AppContextHolder.context
        context.startService(BASE_INTENT(context).setAction(FloatingLyricsService.ACTION_REFRESH))
    }

    actual fun isRunning(): Boolean = FloatingLyricsService.isRunning

    actual fun lastError(): String? = dev.follow.music.overlay.FloatingLyricsRuntime.lastError

    private fun BASE_INTENT(context: android.content.Context) =
        Intent(context, FloatingLyricsService::class.java)
}
