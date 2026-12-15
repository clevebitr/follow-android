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
 * 外观设置序列化：旧版本文件没有明暗字段时按跟随系统补齐，其余字段照旧读回。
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
        // 老文件也没有律动背景字段，按默认开启、标准强度补齐。
        assertEquals(true, settings.panelRhythmEnabled)
        assertEquals(0.5f, settings.panelRhythmIntensity)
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
