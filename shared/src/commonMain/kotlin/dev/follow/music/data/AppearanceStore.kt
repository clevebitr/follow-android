package dev.follow.music.data

import dev.follow.music.ui.theme.AppearanceSettings

/**
 * 外观设置的持久化。
 *
 * 与曲库分开保存：修改配色不会触发曲库保存，也不会连带重新计算统计。
 */
private const val APPEARANCE_KEY = "settings.appearance"

/** 旧版保存设置的文件名，首次读取时导入数据库后删除。 */
private const val APPEARANCE_LEGACY_FILE = "appearance.json"

object AppearanceStore {

    fun load(): AppearanceSettings = readDbJson(
        APPEARANCE_KEY,
        AppearanceSettings.serializer(),
        AppearanceSettings(),
        legacyFile = APPEARANCE_LEGACY_FILE,
    )

    fun save(settings: AppearanceSettings) {
        writeDbJson(APPEARANCE_KEY, AppearanceSettings.serializer(), settings)
    }
}
