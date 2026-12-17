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
 * 两项默认关闭，避免升级后改变默认听感；设置独立保存到 audio.json，
 * 与外观、曲库分开，修改音频参数不会触发曲库写入文件。
 */
@Serializable
data class AudioProcessingSettings(
    val normalizeEnabled: Boolean = false,
    /** 目标响度，单位为近似 LUFS。 */
    val targetLoudnessLufs: Float = DefaultTargetLoudness,
    val crossfadeEnabled: Boolean = false,
    /** 交叉淡化时长（秒），0 表示不启用淡化。 */
    val crossfadeSeconds: Float = DefaultCrossfadeSeconds,
) {
    /** 目标响度限制在允许区间内的值。 */
    val targetLoudness: Float
        get() = targetLoudnessLufs.coerceIn(MinTargetLoudness, MaxTargetLoudness)

    /** 交叉淡化时长（毫秒），限制在 0 到上限之间。 */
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
 * 使用近似值，避免预先下载整首歌进行分析；配合峰值上限可算出稳定的静态增益。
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
 * 与 Media3 播放器解耦，便于在 JVM 单元测试中验证增益上限、静音门限与等功率曲线。
 */
object LoudnessMath {
    /** 低于此 RMS 视为静音或间奏，不据此调整增益。 */
    const val SilenceGateRms = 0.00177828f

    /** 输出峰值上限（约 -2 dBFS），为编码留出余量。 */
    const val PeakCeiling = 0.7943282f

    /** 最大衰减约 -12 dB。 */
    const val MinGain = 0.25118864f

    /** 最大提升约 +6 dB。 */
    const val MaxGain = 1.9952623f

    fun targetRms(lufs: Float): Float = 10f.pow(lufs / 20f)

    fun rmsDbToLinear(db: Float): Float = 10f.pow(db / 20f)

    fun linearToRmsDb(rms: Float): Float = 20f * log10(rms.coerceAtLeast(1e-6f))

    /**
     * 根据当前测得的 RMS 与峰值计算目标增益。
     *
     * 先按目标响度计算电平增益，再用峰值上限限制，最后限制在 [MinGain] 与 [MaxGain] 之间。
     * RMS 不高于静音门限时返回 null，调用方应保持现有增益。
     */
    fun normalizationGain(rms: Float, peak: Float, targetLufs: Float): Float? {
        if (rms <= SilenceGateRms) return null
        val levelGain = targetRms(targetLufs) / rms
        val peakGain = if (peak > 0f) PeakCeiling / peak else MaxGain
        return minOf(levelGain, peakGain).coerceIn(MinGain, MaxGain)
    }

    /** 根据缓存记录计算静态增益；无法计算时返回 1。 */
    fun gainForRecord(record: LoudnessRecord, targetLufs: Float): Float {
        val rms = rmsDbToLinear(record.rmsDb)
        return normalizationGain(rms, record.peak, targetLufs) ?: 1f
    }

    /** 根据累计平方和与样本数计算整体 RMS。 */
    fun integratedRms(sumSquares: Double, sampleCount: Long): Float {
        if (sampleCount <= 0L) return 0f
        return kotlin.math.sqrt(sumSquares / sampleCount).toFloat()
    }

    /**
     * 等功率交叉淡化曲线。
     *
     * [progress] 从 0 到 1 时，返回旧曲与新曲的音量系数。
     * 使用余弦与正弦而非线性曲线，使中段两首歌叠加时的总功率保持稳定。
     */
    fun crossfadeGains(progress: Float): Pair<Float, Float> {
        val t = progress.coerceIn(0f, 1f)
        val angle = t * (PI.toFloat() / 2f)
        return cos(angle) to sin(angle)
    }
}
