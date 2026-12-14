package dev.follow.music.data

import dev.follow.music.net.FollowJson
import kotlinx.serialization.Serializable

/**
 * WebDAV 连接配置。
 *
 * 密码以明文存在应用私有目录：目录只有本应用可读，不额外引入加密库；
 * 若设备已 root 或存在同签名的调试包，凭据可能被读到，这一点在设置页与文档里都写明。
 */
@Serializable
data class WebDavConfig(
    val baseUrl: String = "",
    val userName: String = "",
    val password: String = "",
    /** 上次同步成功的时刻，0 表示从未同步。 */
    val lastSyncedAtMs: Long = 0L,
) {
    /** 只有地址填了才能发起请求；用户名密码允许留空（匿名 WebDAV）。 */
    val isUsable: Boolean get() = baseUrl.isNotBlank()

    /** 展示用的地址：去掉末尾斜杠，避免与追加的路径拼出双斜杠。 */
    val normalizedUrl: String get() = baseUrl.trim().trimEnd('/')
}

private const val WEBDAV_FILE = "webdav.json"

object WebDavStore {
    fun load(): WebDavConfig {
        val text = LocalFiles.read(WEBDAV_FILE) ?: return WebDavConfig()
        return runCatching { FollowJson.decodeFromString<WebDavConfig>(text) }.getOrDefault(WebDavConfig())
    }

    fun save(config: WebDavConfig) {
        LocalFiles.write(WEBDAV_FILE, FollowJson.encodeToString(WebDavConfig.serializer(), config))
    }
}
