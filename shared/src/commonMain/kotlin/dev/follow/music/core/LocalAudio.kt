package dev.follow.music.core

/**
 * 本地音频曲目 id：由持久化 URI 推出稳定的 FNV-1a 64 位哈希。
 *
 * 同一文件重复导入得到同一个 id，可据此跳过已存在的曲目；
 * 不同 URI 碰撞概率极低，也不依赖重启后可能变化的顺序号。
 */
fun localTrackId(uri: String): String {
    var hash = 0xCBF29CE484222325uL
    for (byte in uri.encodeToByteArray()) {
        hash = hash xor byte.toUByte().toULong()
        hash *= 0x100000001b3uL
    }
    return "local-${hash.toString(16)}"
}
