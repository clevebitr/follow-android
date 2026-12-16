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

    /**
     * 原子写：先写临时文件再改名。
     *
     * 设置类文件必须用它——进程在写到一半被杀时，正式文件要么是旧内容，
     * 要么是新内容，不会变成半个 JSON 让下次启动读到默认值。
     */
    fun writeAtomic(name: String, text: String)

    fun append(name: String, text: String)

    fun remove(name: String)

    /** 文件字节数；不存在时返回 0，用于日志截断这类只需长度判断的场景。 */
    fun byteSize(name: String): Long

    fun list(prefix: String): List<String>
}
