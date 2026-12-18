package dev.follow.music.data

import dev.follow.music.core.LoudnessRecord
import dev.follow.music.net.FollowJson
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** 旧版保存逐曲响度的文件，首次读取时导入数据库后删除。 */
private const val LOUDNESS_LEGACY_FILE = "loudness.json"

private val LoudnessMapSerializer = MapSerializer(String.serializer(), LoudnessRecord.serializer())

/**
 * 逐曲响度缓存。
 *
 * 按曲目 id 保存每首歌测量得到的响度记录，播放时据此计算静态增益；
 * 删除某个曲目只移除对应 id，不影响其他曲目的记录。
 * 记录存放在数据库的 `loudness` 表中，一首歌一行，写回时只改动有变化的行。
 */
object LoudnessStore {

    fun load(): Map<String, LoudnessRecord> {
        importLegacyFile()
        return FollowDatabase.query("SELECT track_id, payload FROM loudness")
            .mapNotNull { row ->
                val record = runCatching {
                    FollowJson.decodeFromString(LoudnessRecord.serializer(), row.string("payload"))
                }.getOrNull() ?: return@mapNotNull null
                row.string("track_id") to record
            }
            .toMap()
    }

    fun save(records: Map<String, LoudnessRecord>) {
        FollowDatabase.transaction {
            val existing = FollowDatabase.query("SELECT track_id FROM loudness")
                .map { it.string("track_id") }
                .toSet()
            for ((trackId, record) in records) {
                FollowDatabase.exec(
                    "INSERT OR REPLACE INTO loudness (track_id, payload) VALUES (?, ?)",
                    listOf(trackId, FollowJson.encodeToString(LoudnessRecord.serializer(), record)),
                )
            }
            for (stale in existing - records.keys) {
                FollowDatabase.exec("DELETE FROM loudness WHERE track_id = ?", listOf(stale))
            }
        }
    }

    /** 旧版记录整体存在一个 JSON 文件里，首次读取时一次性导入。 */
    private fun importLegacyFile() {
        val text = LocalFiles.read(LOUDNESS_LEGACY_FILE) ?: return
        val records = runCatching {
            FollowJson.decodeFromString(LoudnessMapSerializer, text)
        }.getOrNull() ?: return
        save(records)
        LocalFiles.remove(LOUDNESS_LEGACY_FILE)
    }
}
