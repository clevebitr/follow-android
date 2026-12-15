package dev.follow.music.platform

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dev.follow.music.overlay.FloatingLyricsService

/**
 * 悬浮歌词的平台入口（Android）。
 *
 * 只做三件事：查权限、启停服务、通知服务重读设置；
 * 窗口与手势都在 [FloatingLyricsService] 与它持有的宿主里。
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
        // 不拿 canDrawOverlays 当硬门禁：个别 ROM 的授权状态读不准，
        // 真正的判定交给窗口挂载那一步，失败会写进运行日志。
        val context = AppContextHolder.context
        return runCatching {
            context.startForegroundService(
                BASE_INTENT(context).setAction(FloatingLyricsService.ACTION_START),
            )
        }.isSuccess
    }

    actual fun stop() {
        val context = AppContextHolder.context
        // 用 stopService 而不是给服务发指令：关闭动作不该依赖后台启动的允许与否。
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
