package dev.follow.music.data

import dev.follow.music.net.FollowJson
import kotlin.time.Clock
import kotlinx.serialization.KSerializer

// 数据库统一入口与表结构，旧 JSON 文件在首次读取对应数据时导入
// agents see: .agents/memories/codes/data-FollowDatabase.md#底层接口与建表
/**
 * 应用数据库的统一入口。
 *
 * 打开一次后全局复用；表结构与版本号集中在这里维护。
 * 旧版本把数据写在 JSON 文件里，各存储模块首次读取时若数据库中没有对应数据，
 * 会先读取旧文件、写入数据库再删除旧文件，用户不需要手动迁移。
 */
internal object FollowDatabase {

    private const val NAME = "follow.db"
    private const val VERSION = 1

    /** 建表语句都可重复执行：升级时先整体执行一遍，再补迁移语句。 */
    private val schema = listOf(
        "CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL, updated_at INTEGER NOT NULL DEFAULT 0)",
        "CREATE TABLE IF NOT EXISTS tracks (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, payload TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS playlists (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, payload TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS play_history (position INTEGER PRIMARY KEY NOT NULL, started_at INTEGER NOT NULL, payload TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS artist_stats (key TEXT PRIMARY KEY NOT NULL, payload TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS remote_cache (kind TEXT NOT NULL, key TEXT NOT NULL, fetched_at INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY (kind, key))",
        "CREATE TABLE IF NOT EXISTS lyrics (track_id TEXT PRIMARY KEY NOT NULL, saved_at INTEGER NOT NULL, payload TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS loudness (track_id TEXT PRIMARY KEY NOT NULL, payload TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS audio_source (track_id TEXT PRIMARY KEY NOT NULL, url TEXT NOT NULL, saved_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS audio_cache (track_id TEXT PRIMARY KEY NOT NULL, bytes INTEGER NOT NULL, used_at INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS artwork_palette (url TEXT PRIMARY KEY NOT NULL, payload TEXT NOT NULL, saved_at INTEGER NOT NULL)",
    )

    private var opened: Boolean = false

    @Synchronized
    fun ensureOpen() {
        if (opened) return
        FollowDb.open(NAME, VERSION, schema) { _, _ -> emptyList() }
        opened = true
    }

    fun query(sql: String, args: List<String> = emptyList()): List<DbRow> {
        ensureOpen()
        return FollowDb.query(sql, args)
    }

    fun exec(sql: String, args: List<String> = emptyList()) {
        ensureOpen()
        FollowDb.exec(sql, args)
    }

    fun <T> transaction(block: () -> T): T {
        ensureOpen()
        return FollowDb.transaction(block)
    }

    /** 读取键值表中的一个文本值；不存在时返回 null。 */
    fun readKey(key: String): String? {
        ensureOpen()
        return FollowDb.query("SELECT value FROM kv WHERE key = ?", listOf(key))
            .firstOrNull()
            ?.stringOrNull("value")
    }

    fun writeKey(key: String, value: String) {
        exec(
            "INSERT OR REPLACE INTO kv (key, value, updated_at) VALUES (?, ?, ?)",
            listOf(key, value, nowMs().toString()),
        )
    }

    fun removeKey(key: String) {
        exec("DELETE FROM kv WHERE key = ?", listOf(key))
    }

    fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
}

/**
 * 读取以 JSON 存在键值表中的对象。
 *
 * [legacyFile] 不为空且键值表中还没有这条数据时，先尝试从旧 JSON 文件导入，
 * 导入成功后删除旧文件，保证升级后第一次启动就能读到原有设置。
 */
internal fun <T> readDbJson(
    key: String,
    serializer: KSerializer<T>,
    defaultValue: T,
    legacyFile: String? = null,
): T {
    FollowDatabase.readKey(key)?.let { text ->
        return runCatching { FollowJson.decodeFromString(serializer, text) }.getOrDefault(defaultValue)
    }
    val legacyName = legacyFile ?: return defaultValue
    val legacyText = LocalFiles.read(legacyName) ?: return defaultValue
    val migrated = runCatching { FollowJson.decodeFromString(serializer, legacyText) }.getOrNull()
        ?: return defaultValue
    writeDbJson(key, serializer, migrated)
    LocalFiles.remove(legacyName)
    return migrated
}

internal fun <T> writeDbJson(
    key: String,
    serializer: KSerializer<T>,
    value: T,
) {
    FollowDatabase.writeKey(key, FollowJson.encodeToString(serializer, value))
}
