package dev.follow.music.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.follow.music.core.LoudnessRecord
import dev.follow.music.core.MusicRhythm
import dev.follow.music.data.AppearanceStore
import dev.follow.music.data.AudioProcessingRuntime
import dev.follow.music.data.AudioSettingsStore
import dev.follow.music.data.LoudnessStore
import dev.follow.music.net.FOLLOW_USER_AGENT
import dev.follow.music.net.NetworkLogInterceptor
import dev.follow.music.platform.AppContextHolder
import dev.follow.music.platform.NotificationIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap

// 音轨与来源页绑定，缺少 Referer 返回 403
// agents see: .agents/memories/codes/player-FollowPlaybackService.md#哔哩哔哩音轨的请求约束
// 交叉淡化由辅助播放器交接会话
// agents see: .agents/memories/codes/player-FollowPlaybackService.md#双播放器交叉淡化与交接
/**
 * 后台播放服务。
 *
 * 哔哩哔哩的音轨地址绑定来源页，请求必须带 Referer，否则返回 403。
 * 这里统一为数据源添加请求头，播放器不需要区分来源。
 *
 * 音频处理分为两部分：
 *  - 响度均衡：每个播放器创建一个 [LoudnessNormalizerProcessor]，实时调整增益，播放结束后将测量结果保存到文件；
 *  - 交叉淡化：主播放器接近结尾时再创建一个辅助 ExoPlayer 预载下一首，
 *    等功率交叉淡化完成后把 MediaSession 的播放器切换为辅助实例，主实例退出（见 [CrossfadePhase]）。
 */
@OptIn(UnstableApi::class)
class FollowPlaybackService : MediaSessionService() {

    internal var player: ExoPlayer? = null
    internal var processor: LoudnessNormalizerProcessor? = null
    internal var session: MediaSession? = null
    internal var liveUpdate: PlaybackLiveUpdate? = null
    private lateinit var dataSourceFactory: DataSource.Factory
    private var httpClient: OkHttpClient? = null

    internal val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    internal val loudnessRecords = ConcurrentHashMap<String, LoudnessRecord>()
    internal var boundActiveTrackId: String? = null
    internal var watchJob: Job? = null

    // 交叉淡化状态只由主线程改写
    internal var crossfadePhase = CrossfadePhase.Idle
    internal var secondaryPlayer: ExoPlayer? = null
    internal var secondaryProcessor: LoudnessNormalizerProcessor? = null
    internal var secondaryTrackId: String? = null
    internal var crossfadeSourceIndex: Int = C.INDEX_UNSET
    internal var crossfadeStartedAtMs: Long = 0L
    internal var crossfadeDurationMs: Long = 0L

    internal val playerListener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (p !== player) return
            syncActiveTrack(p)
            if (crossfadePhase != CrossfadePhase.Idle) {
                if (!p.playWhenReady || p.repeatMode == Player.REPEAT_MODE_ONE) cancelCrossfade()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val active = player ?: return
            if (crossfadePhase != CrossfadePhase.Idle) {
                if (
                    crossfadePhase == CrossfadePhase.Fading &&
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                    mediaItem?.mediaId == secondaryTrackId
                ) {
                    // 主播放器已自动进入下一首：立刻交接，避免它输出下一首的音频。
                    handoverCrossfade()
                    return
                }
                cancelCrossfade()
            }
            syncActiveTrack(active)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) {
                MusicRhythm.silence()
                processor?.resetRhythm()
                if (crossfadePhase != CrossfadePhase.Idle) cancelCrossfade()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (crossfadePhase == CrossfadePhase.Idle) return
            if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION &&
                reason != Player.DISCONTINUITY_REASON_INTERNAL &&
                reason != Player.DISCONTINUITY_REASON_SILENCE_SKIP
            ) {
                cancelCrossfade()
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // 交叉淡化期间修改队列或元数据会取消过渡，避免两个播放器的队列不一致。
            if (crossfadePhase != CrossfadePhase.Idle) cancelCrossfade()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                processor?.finishTrack()
                boundActiveTrackId = null
                MusicRhythm.silence()
                processor?.resetRhythm()
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (repeatMode == Player.REPEAT_MODE_ONE && crossfadePhase != CrossfadePhase.Idle) {
                cancelCrossfade()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.init(this)
        // 音频设置、律动开关与逐曲响度记录都在后台读取，避免服务创建时占主线程；
        // 未读完前音频处理器按默认设置工作，响度按未缓存曲目在播放中测量。
        ioScope.launch {
            runCatching {
                AudioProcessingRuntime.initialize { AudioSettingsStore.load() }
            }
            // 界面尚未创建时也要读取律动背景开关，关闭时避免无谓的分析计算。
            runCatching {
                MusicRhythm.setAnalysisEnabled(AppearanceStore.load().rhythmAnalysisEnabled)
            }
            val loaded = runCatching { LoudnessStore.load() }.getOrDefault(emptyMap())
            loudnessRecords.putAll(loaded)
        }

        // 先由本服务创建通知渠道，媒体通知沿用同一 id，以使用渠道的中文名与静音设置。
        ensureChannels()
        setMediaNotificationProvider(buildMediaNotificationProvider())

        val httpClient = OkHttpClient.Builder()
            .addInterceptor(NetworkLogInterceptor())
            .followRedirects(true)
            .build()
        this.httpClient = httpClient
        dataSourceFactory = DefaultDataSource.Factory(
            this,
            OkHttpDataSource.Factory(httpClient)
                .setDefaultRequestProperties(BILLI_REQUEST_HEADERS)
                .setUserAgent(FOLLOW_USER_AGENT),
        )

        val (exoPlayer, exoProcessor) = createPlayer(handleAudioFocus = true, publishesRhythm = true)
        player = exoPlayer
        processor = exoProcessor
        exoPlayer.addListener(playerListener)

        val builder = MediaSession.Builder(this, exoPlayer)
        playerPendingIntent(this)?.let(builder::setSessionActivity)
        session = builder.build()

        liveUpdate = PlaybackLiveUpdate(this).also { it.attach(exoPlayer) }
        startCrossfadeWatch()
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
        watchJob?.cancel()
        watchJob = null
        cancelCrossfade()
        processor?.finishTrack()
        processor = null
        player?.removeListener(playerListener)
        liveUpdate?.release()
        liveUpdate = null
        session?.release()
        session = null
        player?.release()
        player = null
        MusicRhythm.silence()
        serviceScope.cancel()
        // ioScope 不立刻取消：finishTrack 触发的缓存写入要能跑完，
        // 限并行度为 1 时排在其后的关闭任务会在写入文件完成后才执行。
        val scopeToClose = ioScope
        scopeToClose.launch { scopeToClose.cancel() }
        // 播放用的网络客户端也在此处关闭连接池与线程。
        httpClient?.let { client ->
            runCatching { client.dispatcher.executorService.shutdown() }
            runCatching { client.connectionPool.evictAll() }
        }
        httpClient = null
        super.onDestroy()
    }

    /** 用统一的数据源、音频属性与响度处理器创建播放器。 */
    internal fun createPlayer(
        handleAudioFocus: Boolean,
        publishesRhythm: Boolean,
    ): Pair<ExoPlayer, LoudnessNormalizerProcessor> {
        val exoProcessor = LoudnessNormalizerProcessor(
            settings = { AudioProcessingRuntime.settings },
            onMeasured = ::onRecordMeasured,
            publishesRhythm = publishesRhythm,
        )
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessorChain(
                    DefaultAudioSink.DefaultAudioProcessorChain(
                        arrayOf<AudioProcessor>(exoProcessor),
                        SilenceSkippingAudioProcessor(),
                        SonicAudioProcessor(),
                    ),
                )
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                .build()
        }
        val exoPlayer = ExoPlayer.Builder(this, renderersFactory, DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(AUDIO_ATTRIBUTES, handleAudioFocus)
            .setHandleAudioBecomingNoisy(handleAudioFocus)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        return exoPlayer to exoProcessor
    }

    // ---------------------------------------------------------------- 响度缓存

    internal fun syncActiveTrack(active: Player) {
        val id = active.currentMediaItem?.mediaId
        val activeProcessor = processor
        if (id != boundActiveTrackId) {
            boundActiveTrackId = id
            activeProcessor?.startTrack(id, id?.let { loudnessRecords[it] })
        }
        val duration = active.duration
        if (duration > 0L) activeProcessor?.updateExpectedDuration(duration)
    }

    private fun onRecordMeasured(trackId: String, record: LoudnessRecord) {
        loudnessRecords[trackId] = record
        val snapshot = loudnessRecords.toMap()
        ioScope.launch { LoudnessStore.save(snapshot) }
    }

    private fun buildMediaNotificationProvider(): DefaultMediaNotificationProvider {
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setNotificationId(NotificationIds.Playback)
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

        private const val NOTIFICATION_ICON_NAME = "ic_notification"
        private const val EXTRA_OPEN_PLAYER = "dev.follow.music.extra.OPEN_PLAYER"

        private val AUDIO_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        private val BILLI_REQUEST_HEADERS: Map<String, String> = mapOf(
            "Referer" to "https://www.bilibili.com/",
            "Origin" to "https://www.bilibili.com",
            "Accept" to "*/*",
        )

        /**
         * 按名称查找通知小图标的资源 id。
         *
         * 图标位于应用模块的资源中，共享模块无法访问其 R 类，因此按名称查找；
         * 找不到时返回 media3 自带的音符图标，不影响通知可用。
         */
        fun notificationIconRes(context: Context): Int {
            val res = context.resources
            val found = res.getIdentifier(NOTIFICATION_ICON_NAME, "drawable", context.packageName)
            return if (found != 0) found else androidx.media3.session.R.drawable.media3_notification_small_icon
        }

        /** 点击通知或胶囊时直接进入播放页，不回到上次停留的分区。 */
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

        /** 读取意图中的打开播放页标记。 */
        fun readsOpenPlayer(intent: Intent?): Boolean =
            intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true
    }
}
