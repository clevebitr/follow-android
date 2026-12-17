package dev.follow.music.data

import dev.follow.music.net.FollowJson
import dev.follow.music.ui.theme.AppearanceSettings

/**
 * 外观设置的持久化。
 *
 * 与曲库分开保存：修改配色不会触发曲库保存，也不会连带重新计算统计。
 */
private const val APPEARANCE_FILE = "appearance.json"

object AppearanceStore {

    fun load(): AppearanceSettings {
        val text = LocalFiles.read(APPEARANCE_FILE) ?: return AppearanceSettings()
        return runCatching { FollowJson.decodeFromString<AppearanceSettings>(text) }
            .getOrDefault(AppearanceSettings())
    }

    fun save(settings: AppearanceSettings) {
        LocalFiles.writeAtomic(APPEARANCE_FILE, FollowJson.encodeToString(AppearanceSettings.serializer(), settings))
    }
}
