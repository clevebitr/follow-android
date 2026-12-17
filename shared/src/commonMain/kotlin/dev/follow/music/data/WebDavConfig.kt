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
    /** 上次上传或恢复成功的时刻，0 表示尚未同步。 */
    val lastSyncedAtMs: Long = 0L,
    /** 是否允许不加密的 HTTP 地址：自建局域网 NAS 常为 HTTP，默认关闭，由用户在设置页手动开启。 */
    val allowInsecureHttp: Boolean = false,
) {
    /** 只有地址填了、且明文地址已被允许才能发起请求；用户名密码允许留空（匿名 WebDAV）。 */
    val isUsable: Boolean get() = baseUrl.isNotBlank() && (allowInsecureHttp || !usesInsecureHttp)

    /** 当前地址是否是不加密的 HTTP。 */
    val usesInsecureHttp: Boolean
        get() = normalizedUrl.startsWith("http://", ignoreCase = true)

    /** 请求用的地址：去掉末尾斜杠，未写协议时补 https，避免双斜杠与缺协议导致的连接失败。 */
    val normalizedUrl: String
        get() {
            val trimmed = baseUrl.trim().trimEnd('/')
            return when {
                trimmed.isBlank() -> ""
                trimmed.contains("://") -> trimmed
                else -> "https://$trimmed"
            }
        }
}

private const val WEBDAV_FILE = "webdav.json"

object WebDavStore {
    fun load(): WebDavConfig {
        val text = LocalFiles.read(WEBDAV_FILE) ?: return WebDavConfig()
        return runCatching { FollowJson.decodeFromString<WebDavConfig>(text) }.getOrDefault(WebDavConfig())
    }

    fun save(config: WebDavConfig) {
        LocalFiles.writeAtomic(WEBDAV_FILE, FollowJson.encodeToString(WebDavConfig.serializer(), config))
    }
}
