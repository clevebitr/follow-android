package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.SyncPayload
import dev.follow.music.core.mergePayloads
import dev.follow.music.core.mergeSyncPayload
import dev.follow.music.core.requireSupportedVersion
import dev.follow.music.core.syncPayloadOf
import dev.follow.music.data.WebDavConfig
import dev.follow.music.data.WebDavStore
import dev.follow.music.net.FollowJson
import dev.follow.music.net.WebDavClient
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

/** 保存配置并写入文件；连接是否可用由「测试连接」验证。 */
fun FollowAppState.saveWebDavConfig(config: WebDavConfig) {
    val saved = config.copy(lastSyncedAtMs = sync.config.lastSyncedAtMs)
    sync = sync.copy(config = saved)
    WebDavStore.save(saved)
    notify("WebDAV 配置已保存")
}

/** 是否允许不加密的 HTTP 地址；默认关闭，使用局域网自建 NAS 时需用户手动开启。 */
fun FollowAppState.setWebDavAllowInsecureHttp(enabled: Boolean) {
    if (sync.config.allowInsecureHttp == enabled) return
    saveWebDavConfig(sync.config.copy(allowInsecureHttp = enabled))
}

/** 同步前的配置检查：地址为空或明文地址未获允许时返回对应提示。 */
private fun syncConfigProblem(config: WebDavConfig): String? = when {
    config.baseUrl.isBlank() -> "先填写 WebDAV 服务器地址"
    config.usesInsecureHttp && !config.allowInsecureHttp ->
        "服务器地址未加密，请先开启「允许不加密的 HTTP 连接」"
    else -> null
}

fun FollowAppState.testWebDavConnection() {
    if (sync.busy) return

    val config = sync.config
    syncConfigProblem(config)?.let { problem ->
        notify(problem)
        return
    }

    sync = sync.copy(action = SyncAction.Testing)
    scope.launch {
        runCatching {
            val client = WebDavClient(config)
            try {
                client.verify()
            } finally {
                client.close()
            }
        }.onSuccess {
            sync = sync.copy(action = SyncAction.Idle)
            notify("连接可用")
        }.onFailure { error ->
            AppLog.warn("sync", "WebDAV 连接失败：${error.message}")
            sync = sync.copy(action = SyncAction.Idle)
            notify("连接失败：${error.message ?: "未知原因"}")
        }
    }
}

/**
 * 上传：将本机数据与远端已有数据合并后写入远端，不修改本机曲库。
 *
 * 远端不存在时直接写入本机数据；合并用于保留另一台设备独有的曲目统计。
 */
fun FollowAppState.uploadWebDav() {
    startSync(syncAction = SyncAction.Uploading, label = "上传") { client ->
        val local = syncPayloadOf(
            tracks = library.tracks,
            playlists = library.playlists,
            history = library.history,
            nowMs = nowMs(),
            artistStats = library.artistStats,
        )
        val remote = readRemotePayload(client)
        val payload = if (remote == null) local else mergePayloads(local, remote, HISTORY_LIMIT)
        client.write(SYNC_PATH, FollowJson.encodeToString(SyncPayload.serializer(), payload))
        nowMs()
    }
}

/**
 * 恢复：拉取远端数据并与本机合并，只写入本机，不写回远端。
 *
 * 远端不存在时视为没有可恢复的数据并给出提示，避免合并空数据。
 */
fun FollowAppState.restoreWebDav() {
    startSync(syncAction = SyncAction.Restoring, label = "恢复") { client ->
        val remote = readRemotePayload(client) ?: error("远端没有可恢复的数据，请先上传")
        val merged = mergeSyncPayload(
            localTracks = library.tracks,
            localPlaylists = library.playlists,
            localHistory = library.history,
            remote = remote,
            historyLimit = HISTORY_LIMIT,
            localArtists = library.artistStats,
        )
        library = library.copy(
            tracks = merged.tracks,
            playlists = merged.playlists,
            history = merged.history,
            artistStats = merged.artists,
        )
        persistLibrary()
        nowMs()
    }
}

/** 上传与恢复共用的流程：校验配置、锁定状态、创建客户端，成功后记录同步时间。 */
private fun FollowAppState.startSync(
    syncAction: SyncAction,
    label: String,
    block: suspend (WebDavClient) -> Long,
) {
    if (sync.busy) return

    val config = sync.config
    syncConfigProblem(config)?.let { problem ->
        notify(problem)
        return
    }

    sync = sync.copy(action = syncAction)
    scope.launch {
        runCatching {
            val client = WebDavClient(config)
            try {
                block(client)
            } finally {
                client.close()
            }
        }.onSuccess { stamp ->
            if (sync.config == config) {
                val saved = config.copy(lastSyncedAtMs = stamp)
                sync = sync.copy(config = saved, action = SyncAction.Idle)
                WebDavStore.save(saved)
            } else {
                // 同步期间修改过服务器或凭据，不要把新配置标记为已同步。
                sync = sync.copy(action = SyncAction.Idle)
            }
            notify("${label}完成")
        }.onFailure { error ->
            AppLog.error("sync", "WebDAV ${label}失败", error)
            sync = sync.copy(action = SyncAction.Idle)
            notify("${label}失败：${error.message ?: "未知原因"}")
        }
    }
}

/** 读取并解析远端数据；文件不存在时返回 null，格式或版本不支持时直接报错，避免误覆盖。 */
private suspend fun FollowAppState.readRemotePayload(client: WebDavClient): SyncPayload? {
    val text = client.read(SYNC_PATH) ?: return null
    val remote = runCatching { FollowJson.decodeFromString<SyncPayload>(text) }.getOrElse {
        error("远端同步数据无法解析")
    }
    requireSupportedVersion(remote)
    return remote
}
