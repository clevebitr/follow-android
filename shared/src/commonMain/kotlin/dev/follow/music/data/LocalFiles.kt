package dev.follow.music.data

/**
 * 应用私有目录的简单文件读写。
 *
 * 曲库、歌词缓存、逐曲歌词偏移都是体积较小的文本，直接写入文件即可；
 * 不引入数据库，避免为少量表付出迁移与查询的成本。
 */
expect object LocalFiles {
    fun read(name: String): String?

    fun write(name: String, text: String)

    /**
     * 原子写入：先写临时文件再改名。
     *
     * 设置类文件必须使用此方法。进程在写入过程中被终止时，正式文件要么是旧内容，
     * 要么是新内容，不会出现半个 JSON 而使下次启动读到默认值。
     */
    fun writeAtomic(name: String, text: String)

    fun append(name: String, text: String)

    fun remove(name: String)

    /** 文件字节数；不存在时返回 0，用于日志截断等只需判断长度的场景。 */
    fun byteSize(name: String): Long

    fun list(prefix: String): List<String>
}
