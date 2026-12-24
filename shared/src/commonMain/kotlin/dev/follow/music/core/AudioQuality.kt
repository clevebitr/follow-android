package dev.follow.music.core

/**
 * 当前音轨的音频参数。
 *
 * 采样率、位深、码率与编码由平台播放器读取后填入；未知字段保持 0 或空串。
 * 界面据此显示采样率与音质等级，不参与播放决策。
 */
data class AudioQuality(
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val bitrateKbps: Int = 0,
    val codec: String = "",
    val channels: Int = 0,
) {
    /** 是否有任何可用信息。 */
    val hasInfo: Boolean
        get() = sampleRateHz > 0 || bitrateKbps > 0 || codec.isNotBlank()

    /** 音质等级：Hi-Res、无损、高品质、标准；信息不足时为空串。 */
    val grade: String
        get() = when {
            sampleRateHz >= 96000 || bitDepth > 16 -> "Hi-Res"
            isLossless -> "无损"
            bitrateKbps >= 256 -> "高品质"
            hasInfo -> "标准"
            else -> ""
        }

    /** 采样率文本，如 44.1 kHz、96 kHz；未知时为空串。 */
    val sampleRateLabel: String
        get() {
            if (sampleRateHz <= 0) return ""
            val tenths = (sampleRateHz + 50) / 100
            val whole = tenths / 10
            val fraction = tenths % 10
            return if (fraction == 0) "$whole kHz" else "$whole.$fraction kHz"
        }

    /** 音质摘要，如「高品质 · AAC · 320 kbps」；未知时为空串。 */
    val summary: String
        get() {
            val parts = buildList {
                grade.takeIf { it.isNotBlank() }?.let { add(it) }
                codec.takeIf { it.isNotBlank() }?.let { add(it) }
                if (bitrateKbps > 0) add("$bitrateKbps kbps")
                if (bitDepth > 0) add("$bitDepth bit")
            }
            return parts.joinToString(" · ")
        }

    private val isLossless: Boolean
        get() = codec.uppercase() in LosslessCodecs

    private companion object {
        val LosslessCodecs = setOf("FLAC", "ALAC", "APE", "WAV", "PCM", "DSD", "AIFF")
    }
}
