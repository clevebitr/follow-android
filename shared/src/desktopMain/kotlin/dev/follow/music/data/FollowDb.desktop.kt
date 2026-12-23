package dev.follow.music.data

import dev.follow.music.platform.StoragePaths
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

/**
 * 桌面端实现：使用 JDBC 访问 SQLite，数据库文件与 JSON 数据同在应用数据目录下。
 *
 * 版本升级分两类处理：建表语句以 `IF NOT EXISTS` 开头，可重复执行，
 * 升级时先整体执行一遍，再执行 `migrate` 返回的补列或改表语句。
 * 连接不是线程安全的，所有访问在同一把锁内串行执行。
 */
actual object FollowDb {

    private val lock = Any()
    private var connection: Connection? = null
    private var currentVersion: Int = 0
    private var migrateBlock: ((Int, Int) -> List<String>)? = null

    actual fun open(
        name: String,
        version: Int,
        schema: List<String>,
        migrate: (Int, Int) -> List<String>,
    ) {
        synchronized(lock) {
            if (connection != null && currentVersion == version) return
            closeLocked()
            val file = File(StoragePaths.root(), name)
            file.parentFile?.mkdirs()
            val conn = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")
            runCatching {
                conn.createStatement().use { it.execute("PRAGMA journal_mode=WAL") }
                conn.createStatement().use { it.execute("PRAGMA synchronous=NORMAL") }
            }
            val installed = userVersion(conn)
            if (installed != version) {
                conn.autoCommit = false
                try {
                    conn.createStatement().use { statement -> schema.forEach { statement.execute(it) } }
                    if (installed > 0 && installed < version) {
                        migrate?.invoke(installed, version)?.forEach { sql ->
                            conn.createStatement().use { it.execute(sql) }
                        }
                    }
                    conn.createStatement().use { it.execute("PRAGMA user_version = $version") }
                    conn.commit()
                } catch (error: Throwable) {
                    runCatching { conn.rollback() }
                    runCatching { conn.close() }
                    throw error
                } finally {
                    conn.autoCommit = true
                }
            }
            // 建表与迁移全部成功后再登记连接，失败时下次 open 会重新尝试。
            connection = conn
            currentVersion = version
            migrateBlock = migrate
        }
    }

    actual fun query(sql: String, args: List<String>): List<DbRow> = synchronized(lock) {
        val conn = connection ?: return@synchronized emptyList()
        return@synchronized runCatching {
            conn.prepareStatement(sql).use { statement ->
                bind(statement, args)
                statement.executeQuery().use { cursor -> readRows(cursor) }
            }
        }.getOrDefault(emptyList())
    }

    actual fun exec(sql: String, args: List<String>) {
        synchronized(lock) {
            val conn = connection ?: return
            // 写入失败向上抛出，使外层事务回滚；与 Android 侧行为一致。
            if (args.isEmpty()) {
                conn.createStatement().use { it.execute(sql) }
            } else {
                conn.prepareStatement(sql).use { statement ->
                    bind(statement, args)
                    statement.executeUpdate()
                }
            }
        }
    }

    actual fun close() {
        synchronized(lock) {
            closeLocked()
            currentVersion = 0
            migrateBlock = null
        }
    }

    actual fun <T> transaction(block: () -> T): T = synchronized(lock) {
        val conn = connection ?: return@synchronized runCatching(block).getOrThrow()
        // 嵌套调用复用外层事务，只有最外层负责提交与回滚。
        if (!conn.autoCommit) return@synchronized block()
        conn.autoCommit = false
        return@synchronized try {
            val result = block()
            conn.commit()
            result
        } catch (error: Throwable) {
            runCatching { conn.rollback() }
            throw error
        } finally {
            conn.autoCommit = true
        }
    }

    private fun bind(statement: java.sql.PreparedStatement, args: List<String>) {
        args.forEachIndexed { index, value -> statement.setString(index + 1, value) }
    }

    private fun readRows(cursor: ResultSet): List<DbRow> {
        val meta = cursor.metaData
        val columns = (1..meta.columnCount).map { meta.getColumnName(it) }
        val rows = ArrayList<DbRow>()
        while (cursor.next()) {
            val values = HashMap<String, String?>(columns.size)
            for (index in columns.indices) {
                values[columns[index]] = cursor.getString(index + 1)
            }
            rows += DbRow(values)
        }
        return rows
    }

    private fun userVersion(conn: Connection): Int = runCatching {
        conn.createStatement().use { statement ->
            statement.executeQuery("PRAGMA user_version").use { cursor ->
                if (cursor.next()) cursor.getInt(1) else 0
            }
        }
    }.getOrDefault(0)

    private fun closeLocked() {
        runCatching { connection?.close() }
        connection = null
    }
}
