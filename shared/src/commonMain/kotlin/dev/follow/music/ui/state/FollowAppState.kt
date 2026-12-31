package dev.follow.music.ui.state

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.follow.music.core.AppLog
import dev.follow.music.core.BilibiliAccount
import dev.follow.music.core.BilibiliSession
import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.LyricDocument
import dev.follow.music.core.PlaySource
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.QueueMode
import dev.follow.music.core.defaultStatsLayout
import dev.follow.music.core.Track
import dev.follow.music.core.listeningStats
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.MusicRhythm
import dev.follow.music.data.AudioProcessingRuntime
import dev.follow.music.data.LanLinkSettings
import dev.follow.music.data.LanPushSettings
import dev.follow.music.data.LibraryState
import dev.follow.music.data.LibraryStore
import dev.follow.music.lan.lanDeviceName
import dev.follow.music.lyrics.LyricsRepository
import dev.follow.music.net.FollowHttp
import dev.follow.music.platform.BackupArchive
import dev.follow.music.platform.localNetworkPermissionGranted
import dev.follow.music.player.Playback
import dev.follow.music.player.PlaybackState
import dev.follow.music.platform.deleteLocalCover
import dev.follow.music.ui.theme.AppearanceSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private data class LibraryPersistRequest(val revision: Long, val snapshot: LibraryState)

/**
 * 进程级界面状态。
 *
 * 分享进入、通知点击和桌面启动可能各自创建 Activity 实例。
 * 若状态跟随 Activity，其他实例无法看到新加入的曲目，后结束的实例还会用旧数据覆盖磁盘上的曲库。
 * 因此状态保存在进程级单例中，与 Activity 生命周期解耦。
 */
object AppState {
    private var instance: FollowAppState? = null

    /** 在界面创建前开始读取启动数据，让首帧组合直接拿到曲库与设置。 */
    fun preload() = StartupPreload.start()

    fun get(): FollowAppState = instance ?: FollowAppState().also { instance = it }

    /** 退出前在后台线程停止局域网服务；尚未创建状态时直接跳过。 */
    fun stopLanIfCreated() {
        instance?.lanHost?.stopImmediately()
    }
}

// 续播位置只在用户主动暂停时记录
// agents see: .agents/memories/codes/state-FollowAppState.md#续播位置与播放上下文
/**
 * 应用界面状态的管理类。
 *
 * 负责链接导入、播放调度、歌词获取、曲目信息维护、歌单与缓存管理。
 * 音频直链只保留在内存中，重启后按需重新解析；磁盘只保存元数据、歌词与进度。
 */
@Stable
class FollowAppState(
    internal val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {

    internal val lyricsRepository = LyricsRepository()

    internal val resolved = mutableMapOf<String, PlayableTrack>()
    internal val subtitleUrls = mutableMapOf<String, String?>()
    internal val prepared = mutableSetOf<String>()
    /** 正在请求音乐标签的曲目，避免播放与导入同时触发重复请求。 */
    internal val metadataFetching = mutableSetOf<String>()

    // 曲库只读索引：trackById 在播放和浮层绘制中会被反复调用，
    // 按 tracks 引用缓存映射，避免每次线性扫描整个曲库；仅在曲库变更时重建。
    private var indexedTracks: List<Track>? = null
    private var tracksById: Map<String, Track> = emptyMap()

    /**
     * 曲库保存请求队列。频繁操作（选歌、切歌、记录播放）只提交最新快照，
     * 序列化和写入文件由后台单协程顺序执行，避免占用主线程导致掉帧。
     * 队列容量为 1，只保留最后一份快照，连续操作不会堆积写入请求。
     */
    private val persistRequests = Channel<LibraryPersistRequest>(Channel.CONFLATED)
    private val libraryWriteLock = Mutex()

    /** 每次保存请求递增。消费时据此跳过旧快照，清空曲库也用它作废排队中的旧写入。 */
    @Volatile
    private var libraryRevision: Long = 0L

    /** 当前播放上下文中的曲目顺序，决定下一首预解析哪首曲目。 */
    // 必须是 Compose 状态：拖动排序每次移动都要立即反映到队列列表，
    // 否则松手前列表顺序不变，行位置与数据不一致会出现跳动。
    internal var playContext by mutableStateOf<List<String>>(emptyList())

    /** 当前队列推进模式，随队列设置保存到文件。 */
    var queueMode by mutableStateOf(QueueMode.Normal)
        internal set

    /** 是否按随机顺序播放；随机在队列层生成与打乱，不依赖播放器的 shuffle。 */
    var queueShuffle by mutableStateOf(false)
        internal set

    /** 本次播放的来源顺序（曲库或歌单原顺序），关闭随机时用于恢复顺序。 */
    internal var queueSourceOrder: List<String> = emptyList()

    /** 由推荐器追加到队列的曲目 id；切回常规模式时据此清理待播推荐项。 */
    internal var queueGeneratedIds by mutableStateOf<Set<String>>(emptySet())

    /** 本次播放里被用户屏蔽的曲目，只在当前会话有效，不动曲库。 */
    var hiddenFromQueue by mutableStateOf<Set<String>>(emptySet())
        internal set

    var queuePanel by mutableStateOf(QueuePanel.Hidden)
        internal set

    internal var lastProgressFlushMs = 0L
    internal var trackedTrackId: String? = null
    internal var lastPositionMs = 0L
    /** 播放器是否处于用户主动暂停的状态；只有这种暂停才记录续播位置。 */
    internal var paused = false
    /** 尚未保存到文件的收听时长，保存到文件时累加进曲目与播放记录。 */
    internal var listenAccumMs = 0L
    /** 当前播放记录的起始时间，用于把收听时长记到对应记录上。 */
    internal var activeRecordAtMs: Long? = null
    /** 当前播放上下文来自哪张歌单；非空时本次收听单独计到该歌单上。 */
    internal var listeningPlaylistId: String? = null
    /** 本次播放的来源，写入播放记录供推荐画像区分上下文。 */
    internal var listeningSource: PlaySource = PlaySource.Library
    /** 电台里标记为不想再听的曲目，生成批次时直接排除。 */
    var radioDislikedIds by mutableStateOf<Set<String>>(emptySet())
        internal set

    /** 一次性提示：通过独立通道发送，由界面底部提示条展示，展示后即丢弃。 */
    private val mutableNotices = MutableSharedFlow<String>(extraBufferCapacity = NOTICE_BUFFER)
    val notices: SharedFlow<String> = mutableNotices.asSharedFlow()

    var library by mutableStateOf(LibraryState())
        internal set

    /** 启动数据是否已从磁盘读入。界面据此决定何时处理分享意图、恢复浮层和进入播放页。 */
    var bootLoaded by mutableStateOf(false)
        private set

    internal var lastTab: Screen = Screen.Library

    private var screenState by mutableStateOf<Screen>(Screen.Library)

    // 切页必须同步最近停留分区
    // agents see: .agents/memories/codes/state-FollowAppState.md#播放页返回时的最近分区
    /**
     * 顶层页面。切到非播放页时统一刷新 [lastTab]，
     * 避免 `back()` 或删除歌单等直接跳页后保留过期的播放页返回目标。
     */
    var screen: Screen
        get() = screenState
        internal set(value) {
            if (value !is Screen.Player) lastTab = value
            screenState = value
        }

    /**
     * 用户刚选中的曲目 id。播放器切歌回调到达前，界面先按它展示封面与曲目信息，
     * 避免进入播放页或手动切歌时先显示旧曲目再替换。
     */
    var pendingTrackId by mutableStateOf<String?>(null)
        internal set

    /** 音轨解析的请求编号：连续选歌时，旧请求的结果不能启动播放。 */
    internal var playRequestToken: Long = 0L

    var libraryPage by mutableStateOf(LibraryPage.Tracks)
        internal set

    /** 最近停留的分区。播放页是全屏页，退出时回到这里。 */
    val lastTabScreen: Screen get() = lastTab

    var input by mutableStateOf("")

    var importState by mutableStateOf<ImportState>(ImportState.Idle)
        internal set

    /** 导入音乐底部面板的状态。visible 为 true 时面板显示。 */
    var importSession by mutableStateOf(ImportSessionState())
        internal set

    /** 本地音频批量导入是否在处理中：期间禁用入口，避免重复选文件。 */
    var localImportBusy by mutableStateOf(false)
        internal set

    /** 导入解析与歌词匹配的请求编号：新一次导入或关闭面板后，旧请求的结果一律丢弃。 */
    internal var importToken: Long = 0L
    internal var importLyricToken: Long = 0L
    internal var importJob: Job? = null
    internal var importLyricJob: Job? = null

    /** 本次会话中获取歌词失败的曲目 id，元数据变更后据此判断是否用新信息重新搜索。 */
    internal val lyricFailedTrackIds = mutableSetOf<String>()

    /** 获取歌词的请求编号：换曲、手动选词或清空曲库后，旧请求的结果不能写回界面。 */
    internal var lyricRequestToken: Long = 0L

    /** 元数据匹配的请求编号：重新搜索、应用候选或关闭面板后，旧结果不能写回。 */
    internal var matchRequestToken: Long = 0L

    /** 歌词搜索的请求编号：旧搜索的结果不能覆盖新搜索。 */
    internal var searchRequestToken: Long = 0L

    var lyrics by mutableStateOf<LyricDocument?>(null)
        internal set

    /** 当前歌词所属的曲目 id。换曲后新歌词尚未取回时，界面据此判断是否为旧歌词。 */
    var lyricsTrackId by mutableStateOf<String?>(null)
        internal set

    var lyricState by mutableStateOf<LyricLoadState>(LyricLoadState.Idle)
        internal set

    var search by mutableStateOf(LyricSearchState())
        internal set

    var edit by mutableStateOf(TrackEditState())
        internal set

    var match by mutableStateOf(MatchState())
        internal set

    var playlistDialog by mutableStateOf(PlaylistDialogState())
        internal set

    var playlistExport by mutableStateOf(PlaylistExportState())
        internal set

    /** 正在获取元数据的预处理歌单 id，非空时入口显示进度并禁用。 */
    var playlistMetadataBusy by mutableStateOf<String?>(null)
        internal set

    var offsetPanel by mutableStateOf(OffsetPanelState())
        internal set

    var storage by mutableStateOf(StorageState())
        internal set

    var sync by mutableStateOf(SyncState())
        internal set

    var backup by mutableStateOf(BackupState())
        internal set

    var debugPerformance by mutableStateOf(DebugPerformanceState())
        internal set

    /** 局域网推送设置；启动时由 StartupPreload 读取，开关变化后立即写回数据库。 */
    var lanPushSettings by mutableStateOf(LanPushSettings())
        internal set

    /** 局域网互联设置：开关与已配对设备，启动时由 StartupPreload 读取。 */
    var lanLinkSettings by mutableStateOf(LanLinkSettings())
        internal set

    /** 设备管理列表：局域网中发现的设备与已配对设备合并后的视图。 */
    var linkDevices by mutableStateOf<List<LanLinkDeviceView>>(emptyList())
        internal set

    /** 等待本机输入配对码的互联请求，按到达顺序展示。 */
    var incomingLinkRequests by mutableStateOf<List<IncomingLinkRequest>>(emptyList())
        internal set

    /** 本机发起、等待对方输入配对码的互联请求。 */
    var outgoingLinkRequest by mutableStateOf<OutgoingLinkRequest?>(null)
        internal set

    /** 互联面板内的配对错误提示，配对成功或关闭面板后清空。 */
    var linkPairError by mutableStateOf<String?>(null)
        internal set

    /** 是否正在扫描局域网设备，供设备管理分组显示进度。 */
    var linkScanning by mutableStateOf(false)
        internal set

    /** 互联面板是否展开：手机端顶栏胶囊与桌面端侧栏胶囊共用同一份展开状态。 */
    var linkPanelExpanded by mutableStateOf(false)
        internal set

    /** 本地网络访问权限是否已授予；Android 17 起搜索和连接局域网设备需要该权限。 */
    var lanPermissionGranted by mutableStateOf(true)
        internal set

    /** 本次进程内是否已经自动弹出过一次权限申请，避免反复打扰用户。 */
    internal var lanPermissionPrompted: Boolean = false

    /** 推送面板状态：打开时固化推送载荷并开始扫描局域网设备。 */
    var push by mutableStateOf(PushPanelState())
        internal set

    /** 等待用户确认的接收推送；按到达顺序逐条展示。 */
    var incomingPushes by mutableStateOf<List<IncomingLanPush>>(emptyList())
        internal set

    /** 局域网服务状态：是否运行、是否已广播以及本机地址。 */
    var lanStatus by mutableStateOf(LanHostStatus())
        internal set

    /** 应用是否位于前台；只在前后台切换时更新，用于启停局域网服务。 */
    internal var lanForeground: Boolean = false

    /** 局域网服务宿主：内嵌 HTTP 服务、mDNS 广告与 DLNA 媒体令牌表。 */
    internal val lanHost = FollowLanHost(this)

    internal var lanScanJob: Job? = null
    internal var lanScanToken: Long = 0L
    internal var linkScanJob: Job? = null
    internal var linkPollJob: Job? = null
    internal var linkPairTimeoutJob: Job? = null
    internal var linkScanMutex = Mutex()

    var chart by mutableStateOf(ChartState())
        internal set

    /** 榜单请求的当前任务与请求编号：切换榜单后，旧结果不能写回新榜单。 */
    internal var chartJob: Job? = null
    internal var chartRequestToken: Long = 0L

    /** 发现页的新歌推荐状态，由 [loadDiscovery] 后台更新。 */
    var discovery by mutableStateOf(DiscoveryState())
        internal set
    internal var discoveryJob: Job? = null
    internal var discoveryRequestToken: Long = 0L

    var appearance by mutableStateOf(AppearanceSettings())
        internal set

    /** 统计页小组件的顺序、尺寸与隐藏状态。 */
    var statsLayout by mutableStateOf(defaultStatsLayout())
        internal set

    /** 音频处理设置，包含响度均衡和歌曲交叉淡化。 */
    var audioSettings by mutableStateOf(AudioProcessingSettings())
        internal set

    /** 新手引导：首次启动自动打开，完成或跳过后写入文件；可在设置中重新查看。 */
    internal var onboardingCompleted = false
    var onboardingVisible by mutableStateOf(false)
        internal set

    /** 悬浮歌词设置，包含开关、样式与位置；写入文件后通知浮层重新读取。 */
    /** 哔哩哔哩登录账号；未登录时凭据为空。 */
    var bilibiliAccount by mutableStateOf(BilibiliAccount())
        internal set

    var floatingLyrics by mutableStateOf(FloatingLyricsSettings())
        internal set

    /** 运行日志开关；默认关闭，开启后才写入新的日志。 */
    var logEnabled by mutableStateOf(false)
        internal set

    var batch by mutableStateOf(BatchState())
        internal set

    var artistProfile by mutableStateOf(ArtistProfileState())
        internal set

    /** 歌手资料的会话内缓存。简介为长文本，切换曲目时不必重复请求。 */
    internal val artistProfileCache = mutableMapOf<String, ArtistProfile>()

    /** 歌手资料请求的请求编号：切换歌手后，旧请求的结果不能写回新歌手的资料。 */
    internal var profileRequestToken: Long = 0L

    /** 当前曲目的背景信息，由卡片页可见后懒加载。 */
    var trackBackground by mutableStateOf(TrackBackgroundState())
        internal set
    internal val trackBackgroundCache = mutableMapOf<String, TrackBackgroundInfo>()
    internal var backgroundRequestToken: Long = 0L

    /** 详情层返回栈。艺术家与专辑可逐层进入，系统返回键逐层退回。 */
    var detailStack by mutableStateOf<List<DetailPage>>(emptyList())
        internal set

    /** 详情加载的请求编号：每次切页、返回和刷新时递增，旧请求的结果一律丢弃。 */
    internal var detailToken: Long = 0L

    var artistDetail by mutableStateOf(ArtistDetailState())
        internal set

    var albumDetail by mutableStateOf(AlbumDetailState())
        internal set

    var artistPicker by mutableStateOf(ArtistPickerState())
        internal set

    internal var batchJob: Job? = null

    /** 队列预解析请求的请求编号：队列被编辑、曲目被删除或清空后，旧结果不能追加回播放器。 */
    internal var queuePrefetchToken: Long = 0L

    internal var playlistMetadataJob: Job? = null

    val playback: StateFlow<PlaybackState> = Playback.controller.state

    // 起播事件只更新行内快照
    // agents see: .agents/memories/codes/state-FollowAppState.md#起播事件与曲库行的订阅边界
    /**
     * 正在播放的曲目与播放状态。曲库行只在自己的组合中读取这份状态，
     * 开始播放或暂停时只重组行内节点，不重组整个曲库与顶栏。
     */
    private val playingUiState = mutableStateOf(PlayingUi(null, false))
    val playingUi: State<PlayingUi> get() = playingUiState

    init {
        lanStatus = LanHostStatus(deviceName = lanDeviceName(), localAddress = null)
        lanPermissionGranted = localNetworkPermissionGranted()
        // 冷启动预热 HTTP 客户端
        // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
        scope.launch(Dispatchers.Default) {
            runCatching { FollowHttp }
        }
        // 曲库与设置在后台读取；进程入口已提前开始时，这里可以直接应用已读完的结果
        // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
        val preloaded = StartupPreload.completedNow()
        if (preloaded != null) {
            applyStartupSnapshot(preloaded)
        } else {
            scope.launch { applyStartupSnapshot(StartupPreload.await()) }
        }
        // 单个协程按顺序处理曲库快照：合并后的最后一份一定会在本次写入后保存到文件。
        scope.launch(Dispatchers.Default) {
            for (request in persistRequests) {
                if (request.revision != libraryRevision) continue
                libraryWriteLock.withLock {
                    if (request.revision != libraryRevision) return@withLock
                    runCatching { LibraryStore.save(request.snapshot) }
                }
            }
        }
    }

    private fun applyStartupSnapshot(snapshot: StartupSnapshot) {
        library = snapshot.library
        sync = SyncState(config = snapshot.syncConfig)
        appearance = snapshot.appearance
        statsLayout = snapshot.statsLayout
        queueMode = snapshot.queueMode
        radioDislikedIds = snapshot.radioDislikes
        audioSettings = snapshot.audioSettings
        onboardingCompleted = snapshot.onboardingCompleted
        onboardingVisible = !snapshot.onboardingCompleted
        floatingLyrics = snapshot.floatingLyrics
        bilibiliAccount = snapshot.bilibiliAccount
        lanPushSettings = snapshot.lanPush
        lanLinkSettings = snapshot.lanLink
        BilibiliSession.cookie = snapshot.bilibiliAccount.cookie
        logEnabled = snapshot.logEnabled
        AppLog.setEnabled(snapshot.logEnabled)
        // 后台播放服务可能先于界面启动，因此读取完成后要把音频设置同步给运行时。
        AudioProcessingRuntime.update(audioSettings)
        MusicRhythm.setAnalysisEnabled(appearance.rhythmAnalysisEnabled)
        refreshStats()
        bootLoaded = true
        refreshLanRuntime()
        startPlaybackCollectors()
    }

    /** 订阅播放事件与进度。启动数据就绪后才开始，避免把空曲库当成真实状态写入文件。 */
    private fun startPlaybackCollectors() {
        scope.launch {
            playback.collect { snapshot -> onPlaybackEvent(snapshot) }
        }
        // 当前曲目与播放状态单独作为轻量状态，供曲库行读取，不在曲库根组合订阅。
        // 播放页打开期间不更新这份状态：下方列表被遮挡，更新只会导致行重组并检查语义树，
        // 与打开播放页的动画帧冲突。返回分区时再按最新播放快照同步一次。
        scope.launch {
            playback
                .map { PlayingUi(it.trackId, it.isPlaying) }
                .distinctUntilChanged()
                .collect { snapshot ->
                    if (screenState !is Screen.Player) {
                        playingUiState.value = snapshot
                    }
                }
        }
        scope.launch {
            snapshotFlow { screenState !is Screen.Player }
                .distinctUntilChanged()
                .collect { visible ->
                    if (!visible) return@collect
                    val snapshot = playback.value
                    playingUiState.value = PlayingUi(snapshot.trackId, snapshot.isPlaying)
                }
        }
        // 进度单独订阅：只用于累计收听时长和记录续播位置，不参与界面重组。
        scope.launch {
            Playback.controller.progress.collect { progress -> onProgressTick(progress) }
        }
    }

    // ---------------------------------------------------------------- 曲目与播放

    fun currentTrack(state: PlaybackState): Track? = trackById(state.trackId)

    /** 界面展示用的曲目：刚选中的暂存曲目优先，切歌回调追上后显示真实播放项。 */
    fun displayedTrack(state: PlaybackState): Track? = displayedTrack(state.trackId)

    /** 只按播放器曲目 id 获取展示曲目；根组合只需订阅 id，不随其他播放快照变化重组。 */
    fun displayedTrack(trackId: String?): Track? {
        val pending = pendingTrackId
        if (pending != null) {
            val pendingTrack = trackById(pending)
            if (pendingTrack != null) return pendingTrack
        }
        return trackById(trackId)
    }

    fun trackById(id: String?): Track? {
        if (id == null) return null
        return trackIndex()[id]
    }

    /** 返回当前曲库的 id 到曲目映射；曲库未变化时直接复用缓存，避免轮询等路径重复建表。 */
    internal fun trackIndex(): Map<String, Track> {
        val tracks = library.tracks
        if (indexedTracks !== tracks) {
            val map = HashMap<String, Track>(tracks.size.coerceAtLeast(4))
            for (track in tracks) {
                if (!map.containsKey(track.id)) map[track.id] = track
            }
            tracksById = map
            indexedTracks = tracks
        }
        return tracksById
    }

    /**
     * 统计数据的快照。
     *
     * 聚合在后台协程中完成，界面直接读取，组合期间不做遍历，
     * 避免进入统计页时在组合阶段计算大量数据导致首帧掉帧。
     */
    var stats by mutableStateOf(listeningStats(emptyList(), emptyList(), 0L))
        private set

    /** 用曲库中用户确认过的信息覆盖接口返回的数据，避免编辑内容被覆盖。 */
    internal fun mergeMetadata(fresh: Track, stored: Track): Track = fresh.copy(
        id = stored.id,
        title = stored.title,
        artist = stored.artist,
        artistNames = stored.artistNames,
        album = stored.album,
        coverUrl = stored.coverUrl ?: fresh.coverUrl,
        durationMs = stored.durationMs.takeIf { it > 0 } ?: fresh.durationMs,
        addedAtMs = stored.addedAtMs,
        lyricSource = stored.lyricSource,
        lyricOffsetMs = stored.lyricOffsetMs,
        resumePositionMs = stored.resumePositionMs,
        lastPlayedAtMs = stored.lastPlayedAtMs,
        firstPlayedAtMs = stored.firstPlayedAtMs,
        playCount = stored.playCount,
        listenedMs = stored.listenedMs,
        metadataSource = stored.metadataSource,
        description = stored.description.ifBlank { fresh.description },
        publishedAtMs = stored.publishedAtMs.takeIf { it > 0L } ?: fresh.publishedAtMs,
        genres = stored.genres,
        tags = stored.tags,
        bpm = stored.bpm,
        language = stored.language,
        musicMetadataFetched = stored.musicMetadataFetched,
        localAudioUri = stored.localAudioUri ?: fresh.localAudioUri,
    )

    internal fun replaceTrack(track: Track, persist: Boolean = true) {
        val previous = library.tracks.firstOrNull { it.id == track.id }

        // 标题或作者变化后旧的音乐标签与背景简介不再可信，清空并允许下次播放重新获取。
        val updatedTrack = if (
            previous != null && (previous.title != track.title || previous.artist != track.artist)
        ) {
            track.copy(
                genres = emptyList(),
                tags = emptyList(),
                bpm = 0,
                language = "",
                description = "",
                publishedAtMs = 0L,
                musicMetadataFetched = false,
            )
        } else {
            track
        }

        // 标题、作者或专辑变化后，旧背景信息不再可信，下次进入卡片页重新获取。
        if (
            previous != null &&
            (previous.title != updatedTrack.title ||
                previous.artist != updatedTrack.artist ||
                previous.album != updatedTrack.album)
        ) {
            trackBackgroundCache.remove(updatedTrack.id)
        }

        // 本地曲目更换封面（如匹配元数据后改为在线封面）时，删除原有的本地封面文件。
        if (previous != null && previous.coverUrl != updatedTrack.coverUrl && previous.isLocal) {
            deleteLocalCover(previous.coverUrl)
        }

        library = library.copy(tracks = library.tracks.map { if (it.id == updatedTrack.id) updatedTrack else it })
        resolved[updatedTrack.id]?.let { resolved[updatedTrack.id] = it.copy(track = updatedTrack) }

        // 仅在元数据变化时更新播放器，只修改播放进度时不更新媒体项。
        if (previous != null && previous.metadataChanged(updatedTrack) && playback.value.trackId == updatedTrack.id) {
            Playback.controller.updateMetadata(updatedTrack)
        }

        if (persist) persistLibrary()
    }

    private fun Track.metadataChanged(other: Track): Boolean =
        title != other.title ||
            artist != other.artist ||
            album != other.album ||
            coverUrl != other.coverUrl

    /** 曲库或播放记录变化后触发后台重新计算，完成后整体替换统计快照。 */
    internal fun refreshStats() {
        val tracks = library.tracks
        val history = library.history
        scope.launch(Dispatchers.Default) {
            val computed = listeningStats(tracks = tracks, history = history, nowMs = nowMs())
            // 快照与上一次相同（元数据或设置触发的落盘）时不写状态，避免统计页整墙重组。
            withContext(Dispatchers.Main) { if (computed != stats) stats = computed }
        }
    }

    private fun librarySnapshot(): LibraryState = LibraryState(
        tracks = library.tracks,
        playlists = library.playlists,
        currentTrackId = playback.value.trackId,
        history = library.history,
        libraryGrid = library.libraryGrid,
        librarySort = library.librarySort,
        artistStats = library.artistStats,
    )

    internal fun persistLibrary() {
        // 启动数据尚未读取完成时不能写入文件，否则会用空曲库覆盖旧数据。
        if (!bootLoaded) return
        val revision = ++libraryRevision
        persistRequests.trySend(LibraryPersistRequest(revision, librarySnapshot()))
        refreshStats()
    }

    /** 清空曲库等需要立即生效的写入：空闲时同步保存，后台正在写入旧快照时排队在其后覆盖。 */
    internal fun persistLibraryNow() {
        val revision = ++libraryRevision
        val snapshot = librarySnapshot()
        if (libraryWriteLock.tryLock()) {
            try {
                runCatching { LibraryStore.save(snapshot) }
            } finally {
                libraryWriteLock.unlock()
            }
            return
        }
        persistRequests.trySend(LibraryPersistRequest(revision, snapshot))
    }

    /**
     * 用备份内容整体替换曲库与本地封面，并在写完后重新读取规范化。
     *
     * 先递增版本作废排队中的旧快照，避免备份写入后被旧数据覆盖；
     * 文件操作与数据库写入均在后台线程执行。
     */
    internal suspend fun replaceLibraryFromBackup(state: LibraryState, covers: Map<String, ByteArray>) {
        libraryRevision += 1
        val loaded = libraryWriteLock.withLock {
            withContext(Dispatchers.Default) {
                check(BackupArchive.writeLocalCovers(covers)) { "写入本地封面失败" }
                LibraryStore.save(state)
                LibraryStore.load()
            }
        }
        library = loaded
        refreshStats()
    }

    internal fun nowMs(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

    /** 供界面在操作完成后显示反馈，使用与应用内提示相同的通道。 */
    fun showNotice(message: String) {
        notify(message)
    }

    internal fun notify(message: String) {
        mutableNotices.tryEmit(message)
    }

    private companion object {
        /** 提示通道的缓冲容量；提示只用于反馈结果，缓冲区满时丢弃新提示。 */
        const val NOTICE_BUFFER = 8
    }
}

/** 播放记录只留最近若干条，统计页只需要近期数据。 */
internal const val HISTORY_LIMIT = 300

/** 同步文件在 WebDAV 上的相对路径；固定单文件，不做多版本。 */
internal const val SYNC_PATH = "follow/follow-sync.json"

/** 歌词偏移的上下限，超过一分钟的手动偏移通常是误操作。 */
internal const val MAX_LYRIC_OFFSET_MS = 60_000L

/** 批量任务两首曲目之间的间隔，避免请求过密被接口限流。 */
internal const val BATCH_INTERVAL_MS = 400L


/** 批量匹配元数据时每首要搜两个歌词源，间隔比音轨解析放长一些。 */
internal const val METADATA_BATCH_INTERVAL_MS = 900L
