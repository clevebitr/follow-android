package dev.follow.music.playback

import dev.follow.music.core.MusicRhythm
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 轻量音频律动分析。
 *
 * 在音频线程上按约 20 毫秒一窗累计整体响度与经一阶低通滤波后的低频能量，
 * 平滑后发布到 [MusicRhythm]；再根据低频相对慢基线的升高做简单的起拍检测。
 * 只做数值计算，除快照发布外不分配对象，接入现有 PCM 处理链随音频处理一起运行。
 */
internal class AudioRhythmAnalyzer {

    private var sampleRate = 0
    private var lowPassAlpha = 0f
    private var windowFrames = 1024
    private var lowPassState = 0f
    private var windowCount = 0
    private var levelSumSquares = 0.0
    private var bassSumSquares = 0.0
    private var smoothLevel = 0f
    private var smoothBass = 0f
    private var slowBass = 0f
    private var pulse = 0f

    fun configure(sampleRate: Int, channelCount: Int) {
        if (sampleRate <= 0 || channelCount <= 0) return
        this.sampleRate = sampleRate
        lowPassAlpha = (1.0 - exp(-2.0 * PI * LowPassCutoffHz / sampleRate)).toFloat().coerceIn(0f, 1f)
        windowFrames = (sampleRate / WindowsPerSecond).coerceAtLeast(256)
        reset()
    }

    fun reset() {
        lowPassState = 0f
        windowCount = 0
        levelSumSquares = 0.0
        bassSumSquares = 0.0
        smoothLevel = 0f
        smoothBass = 0f
        slowBass = 0f
        pulse = 0f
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
        lowPassState += (mono - lowPassState) * lowPassAlpha
        levelSumSquares += mono * mono
        bassSumSquares += lowPassState * lowPassState
        windowCount++
        if (windowCount >= windowFrames) flushWindow()
    }

    private fun flushWindow() {
        val dt = windowCount.toFloat() / sampleRate
        val levelRms = sqrt(levelSumSquares / windowCount).toFloat()
        val bassRms = sqrt(bassSumSquares / windowCount).toFloat()
        val levelTarget = normalize(levelRms, LevelFloorDb, LevelCeilDb)
        val bassTarget = normalize(bassRms, BassFloorDb, BassCeilDb)

        smoothLevel = approach(smoothLevel, levelTarget, dt, LevelAttackSeconds, LevelReleaseSeconds)
        smoothBass = approach(smoothBass, bassTarget, dt, BassAttackSeconds, BassReleaseSeconds)

        // 低频相对慢基线明显升高时视为一次起拍，输出一个短促的脉冲。
        val onset = bassTarget - slowBass
        slowBass = approach(slowBass, bassTarget, dt, SlowBaselineSeconds, SlowBaselineSeconds)
        pulse *= exp(-dt / PulseDecaySeconds).toFloat()
        if (onset > PulseOnsetThreshold) {
            val strength = ((onset - PulseOnsetThreshold) * 4f + 0.35f).coerceIn(0f, 1f)
            if (strength > pulse) pulse = strength
        }

        MusicRhythm.publish(level = smoothLevel, bass = smoothBass, pulse = pulse)
        windowCount = 0
        levelSumSquares = 0.0
        bassSumSquares = 0.0
    }

    private fun normalize(rms: Float, floorDb: Float, ceilDb: Float): Float {
        if (rms <= 1e-5f) return 0f
        val db = 20f * log10(rms)
        return ((db - floorDb) / (ceilDb - floorDb)).coerceIn(0f, 1f)
    }

    private fun approach(current: Float, target: Float, dt: Float, attack: Float, release: Float): Float {
        val timeConstant = if (target > current) attack else release
        if (dt <= 0f || timeConstant <= 0f) return current
        val factor = (1.0 - exp(-dt / timeConstant)).toFloat().coerceIn(0f, 1f)
        return current + (target - current) * factor
    }

    private companion object {
        const val LowPassCutoffHz = 140f
        const val WindowsPerSecond = 50
        const val LevelFloorDb = -45f
        const val LevelCeilDb = -6f
        const val BassFloorDb = -45f
        const val BassCeilDb = -2f
        const val LevelAttackSeconds = 0.05f
        const val LevelReleaseSeconds = 0.28f
        const val BassAttackSeconds = 0.04f
        const val BassReleaseSeconds = 0.22f
        const val SlowBaselineSeconds = 0.9f
        const val PulseOnsetThreshold = 0.08f
        const val PulseDecaySeconds = 0.18f
    }
}
