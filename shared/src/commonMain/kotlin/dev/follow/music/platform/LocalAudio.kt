package dev.follow.music.platform

/** 本地音频的标签信息；封面由平台写入应用私有目录，并转换为 file:// 地址。 */
data class LocalAudioMetadata(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String? = null,
)

/**
 * 让用户选择本地音频文件（支持多选）。
 *
 * 取消选择或无法取得选择器时回调空列表。平台实现需在返回时申请持久化读权限，
 * 否则应用重启后无法播放。
 */
expect fun pickLocalAudioFiles(onPicked: (List<String>) -> Unit)

/**
 * 读取本地音频的内嵌标签、时长与封面。
 *
 * 封面写入应用私有目录，文件名由 [coverName] 指定；文件无法读取或解析失败时返回 null。
 */
expect suspend fun readLocalAudioMetadata(uri: String, coverName: String): LocalAudioMetadata?

/** 删除某首本地曲目的内嵌封面文件；只允许删除应用封面目录内的文件。 */
expect fun deleteLocalCover(coverUrl: String?)

/** 清空全部本地歌曲封面文件，清空曲库时调用。 */
expect fun clearLocalCovers()
