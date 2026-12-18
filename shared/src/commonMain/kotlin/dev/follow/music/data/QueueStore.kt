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

private const val QUEUE_KEY = "settings.queue"

/** 旧版保存设置的文件名，首次读取时导入数据库后删除。 */
private const val QUEUE_LEGACY_FILE = "queue.json"

object QueueStore {

    fun load(): QueueSettings = readDbJson(
        QUEUE_KEY,
        QueueSettings.serializer(),
        QueueSettings(),
        legacyFile = QUEUE_LEGACY_FILE,
    )

    fun save(settings: QueueSettings) {
        writeDbJson(QUEUE_KEY, QueueSettings.serializer(), settings)
    }
}
