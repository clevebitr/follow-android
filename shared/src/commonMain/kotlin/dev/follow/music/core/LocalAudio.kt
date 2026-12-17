package dev.follow.music.core

/**
 * 由本地音频的持久化 URI 计算稳定的曲目 id，使用 FNV-1a 64 位哈希。
 *
 * 同一文件重复导入会得到相同 id，可用于跳过已存在曲目；
 * 不同 URI 的碰撞概率很低，也不依赖重启后可能变化的顺序号。
 */
fun localTrackId(uri: String): String {
    var hash = 0xCBF29CE484222325uL
    for (byte in uri.encodeToByteArray()) {
        hash = hash xor byte.toUByte().toULong()
        hash *= 0x100000001b3uL
    }
    return "local-${hash.toString(16)}"
}
