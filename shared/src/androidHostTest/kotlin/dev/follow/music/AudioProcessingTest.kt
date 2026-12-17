package dev.follow.music

import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.LoudnessMath
import dev.follow.music.core.LoudnessRecord
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 响度均衡与交叉淡化的纯计算测试：增益上下限、峰值保护、静音门限与等功率曲线。 */
class AudioProcessingTest {

    @Test
    fun targetRmsMatchesLufsMapping() {
        assertEquals(0.1f, LoudnessMath.targetRms(-20f), 1e-6f)
        assertEquals(1f, LoudnessMath.targetRms(0f), 1e-6f)
    }

    @Test
    fun normalizationGainIsClampedAndPeakSafe() {
        // 输入音量很低时，增益上限为 MaxGain，不会无限放大。
        val quiet = LoudnessMath.normalizationGain(0.003f, 0.004f, -16f)
        assertEquals(LoudnessMath.MaxGain, quiet)

        // 输入音量很高时，衰减上限为 MinGain。
        val loud = LoudnessMath.normalizationGain(0.8f, 0.9f, -16f)
        assertEquals(LoudnessMath.MinGain, loud)

        // 峰值接近满幅时，即使目标响度更高，增益也不能超过峰值上限。
        val peakLimited = LoudnessMath.normalizationGain(0.2f, 0.79f, -12f)
        assertTrue(peakLimited!! <= LoudnessMath.PeakCeiling / 0.79f + 1e-4f)
    }

    @Test
    fun silenceGateReturnsNull() {
        assertNull(LoudnessMath.normalizationGain(0.0005f, 0.001f, -16f))
        assertEquals(1f, LoudnessMath.gainForRecord(LoudnessRecord(-70f, 0.001f, 60_000), -16f))
    }

    @Test
    fun recordGainRoundTripsThroughDb() {
        val rms = 0.12589f
        val db = LoudnessMath.linearToRmsDb(rms)
        assertEquals(rms, LoudnessMath.rmsDbToLinear(db), 1e-5f)
        val record = LoudnessRecord(db, peak = 0.8f, analyzedMs = 120_000)
        val gain = LoudnessMath.gainForRecord(record, -18f)
        assertTrue(gain in LoudnessMath.MinGain..LoudnessMath.MaxGain)
    }

    @Test
    fun crossfadeCurveIsEqualPower() {
        val (outStart, inStart) = LoudnessMath.crossfadeGains(0f)
        assertEquals(1f, outStart, 1e-5f)
        assertEquals(0f, inStart, 1e-5f)
        val (outMid, inMid) = LoudnessMath.crossfadeGains(0.5f)
        assertEquals(1f, outMid * outMid + inMid * inMid, 1e-4f)
        val (outEnd, inEnd) = LoudnessMath.crossfadeGains(1f)
        assertTrue(abs(outEnd) < 1e-5f)
        assertEquals(1f, inEnd, 1e-5f)
    }

    @Test
    fun settingsDefaultsAndClampSerialize() {
        val defaults = AudioProcessingSettings()
        assertEquals(false, defaults.normalizeEnabled)
        assertEquals(-16f, defaults.targetLoudness)
        assertEquals(4_000L, defaults.crossfadeMs)

        val json = Json { ignoreUnknownKeys = true }
        val clamped = AudioProcessingSettings(targetLoudnessLufs = -40f, crossfadeSeconds = 99f)
        assertEquals(-20f, clamped.targetLoudness)
        assertEquals(12_000L, clamped.crossfadeMs)

        val text = json.encodeToString(AudioProcessingSettings.serializer(), defaults)
        assertEquals(defaults, json.decodeFromString(AudioProcessingSettings.serializer(), text))
    }
}
