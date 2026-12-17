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
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 悬浮歌词的前台服务。
 *
 * 只服务本应用的播放：曲目、进度与歌词都取自应用内的单例状态，
 * 因此不需要通知使用权，也不需要单独的在线获取歌词链路。
 *
 * 窗口由 [FloatingLyricsWindowHost] 持有；本服务负责生命周期、
 * 暂停淡出、锁屏隐藏与通知栏开关。
 */
class FloatingLyricsService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clock = LyricClock()

    private lateinit var host: FloatingLyricsWindowHost
    private var settings = FloatingLyricsSettings()
    private var visible = true
    /** 用户主动隐藏（双击浮层或在通知栏关闭显示）后，锁屏解锁时不会自动恢复显示。 */
    private var hiddenByUser = false
    private var fadeJob: Job? = null
    private var lyricsRequestTrackId: String? = null
    private var lastPlayWhenReady: Boolean? = null

    // 通知只在可见性、锁定状态、曲目或歌词状态变化时重建，
    // 避免随每 120ms 的进度更新反复 notify。
    private var notificationInitialized = false
    private var notificationTrackId: String? = null
    private var notificationTitle: String? = null
    private var notificationHasLyrics = false
    private var notificationVisible = false
    private var notificationLocked = false

    private val keyguardReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> setVisible(false)
                Intent.ACTION_USER_PRESENT -> if (!hiddenByUser) setVisible(true)
                // 转屏与分屏后窗口坐标就失效了，按保存的位置比例重新计算位置。
                Intent.ACTION_CONFIGURATION_CHANGED -> host.update(settings)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true

        settings = FloatingLyricsStore.load()
        host = FloatingLyricsWindowHost(this).apply {
            // 与播放页规则一致：歌词时间 = 播放位置 − 曲目偏移；
            // 否则在播放页调整过偏移的曲目，悬浮歌词会与实际进度相差数百毫秒。
            clockPosition = {
                val playback = Playback.controller.state.value
                val offset = AppState.get().currentTrack(playback)?.lyricOffsetMs ?: 0L
                clock.positionAt(SystemClock.uptimeMillis()) - offset
            }
            // 胶囊边缘的进度描边使用原始播放位置：它表示当前曲目的播放进度，与歌词偏移无关。
            progressOf = {
                val duration = Playback.controller.state.value.durationMs
                if (duration > 0L) {
                    clock.positionAt(SystemClock.uptimeMillis()).toFloat() / duration.toFloat()
                } else {
                    0f
                }
            }
            onDoubleTap = {
                hiddenByUser = true
                setVisible(false)
            }
            onLockRequest = { setLocked(true) }
            onPlacementChanged = { placement ->
                settings = settings.copy(placement = placement)
                persistSettings()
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

        // 挂载窗口失败（权限被收回或被系统拒绝）时只记日志并停止服务；
        // 否则 START_STICKY 会反复重启服务并再次异常，形成崩溃循环。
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
            // 系统粘性重启时 intent 为空：若总开关已关闭，则停止服务。
            null -> if (!FloatingLyricsStore.load().enabled) {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_REFRESH -> refreshFromStore()
            ACTION_TOGGLE -> {
                hiddenByUser = visible
                setVisible(!visible)
            }
            ACTION_UNLOCK -> setLocked(false)
            ACTION_STOP -> {
                // 从通知栏关闭等价于用户关闭总开关，否则下次启动时服务会被自动启动。
                settings = FloatingLyricsStore.load().copy(enabled = false)
                persistSettings()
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
                host.setPlaybackActive(playback.playWhenReady)
                if (!playback.playWhenReady) host.onClockReported()

                val track = state.currentTrack(playback)
                ensureLyrics(track?.id)

                if (lastPlayWhenReady != playback.playWhenReady) {
                    lastPlayWhenReady = playback.playWhenReady
                    applyPauseFade(playback)
                }
                notifyState()
            }
        }
        // 歌词加载完成不一定伴随播放状态或进度变化（缓冲、暂停时进度不变），
        // 因此单独监听歌词，加载完成后直接更新画布并刷新通知。
        scope.launch {
            snapshotFlow { state.lyrics?.lines.orEmpty() }
                .distinctUntilChanged()
                .collect { lines ->
                    host.setLyrics(lines)
                    notifyState()
                }
        }
    }

    /**
     * 曲目存在但尚未加载过歌词时触发一次加载。
     *
     * 界面在前台时由界面自行加载；浮层处于后台时由本服务发起加载，
     * 否则回到桌面切换曲目后，浮层仍会显示上一首的歌词。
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
            // 浮层不在 Compose 动画作用域内，这里直接对窗口透明度做短时间插值。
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
        applyPauseFade(Playback.controller.state.value)
        notifyState(force = true)
    }

    /**
     * 位置锁定只能从浮层上触发，只能在设置页或通知栏解除。
     *
     * 锁定后窗口变为点击穿透，浮层收不到触摸事件，因此锁定时立即提示用户解锁入口。
     */
    private fun setLocked(locked: Boolean) {
        if (settings.locked == locked) return
        settings = settings.copy(locked = locked)
        persistSettings()
        host.update(settings)
        notifyState()
        if (locked) {
            // 文字 toast 在后台也能显示；部分 ROM 关闭通知后可能不显示，因此仅作为辅助提醒。
            runCatching {
                Toast.makeText(this, "已锁定位置，可在通知栏里解锁", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * 保存设置到文件，并把设置同步回界面的副本。
     *
     * 浮层与界面在同一进程中各自持有一份设置；此处修改后若不同步，
     * 界面下次写入文件时会用旧副本覆盖浮层刚修改的位置或锁定状态。
     */
    private fun persistSettings() {
        FloatingLyricsStore.save(settings)
        AppState.get().refreshFloatingLyrics()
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

    private fun notifyState(force: Boolean = false) {
        val state = AppState.get()
        val playback = Playback.controller.state.value
        val track = state.currentTrack(playback)
        val trackId = track?.id
        val title = track?.displayName ?: "悬浮歌词"
        val hasLyrics = state.lyrics != null
        // 曲库保存到文件时会替换曲目对象但内容不变，因此按 id 与标题比较，不使用对象引用。
        if (!force &&
            notificationInitialized &&
            notificationTrackId == trackId &&
            notificationTitle == title &&
            notificationHasLyrics == hasLyrics &&
            notificationVisible == visible &&
            notificationLocked == settings.locked
        ) {
            return
        }
        notificationInitialized = true
        notificationTrackId = trackId
        notificationTitle = title
        notificationHasLyrics = hasLyrics
        notificationVisible = visible
        notificationLocked = settings.locked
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
            settings.locked -> "位置已锁定，点「解锁」恢复拖动"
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
        if (settings.locked) {
            builder.addAction(0, "解锁", servicePendingIntent(ACTION_UNLOCK, UNLOCK_REQUEST_CODE))
        }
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
        const val ACTION_UNLOCK = "dev.follow.music.action.FLOATING_UNLOCK"

        private const val CHANNEL_ID = "follow_floating_lyrics"
        private const val NOTIFICATION_ID = 0x0F0200
        private const val OPEN_REQUEST_CODE = 11
        private const val TOGGLE_REQUEST_CODE = 12
        private const val STOP_REQUEST_CODE = 13
        private const val UNLOCK_REQUEST_CODE = 14

        /** 暂停后开始淡出的延迟；时间过短会在短暂停顿时出现闪烁。 */
        private const val PauseFadeDelayMs = 3_000L
        private const val FadeDurationMs = 240L
        private const val FadeStepMs = 16L

        /** 淡出后的不透明度：仍能看清歌词，同时减少对桌面的遮挡。 */
        private const val FadedAlpha = 0.3f

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
