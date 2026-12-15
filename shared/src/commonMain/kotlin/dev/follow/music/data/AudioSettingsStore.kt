package dev.follow.music.data

import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.net.FollowJson

/**
 * 音频处理设置持久化。
 *
 * 独立于曲库与外观：调目标响度或淡入淡出时长只写这一个文件。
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
