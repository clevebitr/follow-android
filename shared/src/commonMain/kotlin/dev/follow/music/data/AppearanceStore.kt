package dev.follow.music.data

import dev.follow.music.net.FollowJson
import dev.follow.music.ui.theme.AppearanceSettings

/**
 * 外观设置持久化。
 *
 * 与曲库分开存：换配色不该触发曲库保存到文件，也就不会连带重算统计。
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
