package dev.follow.music.core

import kotlin.time.Clock

/** 图片缓存的有效期：每七天更换一次缓存键，旧图由图片库按容量淘汰。 */
const val IMAGE_CACHE_TTL_MS: Long = 7L * 24 * 60 * 60 * 1000

/** 列表缩略图的请求边长，单位为像素。 */
const val ImageThumbSmall: Int = 160

/** 卡片、头像等中等尺寸图片的请求边长，单位为像素。 */
const val ImageThumbMedium: Int = 400

/** 模糊背景等大面积低分辨率图片的请求边长，单位为像素。 */
const val ImageThumbLarge: Int = 640

// 图片使用缩略图与七天版本号，不请求原图
// agents see: .agents/memories/codes/core-ImageUrls.md#缩略图与七天缓存
/**
 * 生成实际请求的图片地址。
 *
 * 将 `http` 地址改为 `https`；对支持缩放的图床（网易云）按需附加 `param=WxH` 获取缩略图，
 * 未传有效 `sizePx` 时返回原图；末尾附加按七天分桶的 `ttl` 参数，过期后生成新键重新下载。
 */
fun imageUrlFor(
    url: String?,
    sizePx: Int? = null,
    nowMs: Long = Clock.System.now().toEpochMilliseconds(),
): String? {
    val secured = secureImageUrl(url) ?: return null
    // 非网络地址（如本地 content://）不能附加查询参数，直接返回原地址。
    if (!secured.startsWith("http://") && !secured.startsWith("https://")) return secured
    val separator = if ('?' in secured) '&' else '?'
    val params = buildList {
        if (sizePx != null && sizePx > 0 && isResizableImageHost(secured) && !secured.contains("param=")) {
            add("param=${sizePx}y$sizePx")
        }
        add("ttl=${nowMs / IMAGE_CACHE_TTL_MS}")
    }
    return secured + separator + params.joinToString("&")
}

/** 当前只有网易云的图片服务稳定支持 `param` 缩放，其他图床不附加该参数。 */
private fun isResizableImageHost(url: String): Boolean = url.contains("music.126.net")
