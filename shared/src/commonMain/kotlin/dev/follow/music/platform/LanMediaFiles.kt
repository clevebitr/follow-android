package dev.follow.music.platform

import dev.follow.music.lan.LanByteSource

/**
 * 本地音频文件（含 Android 持久化 content URI 与桌面端 file URI）的读取入口。
 *
 * DLNA 代理直接以本地音频文件回应范围请求；文件长度未知时按完整内容返回。
 */
expect object LanMediaFiles {

    /** 读取本地音频的总字节数；无法取得大小时返回 null。 */
    suspend fun length(uri: String): Long?

    /** 推断本地音频的音频 MIME 类型，用于 DLNA 的 protocolInfo 与代理响应头。 */
    suspend fun contentType(uri: String): String?

    /** 从 [start] 字节处打开本地音频流；URI 无法读取或偏移越界时返回 null。 */
    suspend fun open(uri: String, start: Long): LanByteSource?
}
