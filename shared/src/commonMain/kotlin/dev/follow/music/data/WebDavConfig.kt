package dev.follow.music.data

import dev.follow.music.net.FollowJson
import kotlinx.serialization.Serializable

/**
 * WebDAV 连接配置。
 *
 * 密码以明文保存在应用私有目录，未额外引入加密库；目录仅本应用可读，
 * 设备已 root 或存在同签名调试包时，凭据可能被读取。
 */
@Serializable
data class WebDavConfig(
    val baseUrl: String = "",
    val userName: String = "",
    val password: String = "",
    /** 上次上传或恢复成功的时间，0 表示尚未同步。 */
    val lastSyncedAtMs: Long = 0L,
    /** 是否允许不加密的 HTTP 地址；自建局域网 NAS 常用 HTTP，此项默认关闭，需在设置页手动开启。 */
    val allowInsecureHttp: Boolean = false,
) {
    /** 地址非空且明文地址已获允许时才可发起请求；用户名和密码可以为空。 */
    val isUsable: Boolean get() = baseUrl.isNotBlank() && (allowInsecureHttp || !usesInsecureHttp)

    /** 当前地址是否为不加密的 HTTP。 */
    val usesInsecureHttp: Boolean
        get() = normalizedUrl.startsWith("http://", ignoreCase = true)

    /** 请求使用的地址：去掉末尾斜杠，缺少协议时补 https，避免出现双斜杠或因缺少协议而连接失败。 */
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
