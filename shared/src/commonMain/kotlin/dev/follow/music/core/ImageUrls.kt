package dev.follow.music.core

import kotlin.time.Clock

/** 封面与头像的缓存有效期：七天换一次缓存键，旧图交给图片库按容量淘汰。 */
const val IMAGE_CACHE_TTL_MS: Long = 7L * 24 * 60 * 60 * 1000

/** 列表缩略图的请求边长（像素）。 */
const val ImageThumbSmall: Int = 160

/** 卡片、头像等中等尺寸图的请求边长（像素）。 */
const val ImageThumbMedium: Int = 400

/** 模糊背景这类大面积低清图的请求边长（像素）。 */
const val ImageThumbLarge: Int = 640

// 图片走缩略图加七天版本号，不直接请求原图
// agents see: .agents/memories/codes/core-ImageUrls.md#缩略图与七天缓存
/**
 * 生成实际请求的图片地址。
 *
 * 三件事：把 `http` 升到 `https`；对支持缩放的图床（网易云）按需附加 `param=WxH`
 * 取缩略图，只有查看大图时才传空取原图；末尾加上按七天分桶的版本号，
 * 过期后自然换键重新下载。省流量也省图片缓存目录，同时满足七天缓存期。
 */
fun imageUrlFor(
    url: String?,
    sizePx: Int? = null,
    nowMs: Long = Clock.System.now().toEpochMilliseconds(),
): String? {
    val secured = secureImageUrl(url) ?: return null
    // 非网络地址（如本地 content://）不能拼查询参数，原样返回。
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

/** 目前只有网易云的图片服务稳定支持 `param` 缩放，其它图床只加缓存版本。 */
private fun isResizableImageHost(url: String): Boolean = url.contains("music.126.net")
