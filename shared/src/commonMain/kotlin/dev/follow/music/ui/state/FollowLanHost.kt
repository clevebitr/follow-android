package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.FollowLanDeviceInfo
import dev.follow.music.core.LAN_PUSH_PROTOCOL_VERSION
import dev.follow.music.core.Track
import dev.follow.music.data.AudioCache
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.lan.DlnaMediaRegistry
import dev.follow.music.lan.LanDiscovery
import dev.follow.music.lan.LanMediaResponse
import dev.follow.music.lan.LanPushServer
import dev.follow.music.lan.createLanDiscovery
import dev.follow.music.lan.dlnaContentTypeFor
import dev.follow.music.lan.lanDeviceName
import dev.follow.music.lan.lanPlatformLabel
import dev.follow.music.lan.openLocalMediaResponse
import dev.follow.music.net.openRemoteLanStream
import dev.follow.music.platform.LanMediaFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 局域网服务宿主：管理内嵌 HTTP 服务、mDNS 广告与 DLNA 媒体令牌表。
 *
 * 推送接收或互联任一开启且应用位于前台时启动 HTTP 服务并注册 mDNS；关闭或退到后台时全部停止。
 * DLNA 投送与互联配对按需启动内嵌服务，令牌只在本次前台会话内有效。
 */
// 服务只在前台运行，退后台时清理媒体令牌
// agents see: .agents/memories/codes/state-FollowLanActions.md#前台生命周期与开关
internal class FollowLanHost(private val state: FollowAppState) {

    private val discovery: LanDiscovery = createLanDiscovery()
    private val registry = DlnaMediaRegistry()
    private val mutex = Mutex()
    private var advertising = false
    private var advertisedInfo: FollowLanDeviceInfo? = null

    val server = LanPushServer(
        deviceInfo = { state.lanPushDeviceInfo() },
        canReceive = { state.lanPushSettings.receiveEnabled },
        onPush = { payload, remoteAddress ->
            withContext(Dispatchers.Main.immediate) {
                state.receiveLanPush(payload, remoteAddress)
            }
        },
        openMedia = { token, rangeHeader -> state.openDlnaMedia(token, rangeHeader) },
        linkHandler = { request -> state.handleLanLinkRequest(request) },
    )

    val localAddress: String?
        get() = discovery.localAddress()

    val serverPort: Int?
        get() = server.port.takeIf { it > 0 }

    /** 按当前前台、推送接收开关与互联开关同步服务状态；多次调用按最新状态结算。 */
    suspend fun sync(desired: () -> LanDesiredState) = mutex.withLock {
        val target = desired()
        if (!target.foreground || !target.permissionGranted ||
            (!target.receiveEnabled && !target.linkEnabled)
        ) {
            stopLocked()
            state.updateLanStatus(running = false, advertising = false, port = null, error = null)
            return@withLock
        }
        val port = try {
            startServerLocked()
        } catch (error: Throwable) {
            AppLog.error("lan", "启动局域网服务失败", error)
            stopLocked()
            state.updateLanStatus(
                running = false,
                advertising = false,
                port = null,
                error = error.message ?: "局域网服务启动失败",
            )
            return@withLock
        }
        try {
            val info = state.lanPushDeviceInfo()
            if (!advertising || advertisedInfo != info) {
                discovery.advertise(info, port)
                advertising = true
                advertisedInfo = info
            }
        } catch (error: Throwable) {
            AppLog.warn("lan", "注册局域网服务失败：${error.message}")
            stopLocked()
            state.updateLanStatus(
                running = false,
                advertising = false,
                port = null,
                error = "注册局域网服务失败：${error.message ?: "未知原因"}",
            )
            return@withLock
        }
        AppLog.info("lan", "局域网服务已启动：端口 $port，mDNS 已注册")
        state.updateLanStatus(running = true, advertising = true, port = port, error = null)
    }

    /** DLNA 投送与互联配对前按需启动内嵌服务；不注册 mDNS，不打开接收入口。 */
    suspend fun ensureServer(): Int = mutex.withLock {
        try {
            val port = startServerLocked()
            state.updateLanStatus(running = true, advertising = advertising, port = port, error = null)
            return port
        } catch (error: Throwable) {
            AppLog.error("lan", "按需启动局域网服务失败", error)
            state.updateLanStatus(
                running = false,
                advertising = advertising,
                port = null,
                error = error.message ?: "局域网服务启动失败",
            )
            throw error
        }
    }

    private suspend fun startServerLocked(): Int {
        val current = serverPort
        if (current != null) return current
        return server.start()
    }

    private suspend fun stopLocked() {
        // JmDNS 注销与 Ktor 停服都是阻塞调用，必须离开主线程，否则前后台切换会卡顿。
        withContext(Dispatchers.IO) {
            stopAdvertisingBlocking()
            server.stop()
        }
        registry.clear()
    }

    /** 只能在后台线程或关停阶段调用，其余路径使用 [stopLocked]。 */
    private fun stopAdvertisingBlocking() {
        if (!advertising) return
        runCatching { discovery.stopAdvertising() }
        advertising = false
        advertisedInfo = null
    }

    /** 关停阶段在后台线程关闭广告与 HTTP 服务；不清理数据库或更新界面状态。 */
    fun stopImmediately() {
        stopAdvertisingBlocking()
        server.stop()
    }

    suspend fun registerMedia(trackId: String): String = registry.register(trackId)

    suspend fun lookupMedia(token: String): String? = registry.lookup(token)

    suspend fun discoverFollowDevices(timeoutMs: Long, selfId: String) =
        discovery.discoverFollowDevices(timeoutMs, selfId)

    suspend fun discoverDlnaRenderers(timeoutMs: Long) =
        discovery.discoverDlnaRenderers(timeoutMs)
}

/** 宿主启动条件快照：前台且推送接收或局域网互联任一开启时运行。 */
internal data class LanDesiredState(
    val foreground: Boolean,
    val receiveEnabled: Boolean,
    val linkEnabled: Boolean,
    val permissionGranted: Boolean = true,
)

internal fun FollowAppState.lanPushDeviceInfo(): FollowLanDeviceInfo = FollowLanDeviceInfo(
    id = lanPushSettings.deviceId.ifBlank { "follow-device" },
    name = lanDeviceName(),
    platform = lanPlatformLabel(),
    protocolVersion = LAN_PUSH_PROTOCOL_VERSION,
    linkEnabled = lanLinkSettings.enabled,
)

/** 更新设置页展示的服务状态；设备名与网卡地址在后台线程解析，避免主线程阻塞。 */
internal suspend fun FollowAppState.updateLanStatus(
    running: Boolean,
    advertising: Boolean,
    port: Int?,
    error: String?,
) {
    val deviceName = withContext(Dispatchers.IO) { lanDeviceName() }
    val address = withContext(Dispatchers.IO) { lanHost.localAddress }
    lanStatus = LanHostStatus(
        running = running,
        advertising = advertising,
        port = port,
        deviceName = deviceName,
        localAddress = address,
        error = error,
    )
}

/**
 * 为 DLNA 渲染器打开代理媒体流。
 *
 * 优先使用本地音频文件与音频缓存；在线曲目解析出直链后转发 Range 请求。
 * 主线程只读取 Compose 状态，音频缓存索引与直链缓存的 SQLite 访问放到 IO 线程。
 */
internal suspend fun FollowAppState.openDlnaMedia(
    token: String,
    rangeHeader: String?,
): LanMediaResponse? {
    val snapshot = withContext(Dispatchers.Main.immediate) {
        val trackId = lanHost.lookupMedia(token) ?: return@withContext null
        val track = trackById(trackId) ?: return@withContext null
        DlnaTrackSnapshot(track = track, resolvedUrl = resolved[track.id]?.audioUrl)
    } ?: return null

    val track = snapshot.track
    if (track.isLocal) {
        val localSource = track.localAudioUri?.takeIf { it.isNotBlank() } ?: return null
        val contentType = LanMediaFiles.contentType(localSource) ?: dlnaContentTypeFor(track)
        return openLocalMediaResponse(localSource, contentType, rangeHeader)
    }

    val cachedSource = withContext(Dispatchers.IO) { AudioCache.cachedUri(track.id) }
    if (cachedSource != null) {
        val local = openLocalMediaResponse(cachedSource, dlnaContentTypeFor(track), rangeHeader)
        if (local != null) return local
    }
    if (track.pendingSource) return null
    val knownAudioUrl = snapshot.resolvedUrl
        ?: withContext(Dispatchers.IO) { AudioSourceStore.loadUrl(track.id) }
    return openRemoteLanStream(track, rangeHeader, knownAudioUrl)
}

private data class DlnaTrackSnapshot(
    val track: Track,
    val resolvedUrl: String?,
)
