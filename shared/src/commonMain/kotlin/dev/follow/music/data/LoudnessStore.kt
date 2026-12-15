package dev.follow.music.data

import dev.follow.music.core.LoudnessRecord
import dev.follow.music.net.FollowJson
import kotlinx.serialization.encodeToString

/**
 * 逐曲响度缓存。
 *
 * 一首歌完整播放并测完响度后写入，下次播放直接按记录的静态增益处理；
 * 缓存按曲目 id 存，删掉曲库条目也不会影响其他曲目的记录。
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
