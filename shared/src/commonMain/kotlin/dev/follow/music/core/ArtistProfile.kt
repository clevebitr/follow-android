package dev.follow.music.core

/**
 * 歌手资料：头像、简介与作品数量。
 *
 * 数据来自网易云的歌手接口，按歌手名现查现用，不落盘：
 * 简介是长文本，缓存下来只为一屏展示，没必要占同步载荷与磁盘。
 */
data class ArtistProfile(
    val name: String,
    val avatarUrl: String? = null,
    val brief: String = "",
    val alias: String = "",
    val albumCount: Int = 0,
    val musicCount: Int = 0,
) {
    val hasBrief: Boolean get() = brief.isNotBlank()
}

// 网易云图片是 http，Android 拦明文请求
// agents see: .agents/memories/codes/net-ArtistProfiles.md#图片地址必须是 https
/**
 * 把图片地址升级到 https。
 *
 * 网易云返回的封面与头像是 `http://` 开头，而 Android 默认拦截明文请求，
 * 图片会静默失败退成占位色块；同一域名都支持 https，统一升级即可。
 */
fun secureImageUrl(url: String?): String? = when {
    url.isNullOrBlank() -> null
    url.startsWith("http://") -> "https://" + url.removePrefix("http://")
    else -> url
}
