package dev.follow.music.core

import kotlinx.serialization.Serializable

/**
 * 歌手资料：头像、简介与作品数量。
 *
 * 数据来自网易云歌手接口，头像缺失时改用 QQ 音乐；按需查询并缓存于内存与磁盘，
 * 属于远端目录，不同步到 WebDAV，清理入口并入媒体缓存。
 */
@Serializable
data class ArtistProfile(
    val name: String,
    val artistId: Long? = null,
    val avatarUrl: String? = null,
    val brief: String = "",
    val alias: String = "",
    val albumCount: Int = 0,
    val musicCount: Int = 0,
) {
    val hasBrief: Boolean get() = brief.isNotBlank()
}

// 网易云图片须升级为 https
// agents see: .agents/memories/codes/net-ArtistProfiles.md#图片地址必须是 https
/**
 * 把图片地址升级为 https。
 *
 * 网易云返回的封面与头像使用 `http://`，Android 默认拦截明文请求，图片会加载失败并显示占位色块；
 * 同一域名支持 https，统一升级即可。
 */
fun secureImageUrl(url: String?): String? = when {
    url.isNullOrBlank() -> null
    url.startsWith("http://") -> "https://" + url.removePrefix("http://")
    else -> url
}
