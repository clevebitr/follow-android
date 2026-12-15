package dev.follow.music.lyrics

/**
 * zlib 解压，供 QRC 解密后的压缩明文还原成 XML。
 *
 * 平台实现失败或数据不是合法 zlib 流时返回 null，调用方按「没有逐字歌词」处理。
 */
internal expect fun inflateZlibOrNull(bytes: ByteArray): ByteArray?
