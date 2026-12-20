package dev.follow.music.platform

/**
 * 本地备份归档的平台能力。
 *
 * ZIP 编解码与本地封面目录访问由平台实现；共享层只处理备份载荷与恢复流程。
 */
expect object BackupArchive {
    /** 把条目打成 ZIP 字节；失败时返回 null。 */
    fun zip(entries: Map<String, ByteArray>): ByteArray?

    /** 读取 ZIP 条目；压缩包损坏或超过安全上限时返回 null。 */
    fun unzip(bytes: ByteArray): Map<String, ByteArray>?

    /** 读取应用封面目录中的全部文件，键为文件名。 */
    fun readLocalCovers(): Map<String, ByteArray>

    /** 用给定内容替换应用封面目录；失败时返回 false。 */
    fun writeLocalCovers(covers: Map<String, ByteArray>): Boolean

    /** 把封面文件名转成曲库可保存的本地封面地址。 */
    fun localCoverUrl(fileName: String): String
}

/** 打开系统保存文件选择器，回调返回所选位置的 URI 字符串；取消时为 null。 */
expect fun pickBackupSaveFile(suggestedName: String, onPicked: (String?) -> Unit)

/** 打开系统文件选择器选择备份压缩包，回调返回 URI 字符串；取消时为 null。 */
expect fun pickBackupRestoreFile(onPicked: (String?) -> Unit)

/** 把备份字节写入保存选择器返回的 URI。 */
expect suspend fun writeBackupToDocument(uri: String, bytes: ByteArray): Boolean

/** 从文件选择器返回的 URI 读取备份字节；读取失败或超过上限时返回 null。 */
expect suspend fun readBackupFromDocument(uri: String): ByteArray?
