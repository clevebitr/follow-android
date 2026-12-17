package dev.follow.music.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * 音频处理设置：响度均衡与歌曲交叉淡化。
 *
 * 两项默认关闭，避免升级后突兀改变听感；独立存到 audio.json，
 * 与外观、曲库分开，调音频参数不会连带触发曲库保存到文件。
 */
@Serializable
data class AudioProcessingSettings(
    val normalizeEnabled: Boolean = false,
    /** 目标响度（近似 LUFS）：越小越安静，越大越响。 */
    val targetLoudnessLufs: Float = DefaultTargetLoudness,
    val crossfadeEnabled: Boolean = false,
    /** 交叉淡化时长（秒），0 表示不淡。 */
    val crossfadeSeconds: Float = DefaultCrossfadeSeconds,
) {
    /** 目标响度夹到允许区间后的值。 */
    val targetLoudness: Float
        get() = targetLoudnessLufs.coerceIn(MinTargetLoudness, MaxTargetLoudness)

    /** 交叉淡化时长（毫秒），夹到 0 到上限之间。 */
    val crossfadeMs: Long
        get() = (crossfadeSeconds.coerceIn(0f, MaxCrossfadeSeconds) * 1000f).toLong()

    companion object {
        const val MinTargetLoudness = -20f
        const val MaxTargetLoudness = -12f
        const val DefaultTargetLoudness = -16f
        const val MaxCrossfadeSeconds = 12f
        const val DefaultCrossfadeSeconds = 4f
    }
}

/**
 * 一首歌的响度测定结果。
 *
 * [rmsDb] 是未加权的整体 RMS 电平（dBFS），[peak] 是线性峰值。
 * 用近似值换取不做整首预下载分析，配合峰值上限就能算出稳定的静态增益。
 */
@Serializable
data class LoudnessRecord(
    val rmsDb: Float,
    val peak: Float,
    val analyzedMs: Long,
)

/**
 * 响度均衡与交叉淡化的纯计算。
 *
 * 与 Media3 播放器解耦，便于在 JVM 单测锁定增益上限、静音门限与等功率曲线。
 */
object LoudnessMath {
    /** 低于此 RMS 视为静音或间奏，不据此调增益。 */
    const val SilenceGateRms = 0.00177828f

    /** 输出峰值上限（约 -2 dBFS），给不透传的编码留余量。 */
    const val PeakCeiling = 0.7943282f

    /** 最大衰减约 -12 dB。 */
    const val MinGain = 0.25118864f

    /** 最大提升约 +6 dB。 */
    const val MaxGain = 1.9952623f

    fun targetRms(lufs: Float): Float = 10f.pow(lufs / 20f)

    fun rmsDbToLinear(db: Float): Float = 10f.pow(db / 20f)

    fun linearToRmsDb(rms: Float): Float = 20f * log10(rms.coerceAtLeast(1e-6f))

    /**
     * 按当前测得的 RMS 与峰值算出目标增益。
     *
     * 先按目标响度算电平增益，再用峰值上限限制，最后夹在最大衰减与最大提升之间。
     * RMS 落在静音门限以下时返回 null，调用方应保持现有增益而不是突然拉高。
     */
    fun normalizationGain(rms: Float, peak: Float, targetLufs: Float): Float? {
        if (rms <= SilenceGateRms) return null
        val levelGain = targetRms(targetLufs) / rms
        val peakGain = if (peak > 0f) PeakCeiling / peak else MaxGain
        return minOf(levelGain, peakGain).coerceIn(MinGain, MaxGain)
    }

    /** 缓存记录对应的静态增益；记录异常时回落到 1。 */
    fun gainForRecord(record: LoudnessRecord, targetLufs: Float): Float {
        val rms = rmsDbToLinear(record.rmsDb)
        return normalizationGain(rms, record.peak, targetLufs) ?: 1f
    }

    /** 由累计平方和与样本数得到的整体 RMS。 */
    fun integratedRms(sumSquares: Double, sampleCount: Long): Float {
        if (sampleCount <= 0L) return 0f
        return kotlin.math.sqrt(sumSquares / sampleCount).toFloat()
    }

    /**
     * 等功率交叉淡化曲线。
     *
     * [progress] 从 0 到 1 时，返回「旧曲音量」与「新曲音量」；
     * 用余弦/正弦而不是线性，中段两首叠加的功率不会塌下去。
     */
    fun crossfadeGains(progress: Float): Pair<Float, Float> {
        val t = progress.coerceIn(0f, 1f)
        val angle = t * (PI.toFloat() / 2f)
        return cos(angle) to sin(angle)
    }
}
