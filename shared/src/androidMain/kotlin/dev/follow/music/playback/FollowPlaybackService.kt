package dev.follow.music.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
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
import dev.follow.music.core.LoudnessMath
import dev.follow.music.core.LoudnessRecord
import dev.follow.music.core.MusicRhythm
import dev.follow.music.data.AppearanceStore
import dev.follow.music.data.AudioProcessingRuntime
import dev.follow.music.data.AudioSettingsStore
import dev.follow.music.data.LoudnessStore
import dev.follow.music.net.FOLLOW_USER_AGENT
import dev.follow.music.platform.AppContextHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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

    private var player: ExoPlayer? = null
    private var processor: LoudnessNormalizerProcessor? = null
    private var session: MediaSession? = null
    private var liveUpdate: PlaybackLiveUpdate? = null
    private lateinit var dataSourceFactory: DataSource.Factory
    private var httpClient: OkHttpClient? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val loudnessRecords = ConcurrentHashMap<String, LoudnessRecord>()
    private var boundActiveTrackId: String? = null
    private var watchJob: Job? = null

    // 交叉淡化状态只由主线程改写
    private var crossfadePhase = CrossfadePhase.Idle
    private var secondaryPlayer: ExoPlayer? = null
    private var secondaryProcessor: LoudnessNormalizerProcessor? = null
    private var secondaryTrackId: String? = null
    private var crossfadeSourceIndex: Int = C.INDEX_UNSET
    private var crossfadeStartedAtMs: Long = 0L
    private var crossfadeDurationMs: Long = 0L

    private val playerListener = object : Player.Listener {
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
        AudioProcessingRuntime.initialize { AudioSettingsStore.load() }
        // 界面尚未创建时也要读取律动背景开关，关闭时避免无谓的分析计算。
        MusicRhythm.enabled = AppearanceStore.load().panelRhythmEnabled
        // 逐曲响度记录可能较大，放到后台读取；未读完时按未缓存曲目在播放中测量。
        ioScope.launch {
            val loaded = runCatching { LoudnessStore.load() }.getOrDefault(emptyMap())
            loudnessRecords.putAll(loaded)
        }

        // 先由本服务创建通知渠道，媒体通知沿用同一 id，以使用渠道的中文名与静音设置。
        ensureChannels()
        setMediaNotificationProvider(buildMediaNotificationProvider())

        val httpClient = OkHttpClient.Builder()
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
    private fun createPlayer(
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

    private fun syncActiveTrack(active: Player) {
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

    // ---------------------------------------------------------------- 交叉淡化

    private fun startCrossfadeWatch() {
        if (watchJob != null) return
        watchJob = serviceScope.launch {
            while (isActive) {
                val fading = crossfadePhase == CrossfadePhase.Fading
                delay(if (fading) CROSSFADE_TICK_MS else CROSSFADE_WATCH_MS)
                tickCrossfade()
            }
        }
    }

    private fun tickCrossfade() {
        val active = player ?: return
        val settings = AudioProcessingRuntime.settings
        val fadeMs = settings.crossfadeMs
        if (!settings.crossfadeEnabled || fadeMs <= 0L) {
            if (crossfadePhase != CrossfadePhase.Idle) cancelCrossfade()
            return
        }
        when (crossfadePhase) {
            CrossfadePhase.Idle -> maybePrepareCrossfade(active, fadeMs)
            CrossfadePhase.Prepared -> maybeStartFade(active, fadeMs)
            CrossfadePhase.Fading -> updateFade(active)
        }
    }

    private fun maybePrepareCrossfade(active: ExoPlayer, fadeMs: Long) {
        if (!active.isPlaying || active.playbackState != Player.STATE_READY) return
        if (active.repeatMode == Player.REPEAT_MODE_ONE) return
        val duration = active.duration
        if (duration <= 0L) return
        val remaining = duration - active.currentPosition
        val lead = fadeMs + CROSSFADE_PRELOAD_LEAD_MS
        if (remaining <= 0L || remaining > lead) return

        val nextIndex = active.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex == active.currentMediaItemIndex) return
        val nextItem = runCatching { active.getMediaItemAt(nextIndex) }.getOrNull() ?: return
        val nextId = nextItem.mediaId

        val (secondary, secondaryProc) = createPlayer(handleAudioFocus = false, publishesRhythm = false)
        secondary.repeatMode = active.repeatMode
        secondary.shuffleModeEnabled = active.shuffleModeEnabled
        secondary.setMediaItem(nextItem)
        secondary.volume = 0f
        secondaryProc.startTrack(nextId, loudnessRecords[nextId])
        secondary.prepare()

        secondaryPlayer = secondary
        secondaryProcessor = secondaryProc
        secondaryTrackId = nextId
        crossfadeSourceIndex = active.currentMediaItemIndex
        crossfadePhase = CrossfadePhase.Prepared
    }

    private fun maybeStartFade(active: ExoPlayer, fadeMs: Long) {
        val secondary = secondaryPlayer
        if (secondary == null || !active.isPlaying || active.repeatMode == Player.REPEAT_MODE_ONE ||
            active.currentMediaItemIndex != crossfadeSourceIndex
        ) {
            cancelCrossfade()
            return
        }
        if (secondary.playbackState != Player.STATE_READY) {
            if (secondary.playerError != null) {
                cancelCrossfade()
                return
            }
            val remaining = active.duration - active.currentPosition
            if (active.duration > 0L && remaining < CROSSFADE_MIN_DURATION_MS) cancelCrossfade()
            return
        }
        val duration = active.duration
        if (duration <= 0L) return
        val remaining = duration - active.currentPosition
        if (remaining <= 0L) {
            cancelCrossfade()
            return
        }
        if (remaining > fadeMs) return

        crossfadeDurationMs = minOf(fadeMs, remaining).coerceAtLeast(CROSSFADE_MIN_DURATION_MS)
        crossfadeStartedAtMs = SystemClock.elapsedRealtime()
        crossfadePhase = CrossfadePhase.Fading
        active.volume = 1f
        secondary.volume = 0f
        secondary.play()
    }

    private fun updateFade(active: ExoPlayer) {
        val secondary = secondaryPlayer
        if (secondary == null || secondary.playerError != null || !active.playWhenReady || !active.isPlaying) {
            cancelCrossfade()
            return
        }
        if (active.repeatMode == Player.REPEAT_MODE_ONE || active.currentMediaItemIndex != crossfadeSourceIndex) {
            // 主播放器已自动切到下一首：若下一首就是辅助实例的曲目，则直接交接。
            if (active.currentMediaItem?.mediaId == secondaryTrackId) {
                active.volume = 0f
                secondary.volume = 1f
                handoverCrossfade()
            } else {
                cancelCrossfade()
            }
            return
        }

        val progress = if (crossfadeDurationMs <= 0L) {
            1f
        } else {
            ((SystemClock.elapsedRealtime() - crossfadeStartedAtMs).toFloat() / crossfadeDurationMs)
                .coerceIn(0f, 1f)
        }
        val (outGain, inGain) = LoudnessMath.crossfadeGains(progress)
        active.volume = outGain
        secondary.volume = inGain

        val remaining = active.duration - active.currentPosition
        val nearEnd = active.duration > 0L && remaining <= CROSSFADE_HANDOVER_GUARD_MS
        if (progress >= 1f || nearEnd) {
            active.volume = 0f
            secondary.volume = 1f
            handoverCrossfade()
        }
    }

    /** 把 MediaSession 的播放器切换为已准备好下一首的辅助实例，并释放旧播放器。 */
    private fun handoverCrossfade() {
        val oldPlayer = player ?: return
        val oldProcessor = processor
        val nextPlayer = secondaryPlayer
        val nextProcessor = secondaryProcessor
        val nextId = secondaryTrackId

        crossfadePhase = CrossfadePhase.Idle
        secondaryPlayer = null
        secondaryProcessor = null
        secondaryTrackId = null
        crossfadeDurationMs = 0L
        crossfadeSourceIndex = C.INDEX_UNSET

        if (nextPlayer == null || nextProcessor == null) {
            cancelCrossfade()
            return
        }

        oldPlayer.volume = 0f
        nextPlayer.volume = 1f
        oldPlayer.removeListener(playerListener)
        oldProcessor?.setPublishesRhythm(false)
        nextProcessor.setPublishesRhythm(true)

        player = nextPlayer
        processor = nextProcessor
        boundActiveTrackId = nextId
        session?.setPlayer(nextPlayer)
        nextPlayer.addListener(playerListener)
        liveUpdate?.attach(nextPlayer)

        oldProcessor?.finishTrack()
        runCatching { oldPlayer.release() }
        syncActiveTrack(nextPlayer)
    }

    private fun cancelCrossfade() {
        val secondary = secondaryPlayer
        val secondaryProc = secondaryProcessor
        crossfadePhase = CrossfadePhase.Idle
        secondaryPlayer = null
        secondaryProcessor = null
        secondaryTrackId = null
        crossfadeDurationMs = 0L
        crossfadeSourceIndex = C.INDEX_UNSET
        if (secondary != null) {
            secondaryProc?.setPublishesRhythm(false)
            secondaryProc?.finishTrack()
            runCatching { secondary.release() }
        }
        player?.volume = 1f
        processor?.setPublishesRhythm(true)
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

    private enum class CrossfadePhase { Idle, Prepared, Fading }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "follow_playback"
        const val LIVE_UPDATE_CHANNEL_ID = "follow_playback_progress"

        private const val PLAYBACK_NOTIFICATION_ID = 0x0F0100
        private const val NOTIFICATION_ICON_NAME = "ic_notification"
        private const val EXTRA_OPEN_PLAYER = "dev.follow.music.extra.OPEN_PLAYER"

        /** 交叉淡化空闲时的检查间隔。 */
        private const val CROSSFADE_WATCH_MS = 120L

        /** 淡化进行时的音量刷新间隔。 */
        private const val CROSSFADE_TICK_MS = 16L

        /** 提前创建辅助播放器预载下一首的时间余量。 */
        private const val CROSSFADE_PRELOAD_LEAD_MS = 2_000L

        /** 剩余时长不足此值时不开始淡化，由播放器自然切歌。 */
        private const val CROSSFADE_MIN_DURATION_MS = 350L

        /** 距结尾不足此值时提前交接，避免主播放器自动切歌。 */
        private const val CROSSFADE_HANDOVER_GUARD_MS = 150L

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
