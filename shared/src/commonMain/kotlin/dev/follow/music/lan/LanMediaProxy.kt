package dev.follow.music.lan

import dev.follow.music.platform.LanMediaFiles
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/** DLNA 媒体代理令牌与曲目 id 的对应表；令牌只在本次运行期间有效。 */
class DlnaMediaRegistry {
    private val mutex = Mutex()
    private val tokens = mutableMapOf<String, String>()

    suspend fun register(trackId: String): String {
        val token = buildString(32) {
            repeat(2) { append(Random.nextLong().toULong().toString(16).padStart(16, '0')) }
        }
        mutex.withLock { tokens[token] = trackId }
        return token
    }

    suspend fun lookup(token: String): String? = mutex.withLock { tokens[token] }

    suspend fun clear() {
        mutex.withLock { tokens.clear() }
    }
}

/**
 * 用本地音频文件回应 DLNA 代理请求。
 *
 * 文件长度已知时按单段 Range 返回 206 与 Content-Range，越界范围返回 416；
 * 长度未知（部分 Android content URI）时退回完整内容 200，避免错误声明范围。
 */
internal suspend fun openLocalMediaResponse(
    uri: String,
    contentType: String,
    rangeHeader: String?,
): LanMediaResponse? {
    val totalLength = LanMediaFiles.length(uri)
    val range = if (totalLength != null) {
        parseByteRange(rangeHeader, totalLength)
    } else {
        ByteRangeResult.Full
    }
    return when (range) {
        ByteRangeResult.Unsatisfiable -> {
            LanMediaResponse(
                status = HttpStatusCode.RequestedRangeNotSatisfiable,
                contentType = contentType,
                contentLength = 0L,
                contentRange = "bytes */$totalLength",
                body = null,
            )
        }

        ByteRangeResult.Full -> {
            val source = LanMediaFiles.open(uri, 0L) ?: return null
            LanMediaResponse(
                status = HttpStatusCode.OK,
                contentType = contentType,
                contentLength = totalLength,
                body = source,
            )
        }

        is ByteRangeResult.Partial -> {
            val end = range.endInclusive ?: totalLength?.let { (it - 1L).coerceAtLeast(0L) } ?: return null
            val start = range.start
            val source = LanMediaFiles.open(uri, start) ?: return null
            val length = totalLength?.let { (end - start + 1L).coerceAtLeast(0L) }
            val contentRange = totalLength?.let { "bytes $start-$end/$it" }
            LanMediaResponse(
                status = HttpStatusCode.PartialContent,
                contentType = contentType,
                contentLength = length,
                contentRange = contentRange,
                body = source,
            )
        }
    }
}
