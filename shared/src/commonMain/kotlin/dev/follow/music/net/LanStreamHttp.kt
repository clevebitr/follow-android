package dev.follow.music.net

import dev.follow.music.core.AppLog
import dev.follow.music.core.BilibiliSession
import dev.follow.music.core.Track
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.lan.LanByteSource
import dev.follow.music.lan.LanMediaResponse
import io.ktor.client.HttpClient
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException

/**
 * DLNA 音频代理使用的流式 HTTP 客户端。
 *
 * 与业务客户端分开：不设置整体请求超时，避免长音频在播放途中被超时中断；
 * 仍复用同一套网络日志与桌面 Chrome UA，并单独携带音轨需要的 Referer 与 Cookie。
 */
internal val LanStreamHttp: HttpClient by lazy {
    HttpClient(httpEngine()) {
        expectSuccess = false
        install(NetworkLogPlugin)
        defaultRequest {
            header(HttpHeaders.UserAgent, FOLLOW_USER_AGENT)
        }
    }
}

/**
 * 解析在线曲目的音轨地址并以代理方式转发给 DLNA 渲染器。
 *
 * 把客户端的 Range 头原样传给上游 CDN，返回的状态码、长度与 Content-Range 也保持上游值；
 * 哔哩哔哩音轨缺少 Referer 会返回 403，因此按来源域名补上 Referer 与已登录 Cookie。
 * 已知直链过期或缺失时重新解析一次，并把新直链写入短期缓存，后续分段请求不再重复解析。
 */
internal suspend fun openRemoteLanStream(
    track: Track,
    rangeHeader: String?,
    knownAudioUrl: String? = null,
): LanMediaResponse? {
    var usedUrl = knownAudioUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
    var response: HttpResponse? = usedUrl?.let { fetchLanStream(it, track, rangeHeader) }
    if (response != null && response.status.value !in 200..299 && response.status.value != 416) {
        runCatching { response.bodyAsText() }
        response = null
    }
    if (response == null) {
        val fresh = resolveLanAudioUrl(track) ?: return null
        if (fresh == usedUrl) return null
        usedUrl = fresh
        response = fetchLanStream(fresh, track, rangeHeader)
        if (response == null || response.status.value !in 200..299 && response.status.value != 416) {
            response?.let { runCatching { it.bodyAsText() } }
            return null
        }
    }

    val status = response.status
    if (status.value == HttpStatusCode.RequestedRangeNotSatisfiable.value) {
        runCatching { response.bodyAsText() }
        return LanMediaResponse(
            status = status,
            contentType = "audio/mp4",
            contentLength = 0L,
            contentRange = response.headers[HttpHeaders.ContentRange],
            body = null,
        )
    }
    val contentType = response.headers[HttpHeaders.ContentType]
        ?.substringBefore(';')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "audio/mp4"
    val length = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
    val contentRange = response.headers[HttpHeaders.ContentRange]
    val acceptRanges = response.headers[HttpHeaders.AcceptRanges]?.contains("bytes", ignoreCase = true) != false
    val channel = response.bodyAsChannel()
    return LanMediaResponse(
        status = status,
        contentType = contentType,
        contentLength = length,
        contentRange = contentRange,
        acceptRanges = acceptRanges,
        body = object : LanByteSource {
            override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                channel.readAvailable(buffer, offset, length)

            override suspend fun close() {
                runCatching { channel.cancel(CancellationException("DLNA 代理结束")) }
            }
        },
    )
}

private suspend fun fetchLanStream(
    audioUrl: String,
    track: Track,
    rangeHeader: String?,
): HttpResponse? = runCatching {
    LanStreamHttp.get(audioUrl) {
        rangeHeader?.takeIf { it.isNotBlank() }?.let { header(HttpHeaders.Range, it) }
        if (audioUrl.contains("bilivideo") || audioUrl.contains("bilibili")) {
            header("Referer", BILIBILI_REFERER)
            val cookie = BilibiliSession.cookie
            if (cookie.isNotBlank()) header(HttpHeaders.Cookie, cookie)
        }
    }
}.onFailure {
    AppLog.warn("lan", "DLNA 拉取音轨失败：${track.title} / ${it.message}")
}.getOrNull()

private suspend fun resolveLanAudioUrl(track: Track): String? {
    val url = runCatching { BilibiliApi.resolve(track.pageUrl).playable.audioUrl }
        .onFailure { AppLog.warn("lan", "DLNA 解析音轨失败：${track.title} / ${it.message}") }
        .getOrNull()
        ?.takeIf { it.startsWith("http", ignoreCase = true) }
        ?: return null
    runCatching { AudioSourceStore.save(track.id, url) }
    return url
}
