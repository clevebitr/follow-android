package dev.follow.music.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dev.follow.music.platform.AppContextHolder
import dev.follow.music.platform.StoragePaths
import java.io.File

/**
 * Android 侧实现：使用系统自带的 SQLite，数据库文件与 JSON 数据同在 `filesDir/follow` 下。
 *
 * 版本升级分两类处理：建表语句以 `IF NOT EXISTS` 开头，可重复执行，
 * 升级时先整体执行一遍，再执行 `migrate` 返回的补列或改表语句。
 */
actual object FollowDb {

    private var helper: SQLiteOpenHelper? = null
    private var database: SQLiteDatabase? = null
    private var currentVersion: Int = 0
    private var migrateBlock: ((Int, Int) -> List<String>)? = null

    actual fun open(name: String, version: Int, schema: List<String>, migrate: (Int, Int) -> List<String>) {
        if (database != null && currentVersion == version) return
        closeInternal()
        currentVersion = version
        migrateBlock = migrate
        val openHelper = Helper(AppContextHolder.context, File(StoragePaths.root(), name).absolutePath, version, schema)
        helper = openHelper
        database = openHelper.writableDatabase
    }

    actual fun query(sql: String, args: List<String>): List<DbRow> {
        val db = database ?: return emptyList()
        return runCatching {
            db.rawQuery(sql, args.toTypedArray()).use { cursor -> readRows(cursor) }
        }.getOrDefault(emptyList())
    }

    actual fun exec(sql: String, args: List<String>) {
        val db = database ?: return
        if (args.isEmpty()) {
            db.execSQL(sql)
        } else {
            db.execSQL(sql, args.toTypedArray())
        }
    }

    actual fun <T> transaction(block: () -> T): T {
        val db = database ?: return runCatching(block).getOrThrow()
        db.beginTransaction()
        return try {
            val result = block()
            db.setTransactionSuccessful()
            result
        } finally {
            db.endTransaction()
        }
    }

    private fun readRows(cursor: Cursor): List<DbRow> {
        val columns = cursor.columnNames
        val rows = ArrayList<DbRow>(cursor.count)
        while (cursor.moveToNext()) {
            val values = HashMap<String, String?>(columns.size)
            for (index in columns.indices) {
                values[columns[index]] = if (cursor.isNull(index)) null else cursor.getString(index)
            }
            rows += DbRow(values)
        }
        return rows
    }

    actual fun close() = closeInternal()

    private fun closeInternal() {
        runCatching { helper?.close() }
        helper = null
        database = null
    }

    /** 建表与升级回调；`onCreate` 只执行建表语句，`onUpgrade` 再补迁移语句。 */
    private class Helper(
        context: Context,
        path: String,
        version: Int,
        private val schema: List<String>,
    ) : SQLiteOpenHelper(context, path, null, version) {

        override fun onCreate(db: SQLiteDatabase) {
            schema.forEach { db.execSQL(it) }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // 建表语句都可重复执行，先补齐新增的表，再执行改表语句
            schema.forEach { db.execSQL(it) }
            migrateBlock?.invoke(oldVersion, newVersion)?.forEach { db.execSQL(it) }
        }

        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
}
