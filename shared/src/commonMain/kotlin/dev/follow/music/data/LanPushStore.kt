package dev.follow.music.data

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** 局域网推送设置：是否允许接收推送，以及用于 mDNS 实例名与去重的本机标识。 */
@Serializable
data class LanPushSettings(
    val receiveEnabled: Boolean = false,
    val deviceId: String = "",
)

private const val LAN_PUSH_SETTINGS_KEY = "settings.lanPush"

/** 局域网推送开关与本机标识的持久化。 */
object LanPushStore {

    /** 读取设置；首次读取时生成随机设备标识并立即保存。 */
    fun load(): LanPushSettings {
        val loaded = readDbJson(
            LAN_PUSH_SETTINGS_KEY,
            LanPushSettings.serializer(),
            LanPushSettings(),
        )
        if (loaded.deviceId.isNotBlank()) return loaded
        val created = loaded.copy(deviceId = newDeviceId())
        save(created)
        return created
    }

    fun save(settings: LanPushSettings) {
        writeDbJson(LAN_PUSH_SETTINGS_KEY, LanPushSettings.serializer(), settings)
    }

    private fun newDeviceId(): String = buildString(16) {
        repeat(2) { append(Random.nextLong().toULong().toString(16).padStart(16, '0')) }
    }
}
