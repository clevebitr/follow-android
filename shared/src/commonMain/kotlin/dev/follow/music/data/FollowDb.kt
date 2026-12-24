package dev.follow.music.data

/** 查询结果的一行，按列名读取字符串值。 */
class DbRow(private val values: Map<String, String?>) {

    fun string(column: String): String = values[column].orEmpty()

    fun stringOrNull(column: String): String? = values[column]

    fun long(column: String): Long = values[column]?.toLongOrNull() ?: 0L

    fun int(column: String): Int = values[column]?.toIntOrNull() ?: 0
}

// 数据库底层由平台 SQLite 实现，共享层只写 SQL
// agents see: .agents/memories/codes/data-FollowDatabase.md#底层接口与建表
/**
 * 应用数据库的底层读写接口。
 *
 * 共享层不依赖具体数据库库：Android 侧直接用系统自带的 SQLite 实现这三个方法。
 * 建表语句在 [open] 时一次执行，版本升级时由 `migrate` 返回需要补执行的语句。
 * 参数一律以字符串传递，平台实现负责绑定。
 */
expect object FollowDb {

    /** 打开数据库并执行建表与升级语句；重复调用直接返回。 */
    fun open(name: String, version: Int, schema: List<String>, migrate: (Int, Int) -> List<String>)

    fun query(sql: String, args: List<String> = emptyList()): List<DbRow>

    fun exec(sql: String, args: List<String> = emptyList())

    /** 事务内多条写入一次提交；块内抛出异常时整体回滚。 */
    fun <T> transaction(block: () -> T): T

    /** 关闭数据库连接；进程退出前调用，确保未合并的日志已写回。 */
    fun close()
}
