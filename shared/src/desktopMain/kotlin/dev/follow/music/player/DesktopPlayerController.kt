package dev.follow.music.player

import dev.follow.music.core.AppLog
import dev.follow.music.core.AudioQuality
import dev.follow.music.core.MusicRhythm
import dev.follow.music.core.MusicRhythmRange
import dev.follow.music.core.MusicRhythmTracker
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.Track
import dev.follow.music.data.AudioCache
import javafx.application.Platform as FxPlatform
import javafx.scene.media.AudioSpectrumListener
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jaudiotagger.audio.AudioFileIO
import java.io.File
import java.net.URI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

actual fun createPlayerController(): PlayerController = DesktopPlayerController()

/** 跳转后播放器上报位置尚未追上时的容差与最长等待时间。 */
private const val SEEK_SETTLE_TOLERANCE_MS = 800L
private const val SEEK_SETTLE_TIMEOUT_MS = 1_200L

/** 等待本地音频缓存完成的最长轮询次数与间隔。 */
private const val CACHE_WAIT_ATTEMPTS = 60
private const val CACHE_WAIT_INTERVAL_MS = 300L

/** 频谱分析的回调间隔与频带数，与 Android 侧的 50Hz 分析节拍保持一致。 */
private const val SPECTRUM_INTERVAL_SECONDS = 0.05
private const val SPECTRUM_BANDS = 32

/**
 * 频谱频带按对数频率均分，下面两个比例把频带划分成低、中、高三段。
 *
 * 20–250 Hz 约占 36%，250–2000 Hz 约占 30%，其余为 2000 Hz 以上，
 * 与 Android 侧一阶低通滤波器的分界保持一致。
 */
private const val BASS_BAND_FRACTION = 0.36f
private const val MID_BAND_FRACTION = 0.30f

/**
 * 桌面端播放控制器：基于 JavaFX Media 实现 [PlayerController]。
 *
 * 队列与播放指令都在 JavaFX 应用线程执行；状态与进度通过 StateFlow 发布。
 * JavaFX Media 不会给请求附加 Referer，哔哩哔哩直链会被拒绝，因此远程音频优先等待
 * 共享层的本地缓存完成后再播放，缓存失败时才回退到直链。
 * 播放中的频谱由 AudioSpectrumListener 分析后写入 [MusicRhythm]，供界面律动使用。
 */
private class DesktopPlayerController : PlayerController {

    private val mutableState = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    private val mutableProgress = MutableStateFlow(PlaybackProgress())
    override val progress: StateFlow<PlaybackProgress> = mutableProgress.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var queue: List<PlayableTrack> = emptyList()
    private var index: Int = 0
    private var repeatMode: RepeatMode = RepeatMode.All
    private var wantPlay: Boolean = false
    private var player: MediaPlayer? = null
    private var pendingSeekMs: Long? = null
    private var pendingSeekAtMs: Long = 0L
    private var loadToken: Int = 0
    private var released: Boolean = false

    private val rhythmTracker = MusicRhythmTracker()
    private var currentQuality: AudioQuality = AudioQuality()

    init {
        Fx.ensureStarted()
    }

    override fun playQueue(tracks: List<PlayableTrack>, startIndex: Int, startPositionMs: Long) {
        Fx.run {
            if (released) return@run
            queue = tracks
            index = startIndex.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
            wantPlay = true
            loadCurrent(startPositionMs)
        }
    }

    override fun appendQueue(tracks: List<PlayableTrack>) {
        Fx.run {
            if (tracks.isEmpty()) return@run
            queue = queue + tracks
            publishState()
        }
    }

    override fun clearUpcoming() {
        Fx.run {
            if (queue.isEmpty()) return@run
            queue = queue.take(index + 1)
            publishState()
        }
    }

    override fun updateMetadata(track: Track) {
        Fx.run {
            queue = queue.map { playable ->
                if (playable.track.id == track.id) playable.copy(track = track) else playable
            }
            publishState()
        }
    }

    override fun togglePlayPause() {
        Fx.run {
            val current = player ?: return@run
            val shouldPause = wantPlay
            if (shouldPause) {
                current.pause()
                wantPlay = false
                MusicRhythm.silence()
            } else {
                wantPlay = true
                current.play()
            }
            publishState()
        }
    }

    override fun next() {
        Fx.run {
            if (queue.isEmpty()) return@run
            pendingSeekMs = null
            if (index + 1 < queue.size) {
                index += 1
                wantPlay = true
                loadCurrent(0L)
            } else if (repeatMode == RepeatMode.All) {
                index = 0
                wantPlay = true
                loadCurrent(0L)
            }
        }
    }

    override fun previous() {
        Fx.run {
            val current = player ?: return@run
            val positionMs = current.currentTime?.toMillis() ?: 0.0
            if (positionMs > 3_000.0) {
                pendingSeekMs = 0L
                pendingSeekAtMs = System.currentTimeMillis()
                current.seek(Duration.ZERO)
                return@run
            }
            if (index > 0) {
                index -= 1
                loadCurrent(0L)
            } else if (repeatMode == RepeatMode.All && queue.isNotEmpty()) {
                index = queue.lastIndex
                loadCurrent(0L)
            } else {
                pendingSeekMs = 0L
                pendingSeekAtMs = System.currentTimeMillis()
                current.seek(Duration.ZERO)
            }
        }
    }

    // 跳转后先上报目标位置，屏蔽旧进度
    override fun seekTo(positionMs: Long) {
        Fx.run {
            val current = player ?: return@run
            val durationMs = mutableState.value.durationMs
            val target = if (durationMs > 0L) {
                positionMs.coerceIn(0L, durationMs)
            } else {
                positionMs.coerceAtLeast(0L)
            }
            pendingSeekMs = target
            pendingSeekAtMs = System.currentTimeMillis()
            current.seek(Duration.millis(target.toDouble()))
            mutableProgress.value = mutableProgress.value.copy(positionMs = target)
        }
    }

    override fun cycleRepeatMode() {
        Fx.run {
            repeatMode = when (repeatMode) {
                RepeatMode.All -> RepeatMode.One
                RepeatMode.One -> RepeatMode.Off
                RepeatMode.Off -> RepeatMode.All
            }
            publishState()
        }
    }

    override fun stop() {
        Fx.run {
            wantPlay = false
            pendingSeekMs = null
            loadToken += 1
            queue = emptyList()
            index = 0
            disposePlayer()
            MusicRhythm.silence()
            currentQuality = AudioQuality()
            mutableState.value = PlaybackState(repeatMode = repeatMode)
            mutableProgress.value = PlaybackProgress()
        }
    }

    override fun release() {
        Fx.run {
            released = true
            wantPlay = false
            loadToken += 1
            queue = emptyList()
            disposePlayer()
            MusicRhythm.silence()
        }
        scope.cancel()
    }

    private fun loadCurrent(startPositionMs: Long) {
        disposePlayer()
        MusicRhythm.silence()
        rhythmTracker.reset()
        val playable = queue.getOrNull(index)
        if (playable == null) {
            mutableState.value = PlaybackState(repeatMode = repeatMode)
            mutableProgress.value = PlaybackProgress()
            return
        }
        val track = playable.track
        val token = ++loadToken
        pendingSeekMs = startPositionMs.takeIf { it > 0L }
        pendingSeekAtMs = System.currentTimeMillis()
        currentQuality = AudioQuality()
        mutableState.value = PlaybackState(
            trackId = track.id,
            title = track.title,
            artist = track.displayArtist,
            coverUrl = track.coverUrl,
            isPlaying = false,
            playWhenReady = wantPlay,
            isBuffering = true,
            durationMs = track.durationMs,
            queueIds = queue.map { it.track.id },
            index = index,
            repeatMode = repeatMode,
            error = null,
            audioQuality = currentQuality,
        )
        mutableProgress.value = PlaybackProgress(
            positionMs = startPositionMs.coerceAtLeast(0L),
            bufferedMs = 0L,
        )

        val remote = playable.audioUrl.startsWith("http", ignoreCase = true)
        if (!remote) {
            startPlayer(playable.audioUrl, startPositionMs)
            return
        }

        // 远程音频先看本地缓存；没有缓存时触发后台下载并等待完成，超时或失败再回退到直链。
        val cached = runCatching { AudioCache.cachedUri(track.id) }.getOrNull()
        if (cached != null) {
            startPlayer(cached, startPositionMs)
            return
        }
        AudioCache.ensureCached(track.id, playable.audioUrl)
        scope.launch {
            var local: String? = null
            var attempt = 0
            while (attempt < CACHE_WAIT_ATTEMPTS && local == null) {
                local = runCatching { AudioCache.cachedUri(track.id) }.getOrNull()
                if (local == null) {
                    attempt += 1
                    delay(CACHE_WAIT_INTERVAL_MS)
                }
            }
            val resolved = local ?: playable.audioUrl
            Fx.run {
                if (token != loadToken || released) return@run
                startPlayer(resolved, startPositionMs)
            }
        }
    }

    private fun startPlayer(sourceUrl: String, startPositionMs: Long) {
        val track = queue.getOrNull(index)?.track ?: return
        val media = runCatching { Media(sourceUrl) }.getOrElse { error ->
            fail("无法加载音频：${error.message ?: error::class.simpleName}")
            return
        }
        val created = runCatching { MediaPlayer(media) }.getOrElse { error ->
            fail("无法创建播放器：${error.message ?: error::class.simpleName}")
            return
        }
        created.cycleCount = 1
        created.audioSpectrumInterval = SPECTRUM_INTERVAL_SECONDS
        created.audioSpectrumNumBands = SPECTRUM_BANDS
        created.audioSpectrumListener = AudioSpectrumListener { _, _, magnitudes, _ ->
            onSpectrum(magnitudes)
        }
        created.setOnEndOfMedia { handleEnd() }
        created.errorProperty().addListener { _, _, error ->
            if (error != null) fail(error.message ?: "播放失败")
        }
        created.statusProperty().addListener { _, _, _ -> publishState() }
        created.totalDurationProperty().addListener { _, _, _ -> publishState() }
        created.currentTimeProperty().addListener { _, _, time -> publishProgress(time) }
        created.setOnReady {
            pendingSeekMs?.let { target -> created.seek(Duration.millis(target.toDouble())) }
            if (wantPlay) created.play() else created.pause()
            publishState()
        }
        player = created
        currentQuality = AudioQuality()
        // 读取音频头放到后台线程，避免起播时在 JavaFX 线程做磁盘解析。
        val qualityToken = loadToken
        scope.launch {
            val quality = readQuality(sourceUrl)
            if (!quality.hasInfo) return@launch
            Fx.run {
                if (released || qualityToken != loadToken) return@run
                currentQuality = quality
                mutableState.value = mutableState.value.copy(audioQuality = quality)
            }
        }
        AppLog.info("player", "开始播放：${track.title}")
        // 必须立即调用 play()：JavaFX Media 只有在请求播放后才开始加载，onReady 才会触发。
        if (wantPlay) created.play()
    }

    /** 把频谱回调换算为整体响度与低、中、高频段能量，交给共用分析器发布到 [MusicRhythm]。 */
    private fun onSpectrum(magnitudes: FloatArray) {
        if (!MusicRhythm.enabled || magnitudes.isEmpty()) return
        val count = magnitudes.size
        val bassEnd = (count * BASS_BAND_FRACTION).toInt().coerceIn(1, count)
        val midEnd = (count * (BASS_BAND_FRACTION + MID_BAND_FRACTION))
            .toInt()
            .coerceIn((bassEnd + 1).coerceAtMost(count), count)
        rhythmTracker.update(
            dtSeconds = SPECTRUM_INTERVAL_SECONDS.toFloat(),
            level = MusicRhythmRange.normalize(
                bandDb(magnitudes, 0, count),
                MusicRhythmRange.LevelFloorDb,
                MusicRhythmRange.LevelCeilDb,
            ),
            bass = MusicRhythmRange.normalize(
                bandDb(magnitudes, 0, bassEnd),
                MusicRhythmRange.BassFloorDb,
                MusicRhythmRange.BassCeilDb,
            ),
            mid = MusicRhythmRange.normalize(
                bandDb(magnitudes, bassEnd, midEnd),
                MusicRhythmRange.MidFloorDb,
                MusicRhythmRange.MidCeilDb,
            ),
            high = MusicRhythmRange.normalize(
                bandDb(magnitudes, midEnd, count),
                MusicRhythmRange.HighFloorDb,
                MusicRhythmRange.HighCeilDb,
            ),
        )
    }

    /** 把指定频带范围的 dB 值换算为线性功率求平均后再转回 dB，避免对数域平均低估能量。 */
    private fun bandDb(magnitudes: FloatArray, from: Int, to: Int): Float {
        if (to <= from) return -120f
        var power = 0.0
        for (index in from until to) {
            val db = magnitudes[index].coerceIn(-120f, 0f)
            power += 10.0.pow(db / 10.0)
        }
        val average = power / (to - from)
        if (average <= 1e-12) return -120f
        return (10.0 * log10(average)).toFloat()
    }

    private fun handleEnd() {
        when (repeatMode) {
            RepeatMode.One -> {
                pendingSeekMs = 0L
                pendingSeekAtMs = System.currentTimeMillis()
                player?.seek(Duration.ZERO)
                player?.play()
            }
            else -> {
                if (index + 1 < queue.size) {
                    index += 1
                    wantPlay = true
                    loadCurrent(0L)
                } else if (repeatMode == RepeatMode.All && queue.isNotEmpty()) {
                    index = 0
                    wantPlay = true
                    loadCurrent(0L)
                } else {
                    // 队尾且不循环：停在最后一首，允许用户再次按播放从头开始。
                    wantPlay = false
                    MusicRhythm.silence()
                    publishState()
                }
            }
        }
    }

    private fun publishProgress(time: Duration?) {
        val current = player ?: return
        val reported = (time?.toMillis() ?: 0.0).toLong().coerceAtLeast(0L)
        val target = pendingSeekMs
        val position = if (target != null && isSeekStillPending(target, reported)) {
            target
        } else {
            pendingSeekMs = null
            reported
        }
        // JavaFX Media 不提供缓冲进度，按当前播放位置上报，界面不显示缓冲条。
        mutableProgress.value = PlaybackProgress(
            positionMs = position,
            bufferedMs = position,
        )
    }

    private fun isSeekStillPending(targetMs: Long, reportedMs: Long): Boolean {
        if (abs(reportedMs - targetMs) <= SEEK_SETTLE_TOLERANCE_MS) return false
        return System.currentTimeMillis() - pendingSeekAtMs <= SEEK_SETTLE_TIMEOUT_MS
    }

    private fun publishState() {
        val current = player
        val track = queue.getOrNull(index)?.track
        if (current == null || track == null) return
        val status = current.status
        val totalMs = current.totalDuration?.toMillis()?.toLong() ?: 0L
        val duration = if (totalMs > 0L) totalMs else track.durationMs
        val error = current.error?.message
        val settled = status == MediaPlayer.Status.PLAYING ||
            status == MediaPlayer.Status.PAUSED ||
            status == MediaPlayer.Status.READY ||
            status == MediaPlayer.Status.STALLED
        mutableState.value = PlaybackState(
            trackId = track.id,
            title = track.title,
            artist = track.displayArtist,
            coverUrl = track.coverUrl,
            isPlaying = status == MediaPlayer.Status.PLAYING,
            playWhenReady = wantPlay,
            isBuffering = status == MediaPlayer.Status.STALLED ||
                (wantPlay && status == MediaPlayer.Status.UNKNOWN),
            durationMs = duration,
            queueIds = queue.map { it.track.id },
            index = index,
            repeatMode = repeatMode,
            error = when {
                error != null -> error
                settled -> null
                else -> mutableState.value.error
            },
            audioQuality = currentQuality,
        )
    }

    /** 读取本地音频文件的采样率、位深、码率与编码；远程直链或解析失败时返回空对象。 */
    private fun readQuality(sourceUrl: String): AudioQuality {
        if (!sourceUrl.startsWith("file:", ignoreCase = true)) return AudioQuality()
        val file = runCatching { File(URI(sourceUrl)) }.getOrNull() ?: return AudioQuality()
        if (!file.isFile) return AudioQuality()
        return runCatching {
            val header = AudioFileIO.read(file).audioHeader
            AudioQuality(
                sampleRateHz = header.sampleRateAsNumber.takeIf { it > 0 }
                    ?: header.sampleRate?.toIntOrNull()?.takeIf { it > 0 }
                    ?: 0,
                bitDepth = header.bitsPerSample.takeIf { it > 0 } ?: 0,
                bitrateKbps = header.bitRate?.toIntOrNull()?.takeIf { it > 0 }
                    ?: (header.bitRateAsNumber / 1000L).toInt().takeIf { it > 0 }
                    ?: 0,
                codec = codecLabelOf(header.encodingType, header.format),
                channels = header.channels?.toIntOrNull()?.takeIf { it > 0 } ?: 0,
            )
        }.getOrDefault(AudioQuality())
    }

    private fun codecLabelOf(encodingType: String?, format: String?): String {
        val raw = encodingType.orEmpty().ifBlank { format.orEmpty() }.trim()
        val upper = raw.uppercase()
        return when {
            upper.contains("AAC") || upper.contains("MP4") -> "AAC"
            upper.contains("FLAC") -> "FLAC"
            upper.contains("ALAC") -> "ALAC"
            upper.contains("LAYER 3") || upper.contains("MP3") || upper.contains("MPEG") -> "MP3"
            upper.contains("VORBIS") -> "Vorbis"
            upper.contains("OPUS") -> "Opus"
            upper.contains("WAV") || upper.contains("PCM") -> "PCM"
            upper.contains("AIFF") -> "AIFF"
            upper.contains("DSF") || upper.contains("DSD") -> "DSD"
            else -> raw
        }
    }

    private fun fail(message: String) {
        AppLog.error("player", "播放器错误：$message")
        MusicRhythm.silence()
        mutableState.value = mutableState.value.copy(
            isPlaying = false,
            isBuffering = false,
            error = message,
        )
    }

    private fun disposePlayer() {
        val current = player ?: return
        player = null
        runCatching { current.audioSpectrumListener = null }
        runCatching { current.stop() }
        runCatching { current.dispose() }
    }
}

/** JavaFX 工具箱的启动与线程切换。 */
private object Fx {

    @Volatile
    private var started: Boolean = false

    @Synchronized
    fun ensureStarted(): Boolean {
        if (started) return true
        return runCatching {
            FxPlatform.startup { FxPlatform.setImplicitExit(false) }
            started = true
            true
        }.getOrElse { error ->
            // 已经启动过时 startup 会抛出 IllegalStateException，此时工具箱仍然可用。
            if (error is IllegalStateException) {
                started = true
                true
            } else {
                AppLog.error("player", "JavaFX 初始化失败：${error.message}")
                false
            }
        }
    }

    fun run(block: () -> Unit) {
        if (!ensureStarted()) return
        if (FxPlatform.isFxApplicationThread()) {
            block()
        } else {
            runCatching { FxPlatform.runLater(block) }
        }
    }
}
