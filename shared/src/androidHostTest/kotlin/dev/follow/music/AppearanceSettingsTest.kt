package dev.follow.music

import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.theme.ThemeMode
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 外观设置序列化测试：缺少 `themeMode` 字段的旧数据会按跟随系统补齐，其余字段保持不变。
 */
class AppearanceSettingsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun missingThemeModeFallsBackToSystem() {
        val legacy = """{"colorSource":"Preset","preset":"Ocean","backdrop":"Fluid"}"""
        val settings = json.decodeFromString<AppearanceSettings>(legacy)
        assertEquals(ThemeMode.System, settings.themeMode)
        assertEquals(ColorSource.Preset, settings.colorSource)
        assertEquals(PresetPalette.Ocean, settings.preset)
        assertEquals(BackdropStyle.Fluid, settings.backdrop)
        // 旧数据同样缺少律动背景字段时，按默认开启和标准强度补齐，光晕律动默认关闭。
        assertEquals(true, settings.panelRhythmEnabled)
        assertEquals(0.5f, settings.panelRhythmIntensity)
        assertEquals(false, settings.backdropRhythmEnabled)
        assertEquals(true, settings.rhythmAnalysisEnabled)
    }

    @Test
    fun themeModeRoundTrips() {
        val settings = AppearanceSettings(
            themeMode = ThemeMode.Light,
            panelRhythmEnabled = false,
            panelRhythmIntensity = 0.9f,
        )
        val text = json.encodeToString(AppearanceSettings.serializer(), settings)
        assertEquals(settings, json.decodeFromString<AppearanceSettings>(text))
        assertEquals(1f, settings.copy(panelRhythmIntensity = 4f).panelRhythmStrength)
    }
}
