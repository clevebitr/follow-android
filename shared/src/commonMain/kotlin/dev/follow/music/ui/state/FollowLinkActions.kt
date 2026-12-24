package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.LAN_LINK_AUTH_HEADER
import dev.follow.music.core.LAN_LINK_MAX_BODY_BYTES
import dev.follow.music.core.LAN_LINK_PATH_COMMAND
import dev.follow.music.core.LAN_LINK_PATH_PAIR_ACCEPT
import dev.follow.music.core.LAN_LINK_PATH_PAIR_REQUEST
import dev.follow.music.core.LAN_LINK_PATH_PLAYLIST
import dev.follow.music.core.LAN_LINK_PATH_PUSH
import dev.follow.music.core.LAN_LINK_PATH_STATE
import dev.follow.music.core.LAN_LINK_PAIR_TIMEOUT_MS
import dev.follow.music.core.LAN_LINK_PIN_LENGTH
import dev.follow.music.core.LAN_PUSH_MAX_TRACKS
import dev.follow.music.core.LinkCommand
import dev.follow.music.core.LinkCommandType
import dev.follow.music.core.LinkPairAccept
import dev.follow.music.core.LinkPairRequest
import dev.follow.music.core.LinkPlayback
import dev.follow.music.core.LinkPlaylistRequest
import dev.follow.music.core.LinkPlaylistResponse
import dev.follow.music.core.LinkPlaylistSummary
import dev.follow.music.core.LinkPushEnvelope
import dev.follow.music.core.LinkStateResponse
import dev.follow.music.core.LanPushPayload
import dev.follow.music.core.LanPushPlaylist
import dev.follow.music.core.LanPushTrack
import dev.follow.music.core.applyLanPushToLibrary
import dev.follow.music.core.decodeLanPushPayload
import dev.follow.music.core.decodeLinkCommand
import dev.follow.music.core.decodeLinkPairAccept
import dev.follow.music.core.decodeLinkPairRequest
import dev.follow.music.core.decodeLinkPlaylistRequest
import dev.follow.music.core.decodeLinkPlaylistResponse
import dev.follow.music.core.decodeLinkPushEnvelope
import dev.follow.music.core.decodeLinkStateResponse
import dev.follow.music.core.encodeLanPushPayload
import dev.follow.music.core.encodeLinkCommand
import dev.follow.music.core.encodeLinkPairAccept
import dev.follow.music.core.encodeLinkPairRequest
import dev.follow.music.core.encodeLinkPlaylistRequest
import dev.follow.music.core.encodeLinkPlaylistResponse
import dev.follow.music.core.encodeLinkPushEnvelope
import dev.follow.music.core.encodeLinkStateResponse
import dev.follow.music.core.linkAuthHeaderValue
import dev.follow.music.core.linkConstantTimeEquals
import dev.follow.music.core.linkKeyFor
import dev.follow.music.core.linkPairAcceptProof
import dev.follow.music.core.linkPairProof
import dev.follow.music.core.linkPlaylistSummaries
import dev.follow.music.core.linkRandomHex
import dev.follow.music.core.linkRandomPin
import dev.follow.music.core.lanPushPayloadOfPlaylist
import dev.follow.music.core.normalizeMatchText
import dev.follow.music.core.parseLinkAuthHeader
import dev.follow.music.core.verifyLinkAuth
import dev.follow.music.data.LanLinkPairedDevice
import dev.follow.music.data.LanLinkStore
import dev.follow.music.lan.LanLinkHttpRequest
import dev.follow.music.lan.LanLinkHttpResponse
import dev.follow.music.lan.lanPlatformLabel
import dev.follow.music.lan.linkError
import dev.follow.music.lan.linkOk
import dev.follow.music.net.FollowHttp
import dev.follow.music.platform.localNetworkPermissionGranted
import dev.follow.music.player.Playback
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// 扫描结果与已配对设备合并在同一列表，未配对设备只在扫描期间出现
// agents see: .agents/memories/codes/state-FollowLinkActions.md#扫描与轮询
/** 设备扫描时长，略短于推送面板，避免轮询期间长时间占用组播。 */
private const val LINK_SCAN_TIMEOUT_MS = 2000L

/** 两次扫描之间的间隔。 */
private const val LINK_SCAN_INTERVAL_MS = 3000L

/** 轮询已配对设备状态的间隔。 */
private const val LINK_POLL_INTERVAL_MS = 1500L

/** 单次互联 HTTP 请求的超时时间；本地网络不应等待太久。 */
private const val LINK_HTTP_TIMEOUT_MS = 1200L

/** 待处理互联请求上限，超出的旧请求被丢弃。 */
private const val MAX_PENDING_LINK_REQUESTS = 5

/** 对端已删除本机密钥时的错误标记，供设备卡片与设置页提示重新配对。 */
internal const val LINK_ERROR_UNAUTHORIZED = "unauthorized"

private data class LinkFetchResult(
    val status: Int,
    val response: LinkStateResponse?,
)

/** 展开或收起互联面板。 */
fun FollowAppState.toggleLinkPanel() {
    if (!lanLinkSettings.enabled || lanLinkSettings.paired.isEmpty()) {
        linkPanelExpanded = false
        return
    }
    linkPanelExpanded = !linkPanelExpanded
}

/** 收起互联面板。 */
fun FollowAppState.closeLinkPanel() {
    linkPanelExpanded = false
}

/** 设置页开关：开启后启动服务、广播本机并开始扫描与轮询。 */
fun FollowAppState.setLanLinkEnabled(enabled: Boolean) {
    if (lanLinkSettings.enabled == enabled) return
    lanLinkSettings = lanLinkSettings.copy(enabled = enabled)
    persistLanLinkSettings()
    AppLog.info("lan", if (enabled) "开启局域网互联" else "关闭局域网互联")
    if (enabled && !localNetworkPermissionGranted()) {
        lanPermissionGranted = false
        notify("需要授予本地网络访问权限才能发现和连接局域网设备")
        requestLanNetworkPermission()
    } else {
        notify(if (enabled) "已开启局域网互联，正在查找局域网设备" else "已关闭局域网互联")
    }
    refreshLanRuntime()
}

internal fun FollowAppState.persistLanLinkSettings() {
    val snapshot = lanLinkSettings
    scope.launch(Dispatchers.IO) {
        runCatching { LanLinkStore.save(snapshot) }
            .onFailure { AppLog.warn("lan", "保存局域网互联设置失败：${it.message}") }
    }
}

/** 前后台切换或开关变化后同步扫描与轮询任务。 */
internal fun FollowAppState.syncLinkRuntime() {
    val active = lanForeground && bootLoaded && lanLinkSettings.enabled && lanPermissionGranted
    if (!active) {
        linkScanJob?.cancel()
        linkScanJob = null
        linkPollJob?.cancel()
        linkPollJob = null
        linkScanning = false
        linkPairTimeoutJob?.cancel()
        linkPairTimeoutJob = null
        outgoingLinkRequest = null
        incomingLinkRequests = emptyList()
        linkPairError = null
        linkPanelExpanded = false
        rebuildLinkDevicesFromSettings(forceOffline = true)
        return
    }
    rebuildLinkDevicesFromSettings(forceOffline = false)
    if (linkScanJob?.isActive != true) {
        linkScanJob = scope.launch {
            while (true) {
                scanLinkOnce()
                delay(LINK_SCAN_INTERVAL_MS)
            }
        }
    }
    if (linkPollJob?.isActive != true) {
        linkPollJob = scope.launch {
            while (true) {
                pollPairedLinkDevices()
                delay(LINK_POLL_INTERVAL_MS)
            }
        }
    }
}

/** 设备管理分组的重新扫描入口。 */
fun FollowAppState.rescanLanLinkDevices() {
    if (!lanLinkSettings.enabled) {
        notify("请先开启局域网互联")
        return
    }
    if (!localNetworkPermissionGranted()) {
        lanPermissionGranted = false
        requestLanNetworkPermission()
        notify("需要授予本地网络访问权限才能搜索局域网设备")
        return
    }
    scope.launch {
        scanLinkOnce()
        pollPairedLinkDevices()
    }
}

private fun FollowAppState.rebuildLinkDevicesFromSettings(forceOffline: Boolean) {
    val existing = linkDevices.associateBy { it.id }
    linkDevices = lanLinkSettings.paired.map { entry ->
        val previous = existing[entry.id]
        LanLinkDeviceView(
            id = entry.id,
            name = previous?.name?.ifBlank { entry.name } ?: entry.name,
            platform = previous?.platform?.ifBlank { entry.platform } ?: entry.platform,
            address = previous?.address?.takeIf { it.isNotBlank() } ?: entry.lastAddress,
            port = previous?.port?.takeIf { it > 0 } ?: entry.lastPort,
            paired = true,
            linkEnabled = previous?.linkEnabled ?: true,
            online = if (forceOffline) false else previous?.online ?: false,
            playback = previous?.playback ?: LinkPlayback(),
            playlists = previous?.playlists ?: emptyList(),
            lastSeenMs = previous?.lastSeenMs ?: 0L,
            error = null,
        )
    }
}

private fun FollowAppState.updateLinkDevice(
    deviceId: String,
    transform: (LanLinkDeviceView) -> LanLinkDeviceView,
) {
    if (linkDevices.none { it.id == deviceId }) return
    linkDevices = linkDevices.map { if (it.id == deviceId) transform(it) else it }
}

/** 扫描一次局域网内的 Follow 设备并合并到设备管理列表。 */
internal suspend fun FollowAppState.scanLinkOnce() {
    if (!lanLinkSettings.enabled) return
    linkScanMutex.withLock {
        linkScanning = true
        try {
            val selfId = lanPushDeviceInfo().id
            val peers = try {
                lanHost.discoverFollowDevices(LINK_SCAN_TIMEOUT_MS, selfId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                AppLog.warn("lan", "互联设备扫描失败：${error.message}")
                emptyList()
            }
            if (!lanLinkSettings.enabled) return
            val now = nowMs()
            val currentSettings = lanLinkSettings
            val paired = currentSettings.paired
            val previous = linkDevices.associateBy { it.id }
            val byPeer = peers.associateBy { it.id }
            val merged = mutableListOf<LanLinkDeviceView>()
            paired.forEach { entry ->
                val prev = previous[entry.id]
                val peer = byPeer[entry.id]
                merged += LanLinkDeviceView(
                    id = entry.id,
                    name = peer?.name?.ifBlank { entry.name } ?: prev?.name?.ifBlank { entry.name } ?: entry.name,
                    platform = peer?.platform?.ifBlank { entry.platform }
                        ?: prev?.platform?.ifBlank { entry.platform } ?: entry.platform,
                    address = peer?.address ?: prev?.address?.takeIf { it.isNotBlank() } ?: entry.lastAddress,
                    port = peer?.port?.takeIf { it > 0 } ?: prev?.port?.takeIf { it > 0 } ?: entry.lastPort,
                    paired = true,
                    linkEnabled = peer?.linkEnabled ?: prev?.linkEnabled ?: true,
                    online = prev?.online ?: false,
                    playback = prev?.playback ?: LinkPlayback(),
                    playlists = prev?.playlists ?: emptyList(),
                    lastSeenMs = prev?.lastSeenMs ?: 0L,
                    error = prev?.error,
                )
            }
            peers.forEach { peer ->
                if (paired.none { it.id == peer.id }) {
                    val prev = previous[peer.id]?.takeIf { !it.paired }
                    merged += LanLinkDeviceView(
                        id = peer.id,
                        name = peer.name,
                        platform = peer.platform,
                        address = peer.address,
                        port = peer.port,
                        paired = false,
                        linkEnabled = peer.linkEnabled,
                        online = false,
                        lastSeenMs = now,
                        error = prev?.error,
                    )
                }
            }
            previous.values.forEach { prev ->
                if (!prev.paired && merged.none { it.id == prev.id } && now - prev.lastSeenMs < 120_000L) {
                    merged += prev
                }
            }
            if (!lanLinkSettings.enabled) return
            linkDevices = merged
            persistDiscoveredAddresses(merged)
        } finally {
            linkScanning = false
        }
    }
}

/** 把扫描到的已配对设备地址写回持久化设置，避免重启后必须重新发现。 */
private fun FollowAppState.persistDiscoveredAddresses(views: List<LanLinkDeviceView>) {
    var changed = false
    val updated = lanLinkSettings.paired.map { entry ->
        val view = views.firstOrNull { it.id == entry.id } ?: return@map entry
        val address = view.address.takeIf { it.isNotBlank() } ?: return@map entry
        val port = view.port.takeIf { it > 0 } ?: return@map entry
        if (address == entry.lastAddress && port == entry.lastPort) return@map entry
        changed = true
        entry.copy(lastAddress = address, lastPort = port)
    }
    if (!changed) return
    lanLinkSettings = lanLinkSettings.copy(paired = updated)
    persistLanLinkSettings()
}

/** 轮询全部已配对设备的播放状态与歌单摘要。 */
internal suspend fun FollowAppState.pollPairedLinkDevices() {
    val settings = lanLinkSettings
    if (!settings.enabled) return
    val keys = settings.paired.associate { it.id to it.key }
    val targets = linkDevices.filter { view ->
        view.paired && view.address.isNotBlank() && view.port > 0 && keys[view.id] != null
    }
    if (targets.isEmpty()) return
    val selfId = lanPushDeviceInfo().id
    coroutineScope {
        targets.map { device ->
            async {
                val key = keys[device.id] ?: return@async
                val result = fetchLinkState(device.address, device.port, selfId, key)
                val remote = result.response
                withContext(Dispatchers.Main.immediate) {
                    if (!lanLinkSettings.enabled) return@withContext
                    updateLinkDevice(device.id) { view ->
                        if (remote != null) {
                            view.copy(
                                online = true,
                                playback = remote.playback,
                                playlists = remote.playlists,
                                lastSeenMs = nowMs(),
                                name = remote.deviceName.take(120).ifBlank { view.name },
                                platform = remote.platform.take(120).ifBlank { view.platform },
                                error = null,
                            )
                        } else {
                            val unauthorized = result.status == 401 ||
                                (result.status == 0 && view.error == LINK_ERROR_UNAUTHORIZED)
                            view.copy(
                                online = false,
                                error = if (unauthorized) LINK_ERROR_UNAUTHORIZED else null,
                            )
                        }
                    }
                }
            }
        }.awaitAll()
    }
}

private suspend fun fetchLinkState(
    address: String,
    port: Int,
    selfId: String,
    key: String,
): LinkFetchResult {
    val timestamp = currentLinkTimeMs()
    val auth = linkAuthHeaderValue(selfId, key, "GET", LAN_LINK_PATH_STATE, timestamp, "")
    val (status, body) = linkHttpCall("GET", linkUrl(address, port, LAN_LINK_PATH_STATE), "", auth)
    if (status !in 200..299) return LinkFetchResult(status, null)
    return LinkFetchResult(status, decodeLinkStateResponse(body))
}

/** 向局域网设备发起互联请求，本机生成 6 位配对码并显示给用户。 */
fun FollowAppState.requestLanLink(deviceId: String) {
    val device = linkDevices.firstOrNull { it.id == deviceId } ?: return
    if (device.paired) {
        notify("已与 ${device.name} 互联")
        return
    }
    if (!lanLinkSettings.enabled) {
        notify("请先开启局域网互联")
        return
    }
    if (!localNetworkPermissionGranted()) {
        lanPermissionGranted = false
        notify("需要授予本地网络访问权限才能发现和连接局域网设备")
        requestLanNetworkPermission()
        return
    }
    if (outgoingLinkRequest != null) {
        notify("已有等待对方确认的互联请求")
        return
    }
    if (!device.linkEnabled) {
        notify("${device.name} 未开启局域网互联")
        return
    }
    if (device.address.isBlank() || device.port <= 0) {
        notify("设备地址未知，请重新扫描")
        return
    }
    val targetId = device.id
    val targetName = device.name
    val targetPlatform = device.platform
    val address = device.address
    val port = device.port
    val requestId = linkRandomHex(8)
    val code = linkRandomPin(LAN_LINK_PIN_LENGTH)
    val selfId = lanPushDeviceInfo().id
    // 先记录等待中的请求再发 HTTP：对端可能在响应返回前就完成确认并回传 accept。
    outgoingLinkRequest = OutgoingLinkRequest(
        requestId = requestId,
        peerId = targetId,
        peerName = targetName,
        peerPlatform = targetPlatform,
        code = code,
        createdAtMs = nowMs(),
    )
    linkPairError = null
    startOutgoingLinkTimeout(requestId)
    scope.launch {
        val localPort = ensureLinkServerPort()
        if (localPort <= 0) {
            cancelOutgoingLinkRequest()
            notify("无法启动本机局域网服务，暂时不能发起互联")
            return@launch
        }
        val request = LinkPairRequest(
            requestId = requestId,
            fromId = selfId,
            fromName = lanStatus.deviceName.ifBlank { "Follow 设备" },
            fromPlatform = lanPlatformLabel(),
            fromPort = localPort,
            proof = linkPairProof(requestId, code, selfId, targetId),
        )
        val (status, _) = linkHttpCall(
            method = "POST",
            url = linkUrl(address, port, LAN_LINK_PATH_PAIR_REQUEST),
            body = encodeLinkPairRequest(request),
            authHeader = null,
        )
        if (status !in 200..299) {
            if (outgoingLinkRequest?.requestId == requestId) cancelOutgoingLinkRequest()
            val reason = when (status) {
                403 -> "对方未开启局域网互联"
                409 -> "对方已与本机互联"
                0 -> "无法连接设备，请确认双方处在同一局域网且应用在前台"
                else -> "对方返回 HTTP $status"
            }
            notify("向 $targetName 发起互联失败：$reason")
            return@launch
        }
        if (outgoingLinkRequest?.requestId == requestId) {
            notify("已向 $targetName 发出互联请求，请在对方设备输入配对码")
        }
    }
}

private suspend fun FollowAppState.ensureLinkServerPort(): Int {
    lanHost.serverPort?.takeIf { it > 0 }?.let { return it }
    return runCatching { lanHost.ensureMediaServer() }.getOrElse { error ->
        AppLog.warn("lan", "启动局域网互联服务失败：${error.message}")
        0
    }
}

private fun FollowAppState.startOutgoingLinkTimeout(requestId: String) {
    linkPairTimeoutJob?.cancel()
    linkPairTimeoutJob = scope.launch {
        delay(LAN_LINK_PAIR_TIMEOUT_MS)
        if (outgoingLinkRequest?.requestId == requestId) {
            outgoingLinkRequest = null
            notify("互联请求已超时，请重新发起")
        }
    }
}

/** 取消本机发起、尚未被对方确认的互联请求。 */
fun FollowAppState.cancelOutgoingLinkRequest() {
    linkPairTimeoutJob?.cancel()
    linkPairTimeoutJob = null
    outgoingLinkRequest = null
    linkPairError = null
}

/** 拒绝或关闭一条待输入的互联请求。 */
fun FollowAppState.cancelIncomingLinkRequest(requestId: String) {
    incomingLinkRequests = incomingLinkRequests.filterNot { it.requestId == requestId }
    linkPairError = null
}

/** 在互联面板输入配对码：校验通过后推导密钥并回传给发起方。 */
fun FollowAppState.submitIncomingLinkCode(requestId: String, input: String) {
    val request = incomingLinkRequests.firstOrNull { it.requestId == requestId } ?: return
    if (nowMs() - request.receivedAtMs > LAN_LINK_PAIR_TIMEOUT_MS) {
        incomingLinkRequests = incomingLinkRequests.filterNot { it.requestId == requestId }
        linkPairError = null
        notify("配对请求已过期，请让对方重新发起")
        return
    }
    val code = input.filter { it.isDigit() }
    if (code.length != LAN_LINK_PIN_LENGTH) {
        linkPairError = "请输入 6 位数字配对码"
        return
    }
    val selfId = lanPushDeviceInfo().id
    val expected = linkPairProof(requestId, code, request.fromId, selfId)
    if (!linkConstantTimeEquals(expected, request.proof)) {
        linkPairError = "配对码不正确，请核对对方设备上显示的配对码"
        return
    }
    val key = linkKeyFor(requestId, code, request.fromId, selfId)
    scope.launch {
        val localPort = ensureLinkServerPort()
        val accept = LinkPairAccept(
            requestId = requestId,
            fromId = selfId,
            fromName = lanStatus.deviceName.ifBlank { "Follow 设备" },
            fromPlatform = lanPlatformLabel(),
            fromPort = localPort,
            proof = linkPairAcceptProof(requestId, code, request.fromId, selfId),
        )
        val (status, _) = linkHttpCall(
            method = "POST",
            url = linkUrl(request.remoteAddress, request.fromPort, LAN_LINK_PATH_PAIR_ACCEPT),
            body = encodeLinkPairAccept(accept),
            authHeader = null,
        )
        if (status !in 200..299) {
            linkPairError = when (status) {
                0 -> "配对码正确，但无法联系发起方，请确认对方应用在前台后重试"
                409, 410 -> "配对请求已超时或已取消，请让对方重新发起"
                else -> "对方未接受配对（HTTP $status）"
            }
            return@launch
        }
        val paired = LanLinkPairedDevice(
            id = request.fromId,
            name = request.fromName.ifBlank { "Follow 设备" },
            platform = request.fromPlatform,
            key = key,
            lastAddress = request.remoteAddress,
            lastPort = request.fromPort,
            pairedAtMs = nowMs(),
        )
        incomingLinkRequests = incomingLinkRequests.filterNot { it.requestId == requestId }
        linkPairError = null
        savePairedDevice(paired)
        notify("已与 ${paired.name} 建立局域网互联")
    }
}

/** 解除与某台设备的互联并删除共享密钥。 */
fun FollowAppState.unpairLanLink(deviceId: String) {
    val target = lanLinkSettings.paired.firstOrNull { it.id == deviceId } ?: return
    lanLinkSettings = lanLinkSettings.copy(paired = lanLinkSettings.paired.filterNot { it.id == deviceId })
    persistLanLinkSettings()
    linkDevices = linkDevices.map { view ->
        if (view.id == deviceId) {
            view.copy(
                paired = false,
                online = false,
                playback = LinkPlayback(),
                playlists = emptyList(),
            )
        } else {
            view
        }
    }
    if (lanLinkSettings.paired.isEmpty()) linkPanelExpanded = false
    notify("已解除与 ${target.name} 的互联")
}

private fun FollowAppState.savePairedDevice(device: LanLinkPairedDevice) {
    val existing = lanLinkSettings.paired
    val updated = if (existing.any { it.id == device.id }) {
        existing.map { entry ->
            if (entry.id == device.id) device.copy(pairedAtMs = entry.pairedAtMs) else entry
        }
    } else {
        existing + device
    }
    lanLinkSettings = lanLinkSettings.copy(paired = updated)
    persistLanLinkSettings()
    val previous = linkDevices.firstOrNull { it.id == device.id }
    val view = LanLinkDeviceView(
        id = device.id,
        name = device.name,
        platform = device.platform,
        address = device.lastAddress.ifBlank { previous?.address.orEmpty() },
        port = device.lastPort.takeIf { it > 0 } ?: (previous?.port ?: 0),
        paired = true,
        linkEnabled = previous?.linkEnabled ?: true,
        online = true,
        playback = previous?.playback ?: LinkPlayback(),
        playlists = previous?.playlists ?: emptyList(),
        lastSeenMs = nowMs(),
        error = null,
    )
    linkDevices = if (previous == null) {
        linkDevices + view
    } else {
        linkDevices.map { if (it.id == device.id) view else it }
    }
}

// ------------------------------------------------------------------ 服务端入口

/** 内嵌服务收到的局域网互联请求统一入口。 */
internal suspend fun FollowAppState.handleLanLinkRequest(request: LanLinkHttpRequest): LanLinkHttpResponse {
    if (!lanLinkSettings.enabled) return linkError(403, "link_disabled")
    return when (request.path) {
        LAN_LINK_PATH_PAIR_REQUEST -> handleLinkPairRequest(request)
        LAN_LINK_PATH_PAIR_ACCEPT -> handleLinkPairAccept(request)
        LAN_LINK_PATH_STATE, LAN_LINK_PATH_COMMAND, LAN_LINK_PATH_PUSH, LAN_LINK_PATH_PLAYLIST ->
            handleAuthenticatedLink(request)
        else -> linkError(404, "not_found")
    }
}

private suspend fun FollowAppState.handleLinkPairRequest(request: LanLinkHttpRequest): LanLinkHttpResponse {
    if (request.body.length > LAN_LINK_MAX_BODY_BYTES) return linkError(413, "payload_too_large")
    val payload = decodeLinkPairRequest(request.body) ?: return linkError(400, "invalid_request")
    val selfId = lanPushDeviceInfo().id
    if (payload.fromId == selfId) return linkError(400, "self_pair")
    return withContext(Dispatchers.Main.immediate) {
        if (lanLinkSettings.paired.any { it.id == payload.fromId }) {
            return@withContext linkError(409, "already_paired")
        }
        val incoming = IncomingLinkRequest(
            requestId = payload.requestId,
            fromId = payload.fromId,
            fromName = payload.fromName.ifBlank { "Follow 设备" },
            fromPlatform = payload.fromPlatform,
            fromPort = payload.fromPort,
            remoteAddress = request.remoteAddress,
            proof = payload.proof,
            receivedAtMs = nowMs(),
        )
        incomingLinkRequests = (
            incomingLinkRequests.filter { nowMs() - it.receivedAtMs <= LAN_LINK_PAIR_TIMEOUT_MS }
                .filterNot { it.requestId == incoming.requestId } + incoming
            ).takeLast(MAX_PENDING_LINK_REQUESTS)
        linkPairError = null
        AppLog.info("lan", "收到互联请求：${incoming.fromName}（${request.remoteAddress}）")
        notify("收到 ${incoming.fromName} 的互联请求，请输入配对码")
        val requestId = incoming.requestId
        scope.launch {
            delay(LAN_LINK_PAIR_TIMEOUT_MS)
            if (incomingLinkRequests.any { it.requestId == requestId }) {
                incomingLinkRequests = incomingLinkRequests.filterNot { it.requestId == requestId }
                linkPairError = null
            }
        }
        linkOk()
    }
}

private suspend fun FollowAppState.handleLinkPairAccept(request: LanLinkHttpRequest): LanLinkHttpResponse {
    val accept = decodeLinkPairAccept(request.body) ?: return linkError(400, "invalid_request")
    return withContext(Dispatchers.Main.immediate) {
        val pending = outgoingLinkRequest
        if (pending == null) return@withContext linkError(410, "no_pending_request")
        if (pending.requestId != accept.requestId || pending.peerId != accept.fromId) {
            return@withContext linkError(409, "no_pending_request")
        }
        val selfId = lanPushDeviceInfo().id
        val expectedProof = linkPairAcceptProof(accept.requestId, pending.code, selfId, accept.fromId)
        if (!linkConstantTimeEquals(expectedProof, accept.proof)) {
            return@withContext linkError(401, "invalid_proof")
        }
        val paired = LanLinkPairedDevice(
            id = accept.fromId,
            name = accept.fromName.ifBlank { pending.peerName.ifBlank { "Follow 设备" } },
            platform = accept.fromPlatform.ifBlank { pending.peerPlatform },
            key = linkKeyFor(accept.requestId, pending.code, selfId, accept.fromId),
            lastAddress = request.remoteAddress,
            lastPort = accept.fromPort,
            pairedAtMs = nowMs(),
        )
        linkPairTimeoutJob?.cancel()
        linkPairTimeoutJob = null
        outgoingLinkRequest = null
        linkPairError = null
        savePairedDevice(paired)
        notify("已与 ${paired.name} 建立局域网互联")
        linkOk()
    }
}

private suspend fun FollowAppState.handleAuthenticatedLink(request: LanLinkHttpRequest): LanLinkHttpResponse {
    val headerValue = request.headers[LAN_LINK_AUTH_HEADER]
    val parsed = parseLinkAuthHeader(headerValue) ?: return linkError(401, "unauthorized")
    val paired = lanLinkSettings.paired.firstOrNull { it.id == parsed.deviceId }
        ?: return linkError(401, "unauthorized")
    val verified = verifyLinkAuth(
        keyHex = paired.key,
        method = request.method,
        path = request.path,
        headerValue = headerValue,
        body = request.body,
        nowMs = currentLinkTimeMs(),
    ) ?: return linkError(401, "unauthorized")
    if (verified.deviceId != paired.id) return linkError(401, "unauthorized")
    return when (request.path) {
        LAN_LINK_PATH_STATE -> withContext(Dispatchers.Main.immediate) {
            linkOk(encodeLinkStateResponse(buildLinkStateResponse()))
        }

        LAN_LINK_PATH_COMMAND -> {
            val command = decodeLinkCommand(request.body) ?: return linkError(400, "invalid_command")
            withContext(Dispatchers.Main.immediate) {
                AppLog.info("lan", "收到互联控制指令：${command.type}（来自 ${paired.name}）")
                applyLinkCommand(command)
                linkOk()
            }
        }

        LAN_LINK_PATH_PUSH -> {
            val envelope = decodeLinkPushEnvelope(request.body) ?: return linkError(400, "invalid_payload")
            val payload = envelope.payload
            if (payload.items.isEmpty() || payload.items.size > LAN_PUSH_MAX_TRACKS) {
                return linkError(400, "invalid_payload")
            }
            if (decodeLanPushPayload(encodeLanPushPayload(payload)) == null) {
                return linkError(400, "invalid_payload")
            }
            withContext(Dispatchers.Main.immediate) {
                applyRemoteLinkPush(payload, paired.name.ifBlank { request.remoteAddress })
                linkOk()
            }
        }

        LAN_LINK_PATH_PLAYLIST -> {
            val playlistRequest = decodeLinkPlaylistRequest(request.body) ?: return linkError(400, "invalid_request")
            withContext(Dispatchers.Main.immediate) {
                val playlist = playlistById(playlistRequest.playlistId)
                    ?: return@withContext linkError(404, "playlist_not_found")
                val summary = linkPlaylistSummaries(
                    playlists = listOf(playlist),
                    tracksById = trackIndex(),
                    maxPlaylists = 1,
                    includeTracks = true,
                ).firstOrNull() ?: return@withContext linkError(404, "playlist_not_found")
                linkOk(encodeLinkPlaylistResponse(LinkPlaylistResponse(playlist = summary)))
            }
        }

        else -> linkError(404, "not_found")
    }
}

private fun FollowAppState.buildLinkStateResponse(): LinkStateResponse {
    val info = lanPushDeviceInfo()
    return LinkStateResponse(
        deviceId = info.id,
        deviceName = info.name,
        platform = info.platform,
        playback = currentLinkPlayback(),
        playlists = linkPlaylistSummaries(
            playlists = library.playlists,
            tracksById = trackIndex(),
            includeTracks = false,
        ),
        updatedAtMs = nowMs(),
    )
}

private fun FollowAppState.currentLinkPlayback(): LinkPlayback {
    val current = playback.value
    val track = trackById(current.trackId)
    val progress = Playback.controller.progress.value
    return LinkPlayback(
        trackId = current.trackId.orEmpty(),
        title = track?.title ?: current.title,
        artist = track?.displayArtist ?: current.artist,
        album = track?.album.orEmpty(),
        coverUrl = track?.coverUrl ?: current.coverUrl,
        pageUrl = track?.pageUrl.orEmpty(),
        bvid = track?.bvid,
        isPlaying = current.isPlaying,
        positionMs = progress.positionMs.coerceAtLeast(0L),
        durationMs = current.durationMs.takeIf { it > 0 } ?: (track?.durationMs ?: 0L),
        queueCount = playContext.size,
        repeatMode = current.repeatMode.name,
    )
}

private fun FollowAppState.applyLinkCommand(command: LinkCommand) {
    when (command.type) {
        LinkCommandType.TOGGLE -> Playback.controller.togglePlayPause()
        LinkCommandType.PLAY -> if (!playback.value.isPlaying) Playback.controller.togglePlayPause()
        LinkCommandType.PAUSE -> if (playback.value.isPlaying) Playback.controller.togglePlayPause()
        LinkCommandType.NEXT -> Playback.controller.next()
        LinkCommandType.PREVIOUS -> Playback.controller.previous()
        LinkCommandType.CYCLE_REPEAT -> Playback.controller.cycleRepeatMode()
        LinkCommandType.SEEK -> {
            val duration = playback.value.durationMs
            val position = command.positionMs.coerceAtLeast(0L)
                .let { if (duration > 0) it.coerceAtMost(duration) else it }
            Playback.controller.seekTo(position)
        }
        LinkCommandType.PLAY_PLAYLIST -> playlistById(command.playlistId)?.let { playPlaylist(it) }
        LinkCommandType.PLAY_TRACK -> trackById(command.trackId)?.let { play(it) }
        LinkCommandType.HANDOFF -> applyLinkHandoff(command.handoff)
    }
}

private fun FollowAppState.applyLinkHandoff(remote: LinkPlayback?) {
    if (remote == null || !remote.hasTrack) return
    val remoteTitle = normalizeMatchText(remote.title)
    val remoteArtist = normalizeMatchText(remote.artist)
    fun matches(track: dev.follow.music.core.Track): Boolean {
        if (!remote.bvid.isNullOrBlank() && track.bvid == remote.bvid) return true
        if (remote.pageUrl.isNotBlank() && track.pageUrl == remote.pageUrl) return true
        return normalizeMatchText(track.title) == remoteTitle &&
            (remoteArtist.isEmpty() || normalizeMatchText(track.artist) == remoteArtist)
    }
    val existing = library.tracks.firstOrNull(::matches)
    val track = existing ?: run {
        val payload = LanPushPayload(
            senderName = "互联设备",
            tracks = listOf(
                LanPushTrack(
                    title = remote.title.take(300),
                    artist = remote.artist.take(300),
                    album = remote.album.take(300),
                    pageUrl = remote.pageUrl.take(2048),
                    bvid = remote.bvid?.take(200),
                ),
            ),
        )
        if (decodeLanPushPayload(encodeLanPushPayload(payload)) == null) {
            notify("无法接管对方的播放：曲目信息不合法")
            return
        }
        val result = applyLanPushToLibrary(
            payload = payload,
            existingTracks = library.tracks,
            existingPlaylists = library.playlists,
            nowMs = nowMs(),
            idSeed = "handoff-${nowMs()}",
        )
        if (result.newTracks.isNotEmpty()) {
            library = library.copy(tracks = library.tracks + result.newTracks)
            persistLibrary()
            refreshStats()
        }
        result.newTracks.firstOrNull() ?: library.tracks.lastOrNull(::matches)
    }
    if (track == null) {
        notify("无法接管对方的播放：曲目不在本机曲库")
        return
    }
    if (track.pendingSource) {
        notify("无法接管播放：本机缺少 ${track.title} 的音频源")
        return
    }
    playFromRemote(track, remote.positionMs)
    notify("已接管 ${track.title} 的播放")
}

private fun FollowAppState.applyRemoteLinkPush(payload: LanPushPayload, senderName: String) {
    val result = applyLanPushToLibrary(
        payload = payload,
        existingTracks = library.tracks,
        existingPlaylists = library.playlists,
        nowMs = nowMs(),
        idSeed = "${nowMs()}-${library.tracks.size}",
    )
    if (result.newTracks.isNotEmpty() || result.newPlaylists.isNotEmpty()) {
        library = library.copy(
            tracks = library.tracks + result.newTracks,
            playlists = library.playlists + result.newPlaylists,
        )
        persistLibrary()
        refreshStats()
    }
    val playlist = result.newPlaylists.firstOrNull()
    val summary = when {
        playlist != null -> "歌单《${playlist.name}》"
        result.newTracks.isNotEmpty() -> "${result.newTracks.size} 首曲目"
        else -> "曲目"
    }
    AppLog.info(
        "lan",
        "互联推送已接收：$senderName，新增 ${result.newTracks.size} 首，复用 ${result.reusedExistingCount} 首",
    )
    notify("已接收 $senderName 推送的$summary")
}

// ------------------------------------------------------------------ 客户端动作

// 远端指令与会话推送都走签名请求，失败只提示不改本地数据
// agents see: .agents/memories/codes/state-FollowLinkActions.md#远端指令与推送

/** 控制已配对设备：播放/暂停切换。 */
fun FollowAppState.linkTogglePlayback(deviceId: String) {
    sendLinkCommand(deviceId, LinkCommand(type = LinkCommandType.TOGGLE))
}

/** 控制已配对设备开始或暂停播放。 */
fun FollowAppState.linkTogglePlaybackTo(deviceId: String, play: Boolean) {
    sendLinkCommand(deviceId, LinkCommand(type = if (play) LinkCommandType.PLAY else LinkCommandType.PAUSE))
}

fun FollowAppState.linkNext(deviceId: String) {
    sendLinkCommand(deviceId, LinkCommand(type = LinkCommandType.NEXT))
}

fun FollowAppState.linkPrevious(deviceId: String) {
    sendLinkCommand(deviceId, LinkCommand(type = LinkCommandType.PREVIOUS))
}

fun FollowAppState.linkSeek(deviceId: String, positionMs: Long) {
    sendLinkCommand(deviceId, LinkCommand(type = LinkCommandType.SEEK, positionMs = positionMs))
}

fun FollowAppState.linkCycleRepeat(deviceId: String) {
    sendLinkCommand(deviceId, LinkCommand(type = LinkCommandType.CYCLE_REPEAT))
}

/** 让已配对设备播放它自己的某张歌单。 */
fun FollowAppState.linkPlayPlaylist(deviceId: String, playlistId: String) {
    sendLinkCommand(deviceId, LinkCommand(type = LinkCommandType.PLAY_PLAYLIST, playlistId = playlistId))
}

/** 让已配对设备播放它自己的某首曲目。 */
fun FollowAppState.linkPlayTrack(deviceId: String, trackId: String) {
    sendLinkCommand(deviceId, LinkCommand(type = LinkCommandType.PLAY_TRACK, trackId = trackId))
}

/** 把本机正在播放的曲目信息推送到已配对设备。 */
fun FollowAppState.linkPushCurrentTrack(deviceId: String) {
    val currentId = pendingTrackId ?: playback.value.trackId
    val track = trackById(currentId)
    if (track == null) {
        notify("本机没有正在播放的曲目")
        return
    }
    val payload = LanPushPayload(
        senderName = lanStatus.deviceName.ifBlank { "Follow 设备" },
        tracks = listOf(
            LanPushTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                pageUrl = track.pageUrl,
                bvid = track.bvid,
            ),
        ),
    )
    sendLinkPush(deviceId, payload, track.title)
}

/** 把本机歌单推送到已配对设备，对方直接写入曲库与歌单。 */
fun FollowAppState.linkPushPlaylist(deviceId: String, playlistId: String) {
    val playlist = playlistById(playlistId) ?: return
    val payload = lanPushPayloadOfPlaylist(
        playlist = playlist,
        tracksById = library.tracks.associateBy { it.id },
        senderName = lanStatus.deviceName.ifBlank { "Follow 设备" },
    )
    if (payload.items.isEmpty()) {
        notify("歌单里没有可推送的曲目")
        return
    }
    sendLinkPush(deviceId, payload, "歌单《${playlist.name}》")
}

/** 从已配对设备拉取歌单到本机曲库，新增不存在的曲目并新建歌单。 */
fun FollowAppState.linkPullPlaylist(deviceId: String, playlistId: String) {
    val device = linkDevices.firstOrNull { it.id == deviceId } ?: return
    val paired = lanLinkSettings.paired.firstOrNull { it.id == deviceId } ?: return
    if (!device.online || device.address.isBlank() || device.port <= 0) {
        notify(linkOfflineReason(device))
        return
    }
    val selfId = lanPushDeviceInfo().id
    val body = encodeLinkPlaylistRequest(LinkPlaylistRequest(playlistId = playlistId))
    scope.launch {
        val auth = linkAuthHeaderValue(
            deviceId = selfId,
            keyHex = paired.key,
            method = "POST",
            path = LAN_LINK_PATH_PLAYLIST,
            timestampMs = currentLinkTimeMs(),
            body = body,
        )
        val (status, text) = linkHttpCall(
            method = "POST",
            url = linkUrl(device.address, device.port, LAN_LINK_PATH_PLAYLIST),
            body = body,
            authHeader = auth,
        )
        if (status !in 200..299) {
            notify("从 ${device.name} 拉取歌单失败：${linkFailureReason(status)}")
            return@launch
        }
        val summary = decodeLinkPlaylistResponse(text)?.playlist
        if (summary == null) {
            notify("对方返回的歌单内容无法解析")
            return@launch
        }
        if (summary.tracks.isEmpty()) {
            notify("歌单《${summary.name}》没有曲目")
            return@launch
        }
        val payload = LanPushPayload(
            senderName = device.name,
            playlist = LanPushPlaylist(
                name = summary.name,
                description = summary.description,
                tracks = summary.tracks,
            ),
        )
        val result = applyLanPushToLibrary(
            payload = payload,
            existingTracks = library.tracks,
            existingPlaylists = library.playlists,
            nowMs = nowMs(),
            idSeed = "link-${nowMs()}-${library.tracks.size}",
        )
        if (result.newTracks.isNotEmpty() || result.newPlaylists.isNotEmpty()) {
            library = library.copy(
                tracks = library.tracks + result.newTracks,
                playlists = library.playlists + result.newPlaylists,
            )
            persistLibrary()
            refreshStats()
        }
        notify(
            "已从 ${device.name} 拉取歌单《${summary.name}》：新增 ${result.newTracks.size} 首，" +
                "复用 ${result.reusedExistingCount} 首",
        )
    }
}

/** 把本机当前播放交给已配对设备继续，并在成功后暂停本机。 */
fun FollowAppState.linkHandoffTo(deviceId: String) {
    val currentId = pendingTrackId ?: playback.value.trackId
    val track = trackById(currentId)
    if (track == null) {
        notify("本机没有正在播放的曲目")
        return
    }
    if (track.isLocal) {
        notify("本地音频无法转移到其他设备")
        return
    }
    if (track.pendingSource) {
        notify("当前曲目缺少音频源，无法转移")
        return
    }
    val device = linkDevices.firstOrNull { it.id == deviceId } ?: return
    val command = LinkCommand(type = LinkCommandType.HANDOFF, handoff = currentLinkPlayback())
    sendLinkCommand(deviceId, command) {
        if (playback.value.isPlaying) Playback.controller.togglePlayPause()
        notify("已把当前播放交给 ${device.name}")
    }
}

/** 暂停全部在线互联设备，用于多设备群控。 */
fun FollowAppState.linkPauseAllDevices() {
    linkDevices.filter { it.paired && it.online }.forEach { linkTogglePlaybackTo(it.id, false) }
}

/** 继续全部在线互联设备的播放。 */
fun FollowAppState.linkResumeAllDevices() {
    linkDevices.filter { it.paired && it.online }.forEach { linkTogglePlaybackTo(it.id, true) }
}

private fun FollowAppState.sendLinkCommand(
    deviceId: String,
    command: LinkCommand,
    onSuccess: (() -> Unit)? = null,
) {
    val device = linkDevices.firstOrNull { it.id == deviceId } ?: return
    val paired = lanLinkSettings.paired.firstOrNull { it.id == deviceId } ?: return
    if (!device.online || device.address.isBlank() || device.port <= 0) {
        notify(linkOfflineReason(device))
        return
    }
    val selfId = lanPushDeviceInfo().id
    val body = encodeLinkCommand(command)
    scope.launch {
        val auth = linkAuthHeaderValue(
            deviceId = selfId,
            keyHex = paired.key,
            method = "POST",
            path = LAN_LINK_PATH_COMMAND,
            timestampMs = currentLinkTimeMs(),
            body = body,
        )
        val (status, _) = linkHttpCall(
            method = "POST",
            url = linkUrl(device.address, device.port, LAN_LINK_PATH_COMMAND),
            body = body,
            authHeader = auth,
        )
        if (status !in 200..299) {
            updateLinkDevice(deviceId) {
                it.copy(
                    online = false,
                    error = if (status == 401) LINK_ERROR_UNAUTHORIZED else it.error,
                )
            }
            notify("控制 ${device.name} 失败：${linkFailureReason(status)}")
            return@launch
        }
        refreshDeviceState(device.id, device.address, device.port, paired.key, selfId)
        onSuccess?.invoke()
    }
}

private fun FollowAppState.sendLinkPush(
    deviceId: String,
    payload: LanPushPayload,
    label: String,
) {
    val device = linkDevices.firstOrNull { it.id == deviceId } ?: return
    val paired = lanLinkSettings.paired.firstOrNull { it.id == deviceId } ?: return
    if (!device.online || device.address.isBlank() || device.port <= 0) {
        notify(linkOfflineReason(device))
        return
    }
    val selfId = lanPushDeviceInfo().id
    val body = encodeLinkPushEnvelope(LinkPushEnvelope(payload = payload))
    scope.launch {
        val auth = linkAuthHeaderValue(
            deviceId = selfId,
            keyHex = paired.key,
            method = "POST",
            path = LAN_LINK_PATH_PUSH,
            timestampMs = currentLinkTimeMs(),
            body = body,
        )
        val (status, _) = linkHttpCall(
            method = "POST",
            url = linkUrl(device.address, device.port, LAN_LINK_PATH_PUSH),
            body = body,
            authHeader = auth,
        )
        if (status !in 200..299) {
            notify("推送到 ${device.name} 失败：${linkFailureReason(status)}")
            return@launch
        }
        AppLog.info("lan", "互联推送成功：${device.name} / $label")
        notify("已推送到 ${device.name}：$label")
    }
}

private suspend fun FollowAppState.refreshDeviceState(
    deviceId: String,
    address: String,
    port: Int,
    key: String,
    selfId: String,
) {
    val result = fetchLinkState(address, port, selfId, key)
    val remote = result.response ?: return
    updateLinkDevice(deviceId) { view ->
        view.copy(
            online = true,
            playback = remote.playback,
            playlists = remote.playlists,
            lastSeenMs = nowMs(),
            name = remote.deviceName.take(120).ifBlank { view.name },
            platform = remote.platform.take(120).ifBlank { view.platform },
            error = null,
        )
    }
}

private fun linkFailureReason(status: Int): String = when (status) {
    0 -> "无法连接设备"
    401 -> "互联密钥已失效，请解除互联后重新配对"
    403 -> "对方未开启局域网互联"
    404 -> "对方版本不支持该操作"
    410 -> "配对请求已超时，请重新发起"
    else -> "对方返回 HTTP $status"
}

private fun linkUrl(address: String, port: Int, path: String): String {
    val host = if (address.contains(':') && !address.startsWith("[")) "[$address]" else address
    return "http://$host:$port$path"
}

private fun linkOfflineReason(device: LanLinkDeviceView): String =
    if (device.error == LINK_ERROR_UNAUTHORIZED) {
        "${device.name} 已不再信任本机，请解除互联后重新配对"
    } else {
        "${device.name} 当前离线"
    }

private fun currentLinkTimeMs(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/** 发送一次互联 HTTP 请求；超时或网络错误时返回状态码 0。 */
private suspend fun linkHttpCall(
    method: String,
    url: String,
    body: String,
    authHeader: String?,
): Pair<Int, String> {
    val callResult = withTimeoutOrNull(LINK_HTTP_TIMEOUT_MS) {
        try {
            val response = if (method == "GET") {
                FollowHttp.get(url) {
                    if (authHeader != null) header(LAN_LINK_AUTH_HEADER, authHeader)
                }
            } else {
                FollowHttp.post(url) {
                    if (authHeader != null) header(LAN_LINK_AUTH_HEADER, authHeader)
                    contentType(ContentType.Application.Json)
                    setBody(TextContent(body, ContentType.Application.Json))
                }
            }
            response.status.value to response.bodyAsText()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            0 to ""
        }
    }
    return callResult ?: (0 to "")
}
