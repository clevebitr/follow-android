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

// 缓存曲目用静态增益，未缓存曲目边播边测
// agents see: .agents/memories/codes/playback-LoudnessNormalizer.md#双模式增益与缓存
/**
 * 响度均衡处理器。
 *
 * 未缓存曲目播放时累计整体 RMS 并向目标响度平滑调整（降低快、提升慢），
 * 达到时长要求后将测量结果交给服务保存；已缓存曲目按记录使用静态增益。
 * 两种模式都带峰值限幅，使输出不超过约 -2 dBFS。
 *
 * 曲目绑定与累计统计由主线程（换曲、保存到文件）和音频线程共享，用锁保护；
 * 逐块增益与限幅器只在音频线程读写。每块统计校验 `generation`，切曲瞬间的旧缓冲不计入新曲目。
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

    // 以下字段仅在音频线程读写
    private var appliedGeneration: Long = Long.MIN_VALUE
    private var currentGain: Float = 1f
    private var limiterGain: Float = 1f
    private var framePeaks = FloatArray(0)
    private var limiterEnvelope = FloatArray(0)
    private var rhythmActive = false

    /** 切换曲目：结算上一首的测量记录，并绑定新曲目及其缓存记录。 */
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

    /** 播放结束或服务退出：结算当前曲目的测量记录并解除绑定。 */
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

    /** 设置曲目总时长，用于判断累计片段是否足够长：短于总时长一半时不保存到文件。 */
    fun updateExpectedDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        synchronized(lock) { expectedDurationMs = durationMs }
    }

    /** 只有当前活跃播放器发布律动快照，避免交叉淡化时两个处理器互相覆盖。 */
    fun setPublishesRhythm(enabled: Boolean) {
        publishesRhythm = enabled
    }

    /** 重置律动分析器的内部累计状态；快照清零由调用方另行处理。 */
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
                    // 刚开始播放或从暂停、关闭状态恢复时重置分析器，避免上次的高响度残留影响本次结果。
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
                // 已处理时长按全部样本累计，响度只累计非静音块，避免长间奏降低整体电平。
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

        // 反向限制增益上限的上升步长，使峰值前的帧提前降低，避免增益在峰值处突然变化。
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
