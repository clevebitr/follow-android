package dev.follow.music.data

import kotlinx.serialization.Serializable

/** 运行日志设置；默认关闭，需要在设置页手动开启后才记录。 */
@Serializable
data class LogSettings(
    val enabled: Boolean = false,
)

private const val LOG_SETTINGS_KEY = "settings.logging"

/** 运行日志开关的持久化。 */
object LogSettingsStore {

    fun load(defaultEnabled: Boolean = false): LogSettings = readDbJson(
        LOG_SETTINGS_KEY,
        LogSettings.serializer(),
        LogSettings(enabled = defaultEnabled),
    )

    fun save(settings: LogSettings) {
        writeDbJson(LOG_SETTINGS_KEY, LogSettings.serializer(), settings)
    }
}
