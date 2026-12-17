package dev.follow.music.lyrics

/**
 * 对 QRC 解密后的压缩明文做 zlib 解压，还原为 XML。
 *
 * 平台实现失败或数据不是有效的 zlib 流时返回 null，调用方按没有逐字歌词处理。
 */
internal expect fun inflateZlibOrNull(bytes: ByteArray): ByteArray?
