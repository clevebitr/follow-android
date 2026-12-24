package dev.follow.music.playback

import dev.follow.music.core.MusicRhythm
import dev.follow.music.core.MusicRhythmRange
import dev.follow.music.core.MusicRhythmTracker
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 轻量音频频谱分析。
 *
 * 在音频线程上按约 20 毫秒一窗累计整体响度，并用两个一阶低通滤波器把信号拆成低频、中频与高频：
 * 250 Hz 低通输出作为低频，2000 Hz 低通减去低频得到中频，原始信号减去 2000 Hz 低通得到高频。
 * 各频段能量换算为 dB 并归一化后交给 [MusicRhythmTracker] 做平滑与起拍检测，再发布到 [MusicRhythm]。
 * 只做数值计算，除快照发布外不分配对象，接入现有 PCM 处理链随音频处理一起运行。
 */
internal class AudioRhythmAnalyzer {

    private var sampleRate = 0
    private var bassAlpha = 0f
    private var midAlpha = 0f
    private var windowFrames = 1024
    private var bassLowState = 0f
    private var highCutState = 0f
    private var windowCount = 0
    private var levelSumSquares = 0.0
    private var bassSumSquares = 0.0
    private var midSumSquares = 0.0
    private var highSumSquares = 0.0
    private val tracker = MusicRhythmTracker()

    fun configure(sampleRate: Int, channelCount: Int) {
        if (sampleRate <= 0 || channelCount <= 0) return
        this.sampleRate = sampleRate
        bassAlpha = onePoleAlpha(BassCutoffHz, sampleRate)
        midAlpha = onePoleAlpha(MidCutoffHz, sampleRate)
        windowFrames = (sampleRate / WindowsPerSecond).coerceAtLeast(256)
        reset()
    }

    fun reset() {
        bassLowState = 0f
        highCutState = 0f
        windowCount = 0
        levelSumSquares = 0.0
        bassSumSquares = 0.0
        midSumSquares = 0.0
        highSumSquares = 0.0
        tracker.reset()
    }

    /** 读取 PCM16 输入；按绝对下标取值，不改变 buffer 的 position。 */
    fun feedPcm16(buffer: ByteBuffer, frames: Int, channels: Int) {
        if (sampleRate <= 0 || channels <= 0) return
        var index = buffer.position()
        val inverseChannels = 1f / channels
        for (frame in 0 until frames) {
            var mono = 0f
            for (channel in 0 until channels) {
                mono += buffer.getShort(index) / 32768f
                index += 2
            }
            feedMono(mono * inverseChannels)
        }
    }

    /** 读取 PCM float 输入；按绝对下标取值，不改变 buffer 的 position。 */
    fun feedFloat(buffer: ByteBuffer, frames: Int, channels: Int) {
        if (sampleRate <= 0 || channels <= 0) return
        var index = buffer.position()
        val inverseChannels = 1f / channels
        for (frame in 0 until frames) {
            var mono = 0f
            for (channel in 0 until channels) {
                mono += buffer.getFloat(index)
                index += 4
            }
            feedMono(mono * inverseChannels)
        }
    }

    private fun feedMono(mono: Float) {
        bassLowState += (mono - bassLowState) * bassAlpha
        highCutState += (mono - highCutState) * midAlpha
        val midSignal = highCutState - bassLowState
        val highSignal = mono - highCutState
        levelSumSquares += mono * mono
        bassSumSquares += bassLowState * bassLowState
        midSumSquares += midSignal * midSignal
        highSumSquares += highSignal * highSignal
        windowCount++
        if (windowCount >= windowFrames) flushWindow()
    }

    private fun flushWindow() {
        val dt = windowCount.toFloat() / sampleRate
        tracker.update(
            dtSeconds = dt,
            level = MusicRhythmRange.normalize(
                rmsDb(levelSumSquares, windowCount),
                MusicRhythmRange.LevelFloorDb,
                MusicRhythmRange.LevelCeilDb,
            ),
            bass = MusicRhythmRange.normalize(
                rmsDb(bassSumSquares, windowCount),
                MusicRhythmRange.BassFloorDb,
                MusicRhythmRange.BassCeilDb,
            ),
            mid = MusicRhythmRange.normalize(
                rmsDb(midSumSquares, windowCount),
                MusicRhythmRange.MidFloorDb,
                MusicRhythmRange.MidCeilDb,
            ),
            high = MusicRhythmRange.normalize(
                rmsDb(highSumSquares, windowCount),
                MusicRhythmRange.HighFloorDb,
                MusicRhythmRange.HighCeilDb,
            ),
        )
        windowCount = 0
        levelSumSquares = 0.0
        bassSumSquares = 0.0
        midSumSquares = 0.0
        highSumSquares = 0.0
    }

    /** 均方根换算为 dB；接近静音时返回足够低的值，归一化后为 0。 */
    private fun rmsDb(sumSquares: Double, count: Int): Float {
        if (count <= 0) return -120f
        val rms = sqrt(sumSquares / count).toFloat()
        if (rms <= 1e-5f) return -120f
        return 20f * log10(rms)
    }

    private fun onePoleAlpha(cutoffHz: Float, sampleRate: Int): Float =
        (1.0 - exp(-2.0 * PI * cutoffHz / sampleRate)).toFloat().coerceIn(0f, 1f)

    private companion object {
        const val BassCutoffHz = 250f
        const val MidCutoffHz = 2000f
        const val WindowsPerSecond = 50
    }
}
