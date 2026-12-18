package dev.follow.music.data

import dev.follow.music.core.LoudnessRecord
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * 逐曲响度缓存。
 *
 * 按曲目 id 保存每首歌测量得到的响度记录，播放时据此计算静态增益；
 * 删除某个曲目只移除对应 id，不影响其他曲目的记录。
 */
private const val LOUDNESS_FILE = "loudness.json"

private val LoudnessMapSerializer = MapSerializer(String.serializer(), LoudnessRecord.serializer())

object LoudnessStore {

    fun load(): Map<String, LoudnessRecord> =
        readJsonFile(LOUDNESS_FILE, LoudnessMapSerializer, emptyMap())

    fun save(records: Map<String, LoudnessRecord>) {
        writeJsonFile(LOUDNESS_FILE, LoudnessMapSerializer, records)
    }
}
