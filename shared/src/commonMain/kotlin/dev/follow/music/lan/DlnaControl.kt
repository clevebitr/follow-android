package dev.follow.music.lan

import dev.follow.music.core.AppLog
import dev.follow.music.core.Track
import dev.follow.music.net.FollowHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent

private const val AV_TRANSPORT_SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"

/**
 * 向 DLNA 渲染器投送单首曲目。
 *
 * 先发送 SetAVTransportURI 指定本机代理地址与 DIDL-Lite 元数据，再发送 Play 开始播放；
 * 失败原因转成中文说明交给界面提示，不向上抛出原始异常。
 */
suspend fun castTrackToDlna(
    renderer: DlnaRenderer,
    mediaUrl: String,
    track: Track,
    contentType: String,
): Result<Unit> = runCatching {
    val metadata = dlnaDidlMetadata(
        title = track.title,
        artist = track.displayArtist,
        mediaUrl = mediaUrl,
        contentType = contentType,
    )
    val setUriBody = soapEnvelope(
        action = "SetAVTransportURI",
        inner = buildString {
            append("<InstanceID>0</InstanceID>")
            append("<CurrentURI>${escapeXml(mediaUrl)}</CurrentURI>")
            append("<CurrentURIMetaData>${escapeXml(metadata)}</CurrentURIMetaData>")
        },
    )
    val setUri = postSoap(renderer.controlUrl, "SetAVTransportURI", setUriBody)
    if (setUri.isFailure) {
        AppLog.warn("lan", "DLNA 设置媒体地址失败：${renderer.name} / ${setUri.exceptionOrNull()?.message}")
        return setUri
    }
    val playBody = soapEnvelope(
        action = "Play",
        inner = "<InstanceID>0</InstanceID><Speed>1</Speed>",
    )
    val play = postSoap(renderer.controlUrl, "Play", playBody)
    if (play.isFailure) {
        AppLog.warn("lan", "DLNA 播放指令失败：${renderer.name} / ${play.exceptionOrNull()?.message}")
    } else {
        AppLog.info("lan", "DLNA 投送成功：${renderer.name} / ${track.title}")
    }
    play
}

private suspend fun postSoap(controlUrl: String, action: String, body: String): Result<Unit> = runCatching {
    val response = FollowHttp.post(controlUrl) {
        header("SOAPACTION", "\"$AV_TRANSPORT_SERVICE#$action\"")
        setBody(TextContent(body, ContentType.parse("text/xml; charset=utf-8")))
    }
    if (response.status.value !in 200..299) {
        runCatching { response.bodyAsText() }
        throw IllegalStateException("DLNA 设备返回 HTTP ${response.status.value}")
    }
    // SOAP 响应体只用于让连接回到空闲状态，具体失败原因由状态码概括。
    runCatching { response.bodyAsText() }
}

private fun soapEnvelope(action: String, inner: String): String =
    """<?xml version="1.0" encoding="utf-8"?>""" +
        """<s:Envelope s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/" """ +
        """xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">""" +
        """<s:Body><u:$action xmlns:u="$AV_TRANSPORT_SERVICE">$inner</u:$action></s:Body>""" +
        """</s:Envelope>"""

/** 生成 DLNA 渲染器要求的 DIDL-Lite 元数据；文本与地址都做 XML 转义。 */
internal fun dlnaDidlMetadata(
    title: String,
    artist: String,
    mediaUrl: String,
    contentType: String,
): String = buildString {
    append("""<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" """)
    append("""xmlns:dc="http://purl.org/dc/elements/1.1/" """)
    append("""xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""")
    append("""<item id="0" parentID="-1" restricted="1">""")
    append("<dc:title>${escapeXml(title)}</dc:title>")
    if (artist.isNotBlank()) append("<dc:creator>${escapeXml(artist)}</dc:creator>")
    append("<upnp:class>object.item.audioItem.musicTrack</upnp:class>")
    append("""<res protocolInfo="http-get:*:$contentType:*">${escapeXml(mediaUrl)}</res>""")
    append("</item></DIDL-Lite>")
}

/** 把各平台可能返回的音频 MIME 别名统一成 DLNA 设备常用的标准类型。 */
fun normalizeAudioContentType(raw: String?): String? {
    val base = raw?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    if (base.isEmpty()) return null
    return when (base) {
        "audio/x-m4a", "audio/m4a", "audio/mp4a-latm", "audio/x-aac" -> "audio/mp4"
        "audio/x-flac" -> "audio/flac"
        "audio/mpeg3", "audio/x-mpeg", "audio/mp3" -> "audio/mpeg"
        "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "audio/wav"
        "audio/x-ogg", "audio/vorbis" -> "audio/ogg"
        else -> base.takeIf { it.startsWith("audio/") }
    }
}

/** 根据文件名或 URI 末段扩展名推断音频 MIME；无法识别时返回 null。 */
fun audioContentTypeForFileName(name: String): String? {
    val fileName = name.substringBefore('?').substringBefore('#').substringAfterLast('/')
    if (!fileName.contains('.')) return null
    return when (fileName.substringAfterLast('.').lowercase()) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "ogg", "oga" -> "audio/ogg"
        "aac" -> "audio/aac"
        "m4a", "mp4" -> "audio/mp4"
        else -> null
    }
}

/** 按本地文件扩展名或在线音轨格式给出 DLNA 代理响应与 DIDL 使用的 MIME 类型。 */
fun dlnaContentTypeFor(track: Track): String =
    if (track.isLocal) {
        audioContentTypeForFileName(track.localAudioUri.orEmpty()) ?: "audio/mpeg"
    } else {
        "audio/mp4"
    }

internal fun escapeXml(text: String): String = buildString(text.length) {
    text.forEach { ch ->
        when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(ch)
        }
    }
}
