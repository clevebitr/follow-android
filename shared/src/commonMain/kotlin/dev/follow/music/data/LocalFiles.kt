package dev.follow.music.data

/**
 * 应用私有目录的极简文件读写。
 *
 * 曲库、歌词缓存、逐曲歌词偏移都是小体量文本，直接落文件即可，
 * 不引入数据库以免为几张表付出迁移与查询的成本。
 */
expect object LocalFiles {
    fun read(name: String): String?

    fun write(name: String, text: String)

    fun append(name: String, text: String)

    fun remove(name: String)

    fun list(prefix: String): List<String>
}
