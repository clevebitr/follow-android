package dev.follow.music.data

import dev.follow.music.core.AudioProcessingSettings

/**
 * 音频处理设置的持久化。
 *
 * 独立于曲库与外观设置：修改目标响度或淡入淡出时长只写入该文件。
 */
private const val AUDIO_SETTINGS_FILE = "audio.json"

object AudioSettingsStore {

    fun load(): AudioProcessingSettings = readJsonFile(
        AUDIO_SETTINGS_FILE,
        AudioProcessingSettings.serializer(),
        AudioProcessingSettings(),
    )

    fun save(settings: AudioProcessingSettings) {
        writeJsonFile(AUDIO_SETTINGS_FILE, AudioProcessingSettings.serializer(), settings)
    }
}
