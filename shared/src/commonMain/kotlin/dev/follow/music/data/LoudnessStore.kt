package dev.follow.music.data

import dev.follow.music.core.LoudnessRecord
import dev.follow.music.net.FollowJson
import kotlinx.serialization.encodeToString

/**
 * 逐曲响度缓存。
 *
 * 按曲目 id 保存每首歌测量得到的响度记录，播放时据此计算静态增益；
 * 删除某个曲目只移除对应 id，不影响其他曲目的记录。
 */
private const val LOUDNESS_FILE = "loudness.json"

object LoudnessStore {

    fun load(): Map<String, LoudnessRecord> {
        val text = LocalFiles.read(LOUDNESS_FILE) ?: return emptyMap()
        return runCatching { FollowJson.decodeFromString<Map<String, LoudnessRecord>>(text) }
            .getOrDefault(emptyMap())
    }

    fun save(records: Map<String, LoudnessRecord>) {
        FollowJson.encodeToString(records).let { text ->
            LocalFiles.writeAtomic(LOUDNESS_FILE, text)
        }
    }
}
