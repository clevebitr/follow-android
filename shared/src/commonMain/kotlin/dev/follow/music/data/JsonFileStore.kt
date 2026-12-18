package dev.follow.music.data

import dev.follow.music.net.FollowJson
import kotlinx.serialization.KSerializer

/**
 * 应用私有目录 JSON 文件的读写工具。
 *
 * 读取失败或旧格式无法解析时返回默认值；写入使用原子写入，避免中断时留下半个文件。
 */
internal fun <T> readJsonFile(
    name: String,
    serializer: KSerializer<T>,
    defaultValue: T,
): T {
    val text = LocalFiles.read(name) ?: return defaultValue
    return runCatching { FollowJson.decodeFromString(serializer, text) }.getOrDefault(defaultValue)
}

internal fun <T> writeJsonFile(
    name: String,
    serializer: KSerializer<T>,
    value: T,
) {
    LocalFiles.writeAtomic(name, FollowJson.encodeToString(serializer, value))
}
