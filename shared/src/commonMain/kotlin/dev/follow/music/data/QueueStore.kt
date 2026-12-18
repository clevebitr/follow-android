package dev.follow.music.data

import dev.follow.music.core.QueueMode
import kotlinx.serialization.Serializable

/**
 * 播放队列设置的持久化。
 *
 * 与曲库分开保存：切换队列模式只写入该文件，不触发曲库序列化与统计重算。
 */
@Serializable
data class QueueSettings(
    val mode: QueueMode = QueueMode.Normal,
)

private const val QUEUE_FILE = "queue.json"

object QueueStore {

    fun load(): QueueSettings = readJsonFile(
        QUEUE_FILE,
        QueueSettings.serializer(),
        QueueSettings(),
    )

    fun save(settings: QueueSettings) {
        writeJsonFile(QUEUE_FILE, QueueSettings.serializer(), settings)
    }
}
