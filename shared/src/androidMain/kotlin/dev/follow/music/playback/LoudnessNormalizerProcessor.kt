package dev.follow.music.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.LoudnessMath
import dev.follow.music.core.LoudnessRecord
import dev.follow.music.core.MusicRhythm
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

// 缓存曲目用静态增益，未缓存曲目边播边测，结果按曲目保存到文件
// agents see: .agents/memories/codes/playback-LoudnessNormalizer.md#双模式增益与缓存
/**
 * 响度均衡处理器。
 *
 * 两种工作模式：
 *  - 未缓存曲目：边播边累计整体 RMS，向目标响度平滑调整（降低快、提升慢），
 *    满足时长门槛后把测定结果交给服务保存到文件；
 *  - 已缓存曲目：按记录直接算静态增益，不随段落起伏。
 * 两种模式都带峰值限幅，避免增益把输出推过约 -2 dBFS。
 *
 * 状态分为两组：曲目绑定与累计统计在主线程（换曲、保存到文件）与音频线程之间用锁保护，
 * 逐块增益与限幅器只在音频线程读写。块的统计带 generation 校验，切曲瞬间的旧缓冲不会记到新曲上。
 */
@OptIn(UnstableApi::class)
internal class LoudnessNormalizerProcessor(
    private val settings: () -> AudioProcessingSettings,
    private val onMeasured: (trackId: String, record: LoudnessRecord) -> Unit,
    publishesRhythm: Boolean = true,
) : BaseAudioProcessor() {

    private val lock = Any()
    private val rhythmLock = Any()
    private val rhythmAnalyzer = AudioRhythmAnalyzer()
    @Volatile
    private var publishesRhythm: Boolean = publishesRhythm
    private var boundTrackId: String? = null
    private var cachedRecord: LoudnessRecord? = null
    private var expectedDurationMs: Long = 0L
    private var generation: Long = 0L
    private var sumSquares: Double = 0.0
    private var loudnessSamples: Long = 0L
    private var processedSamples: Long = 0L
    private var peakLinear: Float = 0f
    @Volatile
    private var statsSampleRate: Int = 0
    @Volatile
    private var statsChannelCount: Int = 0

    // 以下字段只在音频线程读写
    private var appliedGeneration: Long = Long.MIN_VALUE
    private var currentGain: Float = 1f
    private var limiterGain: Float = 1f
    private var framePeaks = FloatArray(0)
    private var limiterEnvelope = FloatArray(0)
    private var rhythmActive = false

    /** 换曲：结算上一首的测定记录，并切到新曲目的绑定与缓存记录。 */
    fun startTrack(trackId: String?, cached: LoudnessRecord?) {
        val measured = synchronized(lock) {
            val record = takeMeasuredLocked()
            boundTrackId = trackId
            cachedRecord = cached
            expectedDurationMs = 0L
            generation += 1L
            resetStatsLocked()
            record
        }
        measured?.let { (id, record) -> onMeasured(id, record) }
    }

    /** 播放结束或服务退出：结算当前曲目的测定记录并解绑。 */
    fun finishTrack() {
        val measured = synchronized(lock) {
            val record = takeMeasuredLocked()
            boundTrackId = null
            cachedRecord = null
            expectedDurationMs = 0L
            generation += 1L
            resetStatsLocked()
            record
        }
        measured?.let { (id, record) -> onMeasured(id, record) }
    }

    /** 曲目总时长：用于判断这次累计是否覆盖了足够长的片段，短于一半不保存到文件。 */
    fun updateExpectedDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        synchronized(lock) { expectedDurationMs = durationMs }
    }

    /** 只有当前活跃播放器才发布律动快照，避免交叉淡化时两个处理器互相覆盖。 */
    fun setPublishesRhythm(enabled: Boolean) {
        publishesRhythm = enabled
    }

    /** 暂停或结束时把律动快照清零并重置分析清洗状态。 */
    fun resetRhythm() {
        synchronized(rhythmLock) { rhythmAnalyzer.reset() }
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supported || inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) {
            return AudioFormat.NOT_SET
        }
        statsSampleRate = inputAudioFormat.sampleRate
        statsChannelCount = inputAudioFormat.channelCount
        synchronized(rhythmLock) {
            rhythmAnalyzer.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val inputSize = inputBuffer.remaining()
        if (inputSize <= 0) return
        val outputBuffer = replaceOutputBuffer(inputSize)
        val setting = settings()
        val config = synchronized(lock) {
            ProcessorConfig(generation, boundTrackId, cachedRecord)
        }
        if (config.generation != appliedGeneration) {
            appliedGeneration = config.generation
            resetDsp(config.cached, setting.targetLoudness)
        }

        val format = inputAudioFormat
        val bytesPerSample = when (format.encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }
        val frameSize = format.channelCount * bytesPerSample
        val aligned = frameSize > 0 && inputSize >= frameSize
        if (publishesRhythm && MusicRhythm.enabled && aligned) {
            val rhythmFrames = inputSize / frameSize
            synchronized(rhythmLock) {
                if (!rhythmActive) {
                    // 刚开始播放或从暂停/关闭恢复：清除旧包络，避免上一次的高响度残留冲一下。
                    rhythmAnalyzer.reset()
                    rhythmActive = true
                }
                if (format.encoding == C.ENCODING_PCM_16BIT) {
                    rhythmAnalyzer.feedPcm16(inputBuffer, rhythmFrames, format.channelCount)
                } else {
                    rhythmAnalyzer.feedFloat(inputBuffer, rhythmFrames, format.channelCount)
                }
            }
        } else {
            rhythmActive = false
        }
        if (!setting.normalizeEnabled || config.trackId == null || !aligned) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val frames = inputSize / frameSize
        ensureCapacity(frames)
        val block = when (format.encoding) {
            C.ENCODING_PCM_16BIT -> analyzePcm16(inputBuffer, frames, format.channelCount)
            else -> analyzeFloat(inputBuffer, frames, format.channelCount)
        }
        val snapshot = accumulate(config.generation, block, format.channelCount)

        val targetGain = when {
            config.cached != null -> LoudnessMath.gainForRecord(config.cached, setting.targetLoudness)
            else -> LoudnessMath.normalizationGain(
                rms = snapshot.rms,
                peak = snapshot.peak,
                targetLufs = setting.targetLoudness,
            ) ?: currentGain
        }
        val blockSeconds = frames.toFloat() / format.sampleRate
        val timeConstant = when {
            config.cached != null -> CACHED_SMOOTHING_SECONDS
            targetGain < currentGain -> GAIN_REDUCTION_SECONDS
            else -> GAIN_INCREASE_SECONDS
        }
        val smoothing = smoothingFactor(blockSeconds, timeConstant)
        val nextGain = currentGain + (targetGain - currentGain) * smoothing
        buildGainEnvelope(frames, format.sampleRate, currentGain, nextGain)

        if (format.encoding == C.ENCODING_PCM_16BIT) {
            writePcm16(inputBuffer, outputBuffer, frames, format.channelCount)
        } else {
            writeFloat(inputBuffer, outputBuffer, frames, format.channelCount)
        }
        currentGain = nextGain
        outputBuffer.flip()
    }

    override fun onReset() {
        appliedGeneration = Long.MIN_VALUE
        currentGain = 1f
        limiterGain = 1f
    }

    private fun resetDsp(cached: LoudnessRecord?, targetLufs: Float) {
        val startGain = if (cached != null) {
            LoudnessMath.gainForRecord(cached, targetLufs)
        } else {
            val (rms, peak) = synchronized(lock) {
                LoudnessMath.integratedRms(sumSquares, loudnessSamples) to peakLinear
            }
            LoudnessMath.normalizationGain(rms, peak, targetLufs) ?: 1f
        }
        currentGain = startGain
        limiterGain = startGain
    }

    private fun accumulate(generation: Long, block: BlockStats, channelCount: Int): StatsSnapshot {
        val blockSamples = block.frames.toLong() * channelCount
        val blockRms = LoudnessMath.integratedRms(block.sumSquares, blockSamples)
        return synchronized(lock) {
            if (this.generation == generation) {
                // 完整时长按全部已处理样本算，响度只累计非静音块，避免长间奏把整体电平拉低。
                processedSamples += blockSamples
                if (block.peak > peakLinear) peakLinear = block.peak
                if (blockRms > LoudnessMath.SilenceGateRms) {
                    sumSquares += block.sumSquares
                    loudnessSamples += blockSamples
                }
            }
            StatsSnapshot(
                rms = LoudnessMath.integratedRms(sumSquares, loudnessSamples),
                peak = peakLinear,
            )
        }
    }

    private fun ensureCapacity(frames: Int) {
        if (framePeaks.size < frames) framePeaks = FloatArray(frames)
        if (limiterEnvelope.size < frames) limiterEnvelope = FloatArray(frames)
    }

    private fun analyzePcm16(buffer: ByteBuffer, frames: Int, channelCount: Int): BlockStats {
        var index = buffer.position()
        var sumSquares = 0.0
        var blockPeak = 0f
        for (frame in 0 until frames) {
            var framePeak = 0f
            for (channel in 0 until channelCount) {
                val sample = buffer.getShort(index) / 32768f
                index += 2
                sumSquares += sample * sample
                val magnitude = abs(sample)
                if (magnitude > framePeak) framePeak = magnitude
            }
            framePeaks[frame] = framePeak
            if (framePeak > blockPeak) blockPeak = framePeak
        }
        return BlockStats(sumSquares, frames, blockPeak)
    }

    private fun analyzeFloat(buffer: ByteBuffer, frames: Int, channelCount: Int): BlockStats {
        var index = buffer.position()
        var sumSquares = 0.0
        var blockPeak = 0f
        for (frame in 0 until frames) {
            var framePeak = 0f
            for (channel in 0 until channelCount) {
                val sample = buffer.getFloat(index)
                index += 4
                sumSquares += sample * sample
                val magnitude = abs(sample)
                if (magnitude > framePeak) framePeak = magnitude
            }
            framePeaks[frame] = framePeak
            if (framePeak > blockPeak) blockPeak = framePeak
        }
        return BlockStats(sumSquares, frames, blockPeak)
    }

    private fun buildGainEnvelope(frames: Int, sampleRate: Int, fromGain: Float, toGain: Float) {
        val step = (toGain - fromGain) / frames.coerceAtLeast(1)
        for (frame in 0 until frames) {
            val baseGain = fromGain + step * (frame + 1)
            val peak = framePeaks[frame]
            val peakSafe = if (peak > 0f) LoudnessMath.PeakCeiling / peak else LoudnessMath.MaxGain
            limiterEnvelope[frame] = min(baseGain, peakSafe)
        }

        // 预读一小段，让限幅在峰值前就压低：保证增益不会从低处瞬间抬高。
        val range = LoudnessMath.MaxGain - LoudnessMath.MinGain
        val attackStep = range / (sampleRate * LIMITER_ATTACK_SECONDS).coerceAtLeast(1f)
        for (frame in frames - 2 downTo 0) {
            limiterEnvelope[frame] = min(
                limiterEnvelope[frame],
                limiterEnvelope[frame + 1] + attackStep,
            )
        }
        val releaseStep = range / (sampleRate * LIMITER_RELEASE_SECONDS).coerceAtLeast(1f)
        var previous = limiterGain
        for (frame in 0 until frames) {
            val released = min(limiterEnvelope[frame], previous + releaseStep)
            limiterEnvelope[frame] = released
            previous = released
        }
        limiterGain = limiterEnvelope[frames - 1]
    }

    private fun writePcm16(buffer: ByteBuffer, output: ByteBuffer, frames: Int, channelCount: Int) {
        for (frame in 0 until frames) {
            val gain = limiterEnvelope[frame]
            for (channel in 0 until channelCount) {
                val scaled = (buffer.short.toInt() * gain)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                output.putShort(scaled.toShort())
            }
        }
        while (buffer.hasRemaining()) output.put(buffer.get())
    }

    private fun writeFloat(buffer: ByteBuffer, output: ByteBuffer, frames: Int, channelCount: Int) {
        for (frame in 0 until frames) {
            val gain = limiterEnvelope[frame]
            for (channel in 0 until channelCount) {
                output.putFloat((buffer.float * gain).coerceIn(-1f, 1f))
            }
        }
        while (buffer.hasRemaining()) output.put(buffer.get())
    }

    private fun resetStatsLocked() {
        sumSquares = 0.0
        loudnessSamples = 0L
        processedSamples = 0L
        peakLinear = 0f
    }

    private fun takeMeasuredLocked(): Pair<String, LoudnessRecord>? {
        val id = boundTrackId ?: return null
        if (cachedRecord != null) return null
        val sampleRate = statsSampleRate
        val channels = statsChannelCount
        if (loudnessSamples <= 0L || processedSamples <= 0L || sampleRate <= 0 || channels <= 0) return null
        val analyzedMs = processedSamples / channels * 1000L / sampleRate
        val minimumMs = if (expectedDurationMs > 0L) {
            minOf(MinAnalyzeMs, expectedDurationMs / 2L)
        } else {
            MinAnalyzeMs
        }
        if (analyzedMs < minimumMs) return null
        val rms = LoudnessMath.integratedRms(sumSquares, loudnessSamples)
        if (rms <= LoudnessMath.SilenceGateRms) return null
        return id to LoudnessRecord(
            rmsDb = LoudnessMath.linearToRmsDb(rms),
            peak = peakLinear,
            analyzedMs = analyzedMs,
        )
    }

    private data class ProcessorConfig(
        val generation: Long,
        val trackId: String?,
        val cached: LoudnessRecord?,
    )

    private data class BlockStats(
        val sumSquares: Double,
        val frames: Int,
        val peak: Float,
    )

    private data class StatsSnapshot(
        val rms: Float,
        val peak: Float,
    )

    private companion object {
        const val CACHED_SMOOTHING_SECONDS = 0.25f
        const val GAIN_REDUCTION_SECONDS = 0.25f
        const val GAIN_INCREASE_SECONDS = 4f
        const val LIMITER_ATTACK_SECONDS = 0.005f
        const val LIMITER_RELEASE_SECONDS = 0.1f
        const val MinAnalyzeMs = 15_000L

        fun smoothingFactor(durationSeconds: Float, timeConstantSeconds: Float): Float {
            if (durationSeconds <= 0f) return 0f
            if (timeConstantSeconds <= 0f) return 1f
            return (1.0 - exp(-durationSeconds / timeConstantSeconds)).toFloat().coerceIn(0f, 1f)
        }
    }
}
