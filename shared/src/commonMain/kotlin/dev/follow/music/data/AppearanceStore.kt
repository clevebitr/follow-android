package dev.follow.music.data

import dev.follow.music.ui.theme.AppearanceSettings

/**
 * 外观设置的持久化。
 *
 * 与曲库分开保存：修改配色不会触发曲库保存，也不会连带重新计算统计。
 */
private const val APPEARANCE_FILE = "appearance.json"

object AppearanceStore {

    fun load(): AppearanceSettings = readJsonFile(
        APPEARANCE_FILE,
        AppearanceSettings.serializer(),
        AppearanceSettings(),
    )

    fun save(settings: AppearanceSettings) {
        writeJsonFile(APPEARANCE_FILE, AppearanceSettings.serializer(), settings)
    }
}
