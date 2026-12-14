package dev.follow.music.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.follow.music.core.AppLog
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.LyricClock
import dev.follow.music.data.FloatingLyricsStore
import dev.follow.music.player.PlaybackState
import dev.follow.music.player.Playback
import dev.follow.music.playback.FollowPlaybackService
import dev.follow.music.ui.state.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 悬浮歌词的前台服务。
 *
 * 只服务本应用的播放：曲目、进度与歌词都取自应用内的单例状态，
 * 因此不需要通知使用权，也不需要在线取词的第二套链路。
 *
 * 窗口本身由 [FloatingLyricsWindowHost] 持有；这里只负责生命周期、
 * 暂停淡出、锁屏隐藏与通知栏开关。
 */
class FloatingLyricsService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clock = LyricClock()

    private lateinit var host: FloatingLyricsWindowHost
    private var settings = FloatingLyricsSettings()
    private var visible = true
    private var fadeJob: Job? = null
    private var lyricsRequestTrackId: String? = null

    private val keyguardReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> setVisible(false)
                Intent.ACTION_USER_PRESENT -> setVisible(true)
                // 转屏与分屏后窗口坐标就失效了，按保存的分数重新摆一次。
                Intent.ACTION_CONFIGURATION_CHANGED -> host.update(settings)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true

        settings = FloatingLyricsStore.load()
        host = FloatingLyricsWindowHost(this).apply {
            clockPosition = { clock.positionAt(SystemClock.uptimeMillis()) }
            onDoubleTap = { setVisible(false) }
            onPlacementChanged = { placement ->
                settings = settings.copy(placement = placement)
                FloatingLyricsStore.save(settings)
            }
        }

        ensureChannel()
        val foregroundOk = runCatching { startForegroundCompat() }
            .onFailure { AppLog.stack("floating", "前台服务声明失败", it) }
            .isSuccess
        if (!foregroundOk) {
            FloatingLyricsRuntime.reportError("前台服务声明失败，系统拒绝了这个服务类型")
            stopSelf()
            return
        }
        AppLog.info("floating", "前台服务已启动")

        // 挂窗口失败（权限被收回、窗口被系统拒绝）时只记日志并自我停止：
        // 让 START_STICKY 反复重启去撞同一个异常，会变成崩溃循环。
        val attachError = runCatching { host.attach(settings) }.exceptionOrNull()
        if (attachError != null) {
            AppLog.stack("floating", "悬浮窗挂载失败", attachError)
            FloatingLyricsRuntime.reportError(
                "窗口没挂上：${attachError::class.simpleName} ${attachError.message.orEmpty()}",
            )
            stopSelf()
            return
        }
        FloatingLyricsRuntime.clearError()
        AppLog.info("floating", "浮层窗口已挂载")

        if (isKeyguardLocked()) setVisible(false)
        registerReceiverCompat()
        observePlayback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            // 系统粘性重启时 intent 是空的：开关已经关了就别再出来。
            null -> if (!FloatingLyricsStore.load().enabled) {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_REFRESH -> refreshFromStore()
            ACTION_TOGGLE -> setVisible(!visible)
            ACTION_STOP -> {
                // 从通知栏关闭等价于用户关掉开关，否则下次启动又会被自动拉起。
                FloatingLyricsStore.save(FloatingLyricsStore.load().copy(enabled = false))
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        AppLog.info("floating", "服务停止")
        isRunning = false
        runCatching { unregisterReceiver(keyguardReceiver) }
        fadeJob?.cancel()
        host.detach()
        scope.cancel()
        super.onDestroy()
    }

    private fun observePlayback() {
        val state = AppState.get()
        scope.launch {
            combine(Playback.controller.state, Playback.controller.progress) { playback, progress ->
                playback to progress.positionMs
            }.collect { (playback, positionMs) ->
                clock.report(
                    positionMs = positionMs,
                    isPlaying = playback.playWhenReady,
                    nowMs = SystemClock.uptimeMillis(),
                )

                val track = state.currentTrack(playback)
                ensureLyrics(track?.id)
                host.setLyrics(state.lyrics?.lines.orEmpty())

                applyPauseFade(playback)
                notifyState()
            }
        }
    }

    /**
     * 曲库里有曲目但歌词还没取过时补一次。
     *
     * 界面在前台时由它自己取；浮层在后台时只能由服务兜底，
     * 否则回到桌面换歌之后浮层会一直停在上一首的词上。
     */
    private fun ensureLyrics(trackId: String?) {
        val state = AppState.get()
        if (trackId == null || trackId == lyricsRequestTrackId) return
        if (state.lyricsTrackId == trackId) {
            lyricsRequestTrackId = trackId
            return
        }
        val track = state.trackById(trackId) ?: return
        lyricsRequestTrackId = trackId
        state.loadLyrics(track)
    }

    /** 暂停后延迟淡出到半透明，恢复播放立刻回到不透明。 */
    private fun applyPauseFade(playback: PlaybackState) {
        val shouldFade = !playback.playWhenReady && settings.style.fadeWhenPaused
        fadeJob?.cancel()
        fadeJob = scope.launch {
            if (shouldFade) delay(PauseFadeDelayMs)
            val from = host.currentAlpha()
            val to = if (shouldFade) FadedAlpha else 1f
            if (from == to) return@launch
            // 自己走一条短插值：浮层不是 Compose 动画的作用域，这里改的是窗口透明度。
            val steps = (FadeDurationMs / FadeStepMs).toInt()
            for (step in 1..steps) {
                host.setAlpha(from + (to - from) * step / steps)
                delay(FadeStepMs)
            }
        }
    }

    private fun refreshFromStore() {
        settings = FloatingLyricsStore.load()
        host.update(settings)
        notifyState()
    }

    private fun setVisible(value: Boolean) {
        if (visible == value) {
            host.setVisible(value)
            return
        }
        visible = value
        host.setVisible(value)
        if (!value) host.setAlpha(1f)
        notifyState()
    }

    // ---------------------------------------------------------------- 通知

    private fun startForegroundCompat() {
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }

    private fun notifyState() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification()) }
    }

    private fun buildNotification(): Notification {
        val state = AppState.get()
        val playback = Playback.controller.state.value
        val track = state.currentTrack(playback)
        val title = track?.displayName ?: "悬浮歌词"
        val detail = when {
            !visible -> "浮层已隐藏，点「显示」恢复"
            track == null -> "没有正在播放的曲目"
            state.lyrics == null -> "正在取歌词…"
            else -> "点通知回到应用"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(FollowPlaybackService.notificationIconRes(this))
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent())

        builder.addAction(
            0,
            if (visible) "隐藏" else "显示",
            servicePendingIntent(ACTION_TOGGLE, TOGGLE_REQUEST_CODE),
        )
        builder.addAction(0, "关闭", servicePendingIntent(ACTION_STOP, STOP_REQUEST_CODE))
        return builder.build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "悬浮歌词",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "悬浮歌词的显示开关与退出入口"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun openAppIntent(): PendingIntent? {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, FloatingLyricsService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun isKeyguardLocked(): Boolean {
        val manager = getSystemService(android.app.KeyguardManager::class.java) ?: return false
        return manager.isKeyguardLocked
    }

    private fun registerReceiverCompat() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(keyguardReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(keyguardReceiver, filter)
        }
    }

    companion object {
        const val ACTION_START = "dev.follow.music.action.FLOATING_START"
        const val ACTION_STOP = "dev.follow.music.action.FLOATING_STOP"
        const val ACTION_REFRESH = "dev.follow.music.action.FLOATING_REFRESH"
        const val ACTION_TOGGLE = "dev.follow.music.action.FLOATING_TOGGLE"

        private const val CHANNEL_ID = "follow_floating_lyrics"
        private const val NOTIFICATION_ID = 0x0F0200
        private const val OPEN_REQUEST_CODE = 11
        private const val TOGGLE_REQUEST_CODE = 12
        private const val STOP_REQUEST_CODE = 13

        /** 暂停后多久开始淡出；太短会在换气口闪烁。 */
        private const val PauseFadeDelayMs = 3_000L
        private const val FadeDurationMs = 240L
        private const val FadeStepMs = 16L

        /** 淡出后的不透明度：看得出有歌词，又不挡住桌面。 */
        private const val FadedAlpha = 0.3f

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
