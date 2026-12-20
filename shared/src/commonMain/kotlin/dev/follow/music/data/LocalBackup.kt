package dev.follow.music.data

import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.QueueMode
import dev.follow.music.core.StatsLayout
import dev.follow.music.core.defaultStatsLayout
import dev.follow.music.net.FollowJson
import dev.follow.music.platform.BackupArchive
import dev.follow.music.ui.theme.AppearanceSettings
import kotlinx.serialization.Serializable

/** 本地备份格式版本；字段含义变化时必须递增，旧版本无法识别的新版本备份会被拒绝。 */
const val LOCAL_BACKUP_VERSION = 1

private const val BACKUP_PAYLOAD_ENTRY = "follow-backup.json"
private const val BACKUP_COVERS_PREFIX = "covers/"

/**
 * 本地备份中保存的用户数据与设置。
 *
 * 不含歌词、封面、音频与远端目录缓存，也不含运行日志；WebDAV 只保留服务器与用户名等配置，
 * 密码在打包前清空，恢复时同服务器与用户名可沿用本机现有密码。
 */
@Serializable
data class LocalBackupPayload(
    val version: Int = LOCAL_BACKUP_VERSION,
    val createdAtMs: Long = 0L,
    val library: LibraryState = LibraryState(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    val audioSettings: AudioProcessingSettings = AudioProcessingSettings(),
    val floatingLyrics: FloatingLyricsSettings = FloatingLyricsSettings(),
    val queueMode: QueueMode = QueueMode.Normal,
    val statsLayout: StatsLayout = defaultStatsLayout(),
    val onboardingCompleted: Boolean = false,
    val logEnabled: Boolean = false,
    val webDav: WebDavConfig = WebDavConfig(),
)

/** 解析后的备份内容：结构化载荷与本地曲目封面文件。 */
data class LocalBackupContents(
    val payload: LocalBackupPayload,
    val covers: Map<String, ByteArray>,
)

// 备份仅含用户数据与设置
// agents see: .agents/memories/codes/data-LocalBackup.md#备份边界
/** 把载荷与本地封面打成 ZIP；失败时返回 null。 */
fun encodeLocalBackup(payload: LocalBackupPayload, covers: Map<String, ByteArray>): ByteArray? {
    val entries = linkedMapOf<String, ByteArray>()
    entries[BACKUP_PAYLOAD_ENTRY] = FollowJson
        .encodeToString(LocalBackupPayload.serializer(), payload)
        .encodeToByteArray()
    for ((name, bytes) in covers) {
        if (!isValidCoverName(name)) return null
        entries[BACKUP_COVERS_PREFIX + name] = bytes
    }
    return BackupArchive.zip(entries)
}

/** 解析 ZIP 备份并校验版本与条目名；无法识别时抛出带说明的异常。 */
fun decodeLocalBackup(bytes: ByteArray): LocalBackupContents {
    val entries = BackupArchive.unzip(bytes) ?: error("压缩包无法解析")
    val payloadBytes = entries[BACKUP_PAYLOAD_ENTRY] ?: error("压缩包不是本应用的备份文件")
    val payload = runCatching {
        FollowJson.decodeFromString(LocalBackupPayload.serializer(), payloadBytes.decodeToString())
    }.getOrElse { error("备份内容无法解析") }
    if (payload.version > LOCAL_BACKUP_VERSION) {
        error("备份来自更新版本的应用，请先升级后再恢复")
    }
    if (payload.version < 1) error("备份内容版本无效")

    val covers = linkedMapOf<String, ByteArray>()
    for ((entryName, data) in entries) {
        if (!entryName.startsWith(BACKUP_COVERS_PREFIX)) continue
        val name = entryName.removePrefix(BACKUP_COVERS_PREFIX)
        if (!isValidCoverName(name)) error("备份包包含无效的封面文件名")
        covers[name] = data
    }
    return LocalBackupContents(payload = payload, covers = covers)
}

private fun isValidCoverName(name: String): Boolean =
    name.isNotBlank() &&
        name.length <= 128 &&
        name != "." &&
        name != ".." &&
        !name.contains('/') &&
        !name.contains('\\') &&
        name.none { it.code < 32 }
