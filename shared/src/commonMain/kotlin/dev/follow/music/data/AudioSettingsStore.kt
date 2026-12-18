package dev.follow.music.data

import dev.follow.music.core.AudioProcessingSettings

/**
 * 音频处理设置的持久化。
 *
 * 独立于曲库与外观设置：修改目标响度或淡入淡出时长只写入该文件。
 */
private const val AUDIO_SETTINGS_KEY = "settings.audio"

/** 旧版保存设置的文件名，首次读取时导入数据库后删除。 */
private const val AUDIO_SETTINGS_LEGACY_FILE = "audio.json"

object AudioSettingsStore {

    fun load(): AudioProcessingSettings = readDbJson(
        AUDIO_SETTINGS_KEY,
        AudioProcessingSettings.serializer(),
        AudioProcessingSettings(),
        legacyFile = AUDIO_SETTINGS_LEGACY_FILE,
    )

    fun save(settings: AudioProcessingSettings) {
        writeDbJson(AUDIO_SETTINGS_KEY, AudioProcessingSettings.serializer(), settings)
    }
}
