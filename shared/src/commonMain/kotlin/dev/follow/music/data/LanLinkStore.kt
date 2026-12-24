package dev.follow.music.data

import kotlinx.serialization.Serializable

/** 已配对设备：保存共享密钥与最后一次可用地址，地址缺失时可回落到手动发起的连接记录。 */
@Serializable
data class LanLinkPairedDevice(
    val id: String,
    val name: String,
    val platform: String = "",
    val key: String,
    val lastAddress: String = "",
    val lastPort: Int = 0,
    val pairedAtMs: Long = 0L,
)

/** 局域网互联设置：开关与已配对设备列表。 */
@Serializable
data class LanLinkSettings(
    val enabled: Boolean = false,
    val paired: List<LanLinkPairedDevice> = emptyList(),
)

private const val LAN_LINK_SETTINGS_KEY = "settings.lanLink"

/**
 * 局域网互联设置与已配对设备的持久化。
 *
 * 互联密钥与设备标识一起存放在数据库 `kv` 表中；与局域网推送开关分开关联，
 * 关闭互联不会清除已配对设备，重新开启后仍可继续使用。
 */
object LanLinkStore {

    fun load(): LanLinkSettings = readDbJson(
        LAN_LINK_SETTINGS_KEY,
        LanLinkSettings.serializer(),
        LanLinkSettings(),
    )

    fun save(settings: LanLinkSettings) {
        writeDbJson(LAN_LINK_SETTINGS_KEY, LanLinkSettings.serializer(), settings)
    }
}
