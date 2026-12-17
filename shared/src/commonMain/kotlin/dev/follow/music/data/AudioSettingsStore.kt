package dev.follow.music.data

import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.net.FollowJson

/**
 * 音频处理设置的持久化。
 *
 * 独立于曲库与外观设置：修改目标响度或淡入淡出时长只写入该文件。
 */
private const val AUDIO_SETTINGS_FILE = "audio.json"

object AudioSettingsStore {

    fun load(): AudioProcessingSettings {
        val text = LocalFiles.read(AUDIO_SETTINGS_FILE) ?: return AudioProcessingSettings()
        return runCatching { FollowJson.decodeFromString<AudioProcessingSettings>(text) }
            .getOrDefault(AudioProcessingSettings())
    }

    fun save(settings: AudioProcessingSettings) {
        LocalFiles.writeAtomic(
            AUDIO_SETTINGS_FILE,
            FollowJson.encodeToString(AudioProcessingSettings.serializer(), settings),
        )
    }
}
