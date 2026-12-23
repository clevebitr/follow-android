package dev.follow.music.lan

import io.ktor.http.HttpStatusCode

/** 局域网媒体流的字节来源，提供挂起读取以兼容阻塞式文件流与 Ktor 响应通道。 */
interface LanByteSource {
    /** 读取最多 [length] 字节；返回负数表示结束。 */
    suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int

    suspend fun close()
}

/** DLNA 媒体代理返回给 Ktor 响应层的状态、响应头与可读流。 */
class LanMediaResponse(
    val status: HttpStatusCode,
    val contentType: String,
    val contentLength: Long? = null,
    val contentRange: String? = null,
    val acceptRanges: Boolean = true,
    val body: LanByteSource? = null,
)

/** 单段 HTTP Range 的解析结果。 */
sealed interface ByteRangeResult {
    /** 没有 Range 或格式无法识别，按完整内容返回 200。 */
    data object Full : ByteRangeResult

    /** 请求范围有效；[endInclusive] 为空表示从 [start] 到内容末尾。 */
    data class Partial(val start: Long, val endInclusive: Long?) : ByteRangeResult

    /** 请求范围超出内容长度，返回 416。 */
    data object Unsatisfiable : ByteRangeResult
}

/**
 * 解析单个 `Range: bytes=...` 请求头。
 *
 * 只支持单段范围：多段范围、非 bytes 单位或语法不合法时按完整内容处理。
 * 提供 [totalLength] 时计算开区间与后缀范围，并裁剪超出末尾的区间。
 */
fun parseByteRange(header: String?, totalLength: Long?): ByteRangeResult {
    val raw = header?.trim().orEmpty()
    if (raw.isEmpty()) return ByteRangeResult.Full
    if (!raw.startsWith("bytes=", ignoreCase = true)) return ByteRangeResult.Full
    val spec = raw.substringAfter('=').trim()
    if (spec.isEmpty() || spec.contains(',')) return ByteRangeResult.Full
    val dash = spec.indexOf('-')
    if (dash < 0) return ByteRangeResult.Full
    val startText = spec.substring(0, dash).trim()
    val endText = spec.substring(dash + 1).trim()

    if (startText.isEmpty()) {
        val suffix = endText.toLongOrNull() ?: return ByteRangeResult.Full
        if (suffix <= 0L) return ByteRangeResult.Unsatisfiable
        val total = totalLength ?: return ByteRangeResult.Full
        if (total <= 0L) return ByteRangeResult.Unsatisfiable
        val start = (total - suffix).coerceAtLeast(0L)
        return ByteRangeResult.Partial(start, total - 1L)
    }

    val start = startText.toLongOrNull() ?: return ByteRangeResult.Full
    if (start < 0L) return ByteRangeResult.Full
    if (totalLength != null && start >= totalLength) return ByteRangeResult.Unsatisfiable

    if (endText.isEmpty()) {
        return ByteRangeResult.Partial(start, totalLength?.let { (it - 1L).coerceAtLeast(0L) })
    }
    val end = endText.toLongOrNull() ?: return ByteRangeResult.Full
    if (end < start) return ByteRangeResult.Unsatisfiable
    val clamped = totalLength?.let { end.coerceAtMost(it - 1L) } ?: end
    if (clamped < start) return ByteRangeResult.Unsatisfiable
    return ByteRangeResult.Partial(start, clamped)
}
