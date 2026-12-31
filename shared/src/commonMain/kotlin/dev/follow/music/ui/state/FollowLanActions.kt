package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.LanPushApplyResult
import dev.follow.music.core.LanPushPayload
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.Track
import dev.follow.music.core.applyLanPushToLibrary
import dev.follow.music.core.encodeLanPushPayload
import dev.follow.music.core.lanPushPayloadOf
import dev.follow.music.core.lanPushPayloadOfPlaylist
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.data.LanPushStore
import dev.follow.music.lan.LanFollowPeer
import dev.follow.music.lan.DlnaRenderer
import dev.follow.music.lan.castTrackToDlna
import dev.follow.music.lan.dlnaContentTypeFor
import dev.follow.music.lan.lanDeviceName
import dev.follow.music.net.BilibiliApi
import dev.follow.music.net.FollowHttp
import dev.follow.music.platform.LanMediaFiles
import dev.follow.music.platform.localNetworkPermissionGranted
import dev.follow.music.platform.requestLocalNetworkPermission
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设备扫描时长：同时等待 mDNS 与 SSDP，面板在超时后展示结果。 */
private const val LAN_SCAN_TIMEOUT_MS = 2600L

/** 待用户确认的推送队列上限，超过时接收端返回 429。 */
private const val MAX_PENDING_LAN_PUSHES = 8

/** 应用前后台切换时更新局域网服务；只在状态变化时触发。 */
fun FollowAppState.setAppForeground(foreground: Boolean) {
    if (lanForeground == foreground) return
    lanForeground = foreground
    refreshLanRuntime()
}

/**
 * 按当前前台状态与推送接收、互联开关同步局域网服务。
 *
 * 任一开关开启且前台时启动 HTTP 服务并注册 mDNS；全部关闭或退后台时停服并清理媒体令牌。
 * DLNA 投送与互联配对会通过宿主按需拉起内嵌服务。
 */
internal fun FollowAppState.refreshLanRuntime() {
    val granted = localNetworkPermissionGranted()
    lanPermissionGranted = granted
    val wantsLan = lanLinkSettings.enabled || lanPushSettings.receiveEnabled
    if (!granted && wantsLan && bootLoaded && !lanPermissionPrompted) {
        lanPermissionPrompted = true
        requestLanNetworkPermission()
    }
    scope.launch {
        lanHost.sync {
            LanDesiredState(
                foreground = lanForeground && bootLoaded,
                receiveEnabled = lanPushSettings.receiveEnabled,
                linkEnabled = lanLinkSettings.enabled,
                permissionGranted = lanPermissionGranted,
            )
        }
    }
    syncLinkRuntime()
}

/** 请求本地网络访问权限；获得授权后重启局域网服务与扫描任务。 */
fun FollowAppState.requestLanNetworkPermission() {
    lanPermissionPrompted = true
    if (localNetworkPermissionGranted()) {
        lanPermissionGranted = true
        refreshLanRuntime()
        return
    }
    requestLocalNetworkPermission { granted ->
        scope.launch {
            lanPermissionGranted = granted
            if (granted) {
                notify("已获得本地网络访问权限")
            } else {
                notify("未授予本地网络访问权限，无法搜索和连接局域网设备")
            }
            refreshLanRuntime()
        }
    }
}

/** 设置页开关：更新持久化设置并立即同步服务与广告状态。 */
fun FollowAppState.setLanReceiveEnabled(enabled: Boolean) {
    if (lanPushSettings.receiveEnabled == enabled) return
    lanPushSettings = lanPushSettings.copy(receiveEnabled = enabled)
    runCatching { LanPushStore.save(lanPushSettings) }
        .onFailure { AppLog.warn("lan", "保存局域网接收设置失败：${it.message}") }
    AppLog.info("lan", if (enabled) "开启局域网接收" else "关闭局域网接收")
    if (enabled && !localNetworkPermissionGranted()) {
        lanPermissionGranted = false
        notify("需要授予本地网络访问权限才能被发现和接收推送")
        requestLanNetworkPermission()
    } else {
        notify(if (enabled) "已开启局域网接收，同一网络中的设备可以发现本机" else "已关闭局域网接收")
    }
    refreshLanRuntime()
}

/** 长按多选或单曲入口：把选中的曲库曲目转换为推送载荷并打开面板。 */
fun FollowAppState.openPushPanelForTracks(trackIds: List<String>) {
    val tracks = trackIds.mapNotNull { trackById(it) }
    if (tracks.isEmpty()) {
        notify("没有可推送的曲目")
        return
    }
    val payload = lanPushPayloadOf(tracks, lanDeviceName())
    val single = tracks.singleOrNull()
    openPushPanel(
        payload = payload,
        trackId = single?.id,
        title = single?.title ?: "已选 ${tracks.size} 首曲目",
        subtitle = single?.let { "单曲 · ${it.displayArtist.ifBlank { "未知艺人" }}" }
            ?: "来自 ${lanDeviceName()}",
    )
}

/** 解析歌曲面板入口：推送当前解析出的单曲。 */
fun FollowAppState.openPushPanelForTrack(track: Track) {
    openPushPanelForTracks(listOf(track.id))
}

/** 歌单入口：把歌单名称、简介与按顺序排列的曲目转换为推送载荷。 */
fun FollowAppState.openPushPanelForPlaylist(playlistId: String) {
    val playlist = playlistById(playlistId) ?: return
    val payload = lanPushPayloadOfPlaylist(
        playlist = playlist,
        tracksById = library.tracks.associateBy { it.id },
        senderName = lanDeviceName(),
    )
    if (payload.items.isEmpty()) {
        notify("歌单里没有可推送的曲目")
        return
    }
    openPushPanel(
        payload = payload,
        trackId = null,
        title = playlist.name,
        subtitle = "歌单 · ${payload.items.size} 首",
    )
}

private fun FollowAppState.openPushPanel(
    payload: LanPushPayload,
    trackId: String?,
    title: String,
    subtitle: String,
) {
    lanScanJob?.cancel()
    lanScanToken += 1
    push = PushPanelState(
        visible = true,
        payload = payload,
        trackId = trackId,
        title = title,
        subtitle = subtitle,
        scanning = true,
    )
    startPushScan()
}

/** 关闭推送面板并取消尚未完成的扫描；DLNA 媒体令牌保留到服务停止。 */
fun FollowAppState.closePushPanel() {
    lanScanJob?.cancel()
    lanScanJob = null
    lanScanToken += 1
    push = PushPanelState()
}

/** 推送面板中的重新扫描按钮。 */
fun FollowAppState.rescanPushDevices() {
    if (!push.visible || push.sendingKey != null) return
    push = push.copy(
        scanning = true,
        scanFinished = false,
        scanFailure = null,
        followDevices = emptyList(),
        dlnaDevices = emptyList(),
        sentKeys = emptySet(),
    )
    startPushScan()
}

private fun FollowAppState.startPushScan() {
    val payload = push.payload ?: return
    if (!payload.hasItems()) return
    lanScanJob?.cancel()
    val token = ++lanScanToken
    val selfId = lanPushDeviceInfo().id
    lanScanJob = scope.launch {
        val follow = async(Dispatchers.Default) {
            try {
                lanHost.discoverFollowDevices(LAN_SCAN_TIMEOUT_MS, selfId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                AppLog.warn("lan", "发现 Follow 设备失败：${error.message}")
                emptyList()
            }
        }
        val dlna = async(Dispatchers.Default) {
            try {
                lanHost.discoverDlnaRenderers(LAN_SCAN_TIMEOUT_MS)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                AppLog.warn("lan", "发现 DLNA 设备失败：${error.message}")
                emptyList()
            }
        }
        val followDevices = follow.await()
        val dlnaDevices = dlna.await()
        if (token != lanScanToken || !push.visible) return@launch
        AppLog.info("lan", "扫描完成：Follow ${followDevices.size} 台，DLNA ${dlnaDevices.size} 台")
        push = push.copy(
            followDevices = followDevices,
            dlnaDevices = dlnaDevices,
            scanning = false,
            scanFinished = true,
        )
    }
}

private fun LanPushPayload.hasItems(): Boolean = items.isNotEmpty()

/** 向一台 Follow 设备发送当前推送载荷；结果通过底部提示条反馈。 */
fun FollowAppState.pushToFollow(device: LanFollowPeer) {
    val payload = push.payload ?: return
    if (!push.visible || push.sendingKey != null) return
    val key = "follow:${device.id}:${device.address}:${device.port}"
    val panelToken = lanScanToken
    push = push.copy(sendingKey = key, scanFailure = null)
    scope.launch {
        val outcome = runCatching { postLanPush(device, payload) }
        if (push.visible && panelToken == lanScanToken && push.sendingKey == key) {
            push = push.copy(
                sendingKey = null,
                sentKeys = if (outcome.isSuccess) push.sentKeys + key else push.sentKeys,
            )
        }
        outcome.onSuccess {
            AppLog.info("lan", "推送成功：${device.name}，${payload.items.size} 首")
            notify("已推送到 ${device.name}")
        }.onFailure { error ->
            AppLog.warn("lan", "推送失败：${device.name} / ${error.message}")
            val reason = (error as? IllegalStateException)?.message
                ?: "无法连接设备，请确认双方处在同一局域网且对方应用在前台"
            notify("推送到 ${device.name} 失败：$reason")
        }
    }
}

private suspend fun postLanPush(device: LanFollowPeer, payload: LanPushPayload) {
    val url = "http://${device.address}:${device.port}/follow/push"
    val body = encodeLanPushPayload(payload)
    val response = FollowHttp.post(url) {
        contentType(ContentType.Application.Json)
        setBody(TextContent(body, ContentType.Application.Json))
    }
    when (val status = response.status.value) {
        in 200..299 -> runCatching { response.bodyAsText() }
        403 -> {
            runCatching { response.bodyAsText() }
            throw IllegalStateException("对方未开启「允许推送歌曲/歌单到本设备」")
        }
        400, 413 -> {
            runCatching { response.bodyAsText() }
            throw IllegalStateException("对方没有接受这次推送内容")
        }
        429 -> {
            runCatching { response.bodyAsText() }
            throw IllegalStateException("对方待确认的推送较多，请稍后再试")
        }
        else -> {
            runCatching { response.bodyAsText() }
            throw IllegalStateException("对方返回 HTTP $status")
        }
    }
}

// 投送前先解析音轨，媒体由本机代理
// agents see: .agents/memories/codes/state-FollowLanActions.md#DLNA预解析与代理令牌
/** 把当前单曲投送到 DLNA 渲染器；歌单与多选推送不提供 DLNA 入口。 */
fun FollowAppState.pushToDlna(renderer: DlnaRenderer) {
    val payload = push.payload ?: return
    if (!payload.isSingleTrack) {
        notify("DLNA 仅支持单曲投送")
        return
    }
    if (!push.visible || push.sendingKey != null) return
    val trackId = push.trackId
    if (trackId == null) {
        notify("找不到要投送的曲目")
        return
    }
    val key = "dlna:${renderer.id}"
    val panelToken = lanScanToken
    push = push.copy(sendingKey = key, scanFailure = null)
    scope.launch {
        val outcome = runCatching {
            val port = lanHost.ensureServer()
            val track = trackById(trackId) ?: error("曲目已不在曲库")
            if (track.pendingSource) error("这首曲目没有可播放的音频源")
            if (!track.isLocal) {
                val resolvedUrl = resolved[track.id]?.audioUrl
                val known = resolvedUrl
                    ?: withContext(Dispatchers.IO) { AudioSourceStore.loadUrl(track.id) }
                if (known == null) {
                    val fresh = withContext(Dispatchers.IO) {
                        val url = runCatching { BilibiliApi.resolve(track.pageUrl).playable.audioUrl }
                            .onFailure { AppLog.warn("lan", "DLNA 预解析失败：${track.title} / ${it.message}") }
                            .getOrNull()
                            ?.takeIf { candidate -> candidate.startsWith("http", ignoreCase = true) }
                        if (url != null) runCatching { AudioSourceStore.save(track.id, url) }
                        url
                    } ?: error("解析音轨失败，无法投送")
                    resolved[track.id] = PlayableTrack(track, fresh)
                }
            }
            val address = lanHost.localAddress?.takeIf { it.isNotBlank() } ?: error("没有可用的局域网地址")
            val contentType = if (track.isLocal) {
                LanMediaFiles.contentType(track.localAudioUri.orEmpty()) ?: dlnaContentTypeFor(track)
            } else {
                dlnaContentTypeFor(track)
            }
            val token = lanHost.registerMedia(track.id)
            val mediaUrl = "http://$address:$port/dlna/audio/$token"
            castTrackToDlna(renderer, mediaUrl, track, contentType).getOrThrow()
        }
        if (push.visible && panelToken == lanScanToken && push.sendingKey == key) {
            push = push.copy(
                sendingKey = null,
                sentKeys = if (outcome.isSuccess) push.sentKeys + key else push.sentKeys,
            )
        }
        outcome.onSuccess {
            AppLog.info("lan", "DLNA 投送请求已发送：${renderer.name}")
            notify("已投送到 ${renderer.name}")
        }.onFailure { error ->
            AppLog.warn("lan", "DLNA 投送失败：${renderer.name} / ${error.message}")
            val reason = (error as? IllegalStateException)?.message
                ?: "无法连接 DLNA 设备，请确认设备在线并支持 AVTransport"
            notify("投送到 ${renderer.name} 失败：$reason")
        }
    }
}

/** HTTP 服务收到推送后入队，由接收面板逐条让用户确认；队列已满时返回 false。 */
internal fun FollowAppState.receiveLanPush(payload: LanPushPayload, remoteAddress: String): Boolean {
    if (!lanPushSettings.receiveEnabled) return false
    if (incomingPushes.size >= MAX_PENDING_LAN_PUSHES) {
        AppLog.warn("lan", "待确认推送已满，拒绝新推送：${payload.senderName.ifBlank { remoteAddress }}")
        return false
    }
    val incoming = IncomingLanPush(
        id = "lan-in-${nowMs()}-${incomingPushes.size}",
        payload = payload,
        senderAddress = remoteAddress,
    )
    incomingPushes = incomingPushes + incoming
    AppLog.info(
        "lan",
        "收到推送：${payload.senderName.ifBlank { remoteAddress }}，${payload.items.size} 首",
    )
    return true
}

/** 把经过校验的推送载荷写入曲库，并统一持久化与刷新统计；无新增时不写库。 */
internal fun FollowAppState.applyLanPushPayload(
    payload: LanPushPayload,
    idSeed: String,
): LanPushApplyResult {
    val result = applyLanPushToLibrary(
        payload = payload,
        existingTracks = library.tracks,
        existingPlaylists = library.playlists,
        nowMs = nowMs(),
        idSeed = idSeed,
    )
    if (result.newTracks.isNotEmpty() || result.newPlaylists.isNotEmpty()) {
        library = library.copy(
            tracks = library.tracks + result.newTracks,
            playlists = library.playlists + result.newPlaylists,
        )
        persistLibrary()
        refreshStats()
    }
    return result
}

/** 接收面板确认：单曲或多选曲目入曲库，歌单新建歌单，已有曲目按来源或标题作者复用。 */
fun FollowAppState.acceptIncomingLanPush(id: String) {
    val incoming = incomingPushes.firstOrNull { it.id == id } ?: return
    val now = nowMs()
    val result = applyLanPushPayload(incoming.payload, "$now-${library.tracks.size}")
    incomingPushes = incomingPushes.filterNot { it.id == id }

    val playlist = result.newPlaylists.firstOrNull()
    val base = when {
        playlist != null -> "已接收歌单《${playlist.name}》：${playlist.trackIds.size} 首"
        result.newTracks.isNotEmpty() -> "已接收 ${result.newTracks.size} 首曲目"
        result.reusedExistingCount > 0 -> "曲目已在曲库中"
        else -> "推送里没有可导入的曲目"
    }
    val extras = buildList {
        if (playlist != null && result.reusedExistingCount > 0) add("复用曲库已有 ${result.reusedExistingCount} 首")
        if (result.pendingTrackCount > 0) add("${result.pendingTrackCount} 首缺少来源链接，已标为待补源")
    }
    notify((listOf(base) + extras).joinToString("，"))
    AppLog.info(
        "lan",
        "接收推送：${incoming.payload.senderName.ifBlank { incoming.senderAddress }}，" +
            "新增 ${result.newTracks.size} 首，复用 ${result.reusedExistingCount} 首",
    )
}

/** 接收面板拒绝：不写入任何数据，直接移除该条推送。 */
fun FollowAppState.rejectIncomingLanPush(id: String) {
    val incoming = incomingPushes.firstOrNull { it.id == id } ?: return
    incomingPushes = incomingPushes.filterNot { it.id == id }
    AppLog.info(
        "lan",
        "拒绝推送：${incoming.payload.senderName.ifBlank { incoming.senderAddress }}",
    )
    notify("已拒绝这次推送")
}
