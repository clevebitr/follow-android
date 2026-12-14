package dev.follow.music.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.follow.music.net.FOLLOW_USER_AGENT
import dev.follow.music.platform.AppContextHolder
import okhttp3.OkHttpClient

/**
 * 后台播放服务。
 *
 * 哔哩哔哩的音轨地址绑定来源页，请求必须带 Referer，否则一律 403；
 * 这里统一给数据源注入请求头，播放器本身无需感知来源差异。
 */
// 音轨绑定来源页，缺 Referer 一律 403
// agents see: .agents/memories/codes/player-FollowPlaybackService.md#哔哩哔哩音轨的请求约束
class FollowPlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var liveUpdate: PlaybackLiveUpdate? = null

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.init(this)

        // 渠道先由本服务建好，媒体通知沿用同一个 id，就有了中文名与静音设置。
        ensureChannels()
        setMediaNotificationProvider(buildMediaNotificationProvider())

        val httpClient = OkHttpClient.Builder()
            .followRedirects(true)
            .build()

        val dataSourceFactory = DefaultDataSource.Factory(
            this,
            OkHttpDataSource.Factory(httpClient)
                .setDefaultRequestProperties(BILLI_REQUEST_HEADERS)
                .setUserAgent(FOLLOW_USER_AGENT),
        )

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()

        player = exoPlayer

        val builder = MediaSession.Builder(this, exoPlayer)
        playerPendingIntent(this)?.let(builder::setSessionActivity)
        session = builder.build()

        liveUpdate = PlaybackLiveUpdate(this).also { it.attach(exoPlayer) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exoPlayer = player
        if (exoPlayer == null || !exoPlayer.playWhenReady || exoPlayer.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        liveUpdate?.release()
        liveUpdate = null
        session?.release()
        session = null
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun buildMediaNotificationProvider(): DefaultMediaNotificationProvider {
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setNotificationId(PLAYBACK_NOTIFICATION_ID)
            .build()
        provider.setSmallIcon(notificationIconRes(this))
        return provider
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return

        val playback = NotificationChannel(
            PLAYBACK_CHANNEL_ID,
            "正在播放",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "媒体控制、第三方媒体会话与耳机按键"
            setShowBadge(false)
        }

        manager.createNotificationChannel(playback)
        manager.createNotificationChannel(PlaybackLiveUpdate.channel())
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "follow_playback"
        const val LIVE_UPDATE_CHANNEL_ID = "follow_playback_progress"

        private const val PLAYBACK_NOTIFICATION_ID = 0x0F0100
        private const val NOTIFICATION_ICON_NAME = "ic_notification"
        private const val EXTRA_OPEN_PLAYER = "dev.follow.music.extra.OPEN_PLAYER"

        private val BILLI_REQUEST_HEADERS: Map<String, String> = mapOf(
            "Referer" to "https://www.bilibili.com/",
            "Origin" to "https://www.bilibili.com",
            "Accept" to "*/*",
        )

        /**
         * 通知小图标放在应用模块的资源里，共享模块看不到它的 R 类，因此按名字查找。
         * 找不到时退回 media3 自带的音符图标，不影响通知可用性。
         */
        fun notificationIconRes(context: Context): Int {
            val res = context.resources
            val found = res.getIdentifier(NOTIFICATION_ICON_NAME, "drawable", context.packageName)
            return if (found != 0) found else androidx.media3.session.R.drawable.media3_notification_small_icon
        }

        /** 点通知或胶囊直接进播放页，而不是回到上次停留的分区。 */
        fun playerPendingIntent(context: Context): PendingIntent? {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: return null
            intent.putExtra(EXTRA_OPEN_PLAYER, true)
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(
                context,
                1,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        /** 供 Activity 读取的一次性意图标记。 */
        fun readsOpenPlayer(intent: Intent?): Boolean =
            intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true
    }
}
