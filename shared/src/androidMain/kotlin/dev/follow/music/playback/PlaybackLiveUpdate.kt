package dev.follow.music.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.media3.common.Player
import dev.follow.music.platform.NotificationIds

// 实时活动与媒体通知职责不同，不能合并
// agents see: .agents/memories/codes/playback-PlaybackLiveUpdate.md#为什么不能合并媒体通知
/**
 * Android 16 的实时活动（Live Updates）。
 *
 * 系统会把正在进行且带进度的通知显示为状态栏胶囊与锁屏首屏，
 * 这里单独发一条播放进度通知：媒体通知继续负责控制与锁屏媒体控件，
 * 两者职责不同，因此不能合并。
 */
internal class PlaybackLiveUpdate(private val context: Context) {

    private val notificationManager = context.getSystemService(NotificationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var player: Player? = null
    private var visible = false

    private val refresh = Runnable { post() }

    private val listener = object : Player.Listener {
        override fun onEvents(events: Player, playerEvents: Player.Events) {
            post()
            if (events.isPlaying) startTicker() else stopTicker()
        }
    }

    fun attach(player: Player) {
        // 交叉淡化切换播放器时会重新附加：先移除旧监听，避免旧播放器的事件继续更新通知。
        this.player?.removeListener(listener)
        this.player = player
        player.addListener(listener)
        post()
    }

    fun release() {
        stopTicker()
        player?.removeListener(listener)
        player = null
        cancel()
    }

    private fun startTicker() {
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh, REFRESH_INTERVAL_MS)
    }

    private fun stopTicker() {
        handler.removeCallbacks(refresh)
    }

    private fun hasPromotionAccess(): Boolean {
        if (Build.VERSION.SDK_INT < PROMOTED_API) return false
        return runCatching { notificationManager.canPostPromotedNotifications() }.getOrDefault(false)
    }

    private fun post() {
        val player = player ?: return
        if (!hasPromotionAccess() || player.mediaItemCount == 0) {
            cancel()
            return
        }

        // 实时活动只在预期持续播放时显示：暂停时取消通知，恢复播放后重新发送。
        if (!player.playWhenReady) {
            cancel()
            return
        }

        val duration = player.duration
        val position = player.currentPosition.coerceAtLeast(0L)

        // 时长未知时不显示实时活动，否则会出现一条不会变化的进度。
        if (duration <= 0L) {
            cancel()
            return
        }

        val metadata = player.currentMediaItem?.mediaMetadata
        val title = metadata?.title?.toString().orEmpty().ifBlank { "正在播放" }
        val artist = metadata?.artist?.toString().orEmpty()
        val percent = (position * 100L / duration).toInt().coerceIn(0, 100)

        val notification = runCatching {
            buildNotification(title, artist, percent, duration - position)
        }.getOrNull() ?: return

        val posted = runCatching {
            notificationManager.notify(NOTIFICATION_TAG, NotificationIds.LiveUpdate, notification)
        }.isSuccess
        if (!posted) return

        visible = true
        if (player.isPlaying) startTicker() else stopTicker()
    }

    @RequiresApi(PROMOTED_API)
    private fun buildNotification(
        title: String,
        artist: String,
        percent: Int,
        remainingMs: Long,
    ): Notification {
        val style = Notification.ProgressStyle()
            .setStyledByProgress(false)
            .setProgress(percent)
            .setProgressIndeterminate(false)

        return Notification.Builder(context, FollowPlaybackService.LIVE_UPDATE_CHANNEL_ID)
            .setSmallIcon(FollowPlaybackService.notificationIconRes(context))
            .setContentTitle(title)
            .setContentText(artist)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(FollowPlaybackService.playerPendingIntent(context))
            .setStyle(style)
            .setRequestPromotedOngoing(true)
            // 短文案决定状态栏胶囊显示的内容，这里只显示剩余时间。
            .setShortCriticalText(remainingText(remainingMs))
            .build()
    }

    private fun cancel() {
        if (!visible) return
        runCatching { notificationManager.cancel(NOTIFICATION_TAG, NotificationIds.LiveUpdate) }
        visible = false
    }

    private fun remainingText(remainingMs: Long): String {
        val totalSeconds = (remainingMs / 1000).coerceAtLeast(0L)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return if (minutes > 0) "剩余 $minutes 分钟" else "剩余 ${seconds} 秒"
    }

    companion object {
        /** 进度样式与实时活动功能同时可用的最低版本。 */
        const val PROMOTED_API = 36

        const val NOTIFICATION_TAG = "follow-live-update"

        /** 通知栏进度刷新间隔：秒级足够，也与系统胶囊的动画节奏接近。 */
        private const val REFRESH_INTERVAL_MS = 1_000L

        /** 播放进度通知的渠道，与媒体通知分开，避免两者互相覆盖重要性设置。 */
        fun channel(): NotificationChannel = NotificationChannel(
            FollowPlaybackService.LIVE_UPDATE_CHANNEL_ID,
            "播放进度",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "在状态栏与锁屏显示当前播放的进度"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
    }
}
