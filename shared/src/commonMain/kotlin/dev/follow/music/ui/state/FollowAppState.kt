package dev.follow.music.ui.state

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.follow.music.core.AppLog
import dev.follow.music.core.AlbumDetail
import dev.follow.music.core.ArtistAlbum
import dev.follow.music.core.ArtistNames
import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.ArtistStat
import dev.follow.music.core.ChartEntry
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.BilibiliLinks
import dev.follow.music.core.MusicChart
import dev.follow.music.core.LyricDocument
import dev.follow.music.core.LibrarySort
import dev.follow.music.core.PlayRecord
import dev.follow.music.core.PlayableTrack
import dev.follow.music.core.Playlist
import dev.follow.music.core.SyncPayload
import dev.follow.music.core.SharedPlaylistTrack
import dev.follow.music.core.Track
import dev.follow.music.core.decodeSharedPlaylistFile
import dev.follow.music.core.encodeSharedPlaylistFile
import dev.follow.music.core.findLibraryMatchFor
import dev.follow.music.core.findPlaceholderToClaim
import dev.follow.music.core.importedSharedPlaylistOf
import dev.follow.music.core.replacePlaylistTrackId
import dev.follow.music.core.sharedPlaylistFileOf
import dev.follow.music.core.listeningStats
import dev.follow.music.core.localTrackId
import dev.follow.music.core.matchLocalTrack
import dev.follow.music.core.artistKey
import dev.follow.music.core.mergePayloads
import dev.follow.music.core.mergeSyncPayload
import dev.follow.music.core.requireSupportedVersion
import dev.follow.music.core.resumePointMs
import dev.follow.music.core.syncPayloadOf
import dev.follow.music.core.withParsedArtists
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.MusicRhythm
import dev.follow.music.data.AppearanceStore
import dev.follow.music.data.AudioProcessingRuntime
import dev.follow.music.data.AudioSettingsStore
import dev.follow.music.data.FloatingLyricsStore
import dev.follow.music.data.LibraryState
import dev.follow.music.data.LibraryStore
import dev.follow.music.data.OnboardingState
import dev.follow.music.data.OnboardingStore
import dev.follow.music.data.RemoteCatalogStore
import dev.follow.music.data.WebDavConfig
import dev.follow.music.data.WebDavStore
import dev.follow.music.lyrics.LyricCandidate
import dev.follow.music.lyrics.LyricsRepository
import dev.follow.music.net.BilibiliApi
import dev.follow.music.net.ArtistProfiles
import dev.follow.music.net.FollowHttp
import dev.follow.music.net.FollowJson
import dev.follow.music.net.NeteaseCatalog
import dev.follow.music.net.NeteaseCharts
import dev.follow.music.net.WebDavClient
import dev.follow.music.player.Playback
import dev.follow.music.player.PlaybackProgress
import dev.follow.music.player.PlaybackState
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.platform.StorageAdmin
import dev.follow.music.platform.clearLocalCovers
import dev.follow.music.platform.deleteLocalCover
import dev.follow.music.platform.pickLocalAudioFiles
import dev.follow.music.platform.pickSharedPlaylistFile
import dev.follow.music.platform.readLocalAudioMetadata
import dev.follow.music.platform.shareSharedPlaylistFile
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.BackdropStyle
import dev.follow.music.ui.theme.ColorSource
import dev.follow.music.ui.theme.PresetPalette
import dev.follow.music.ui.theme.ThemeMode
import dev.follow.music.platform.StorageUsage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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

/** 顶层页面。播放页为全屏页，其余为底部导航的四个分区。 */
sealed interface Screen {
    data object Library : Screen
    data object Trends : Screen
    data class PlaylistDetail(val playlistId: String) : Screen
    data object Stats : Screen
    data object Settings : Screen
    data object Player : Screen
    data object FloatingLyrics : Screen
}

/** 曲库分区内的两个页面：曲目与歌单，由顶部选项和左右滑动切换。 */
enum class LibraryPage(val label: String) {
    Tracks("曲库"),
    Playlists("歌单"),
}

/** 链接导入的进度状态。曲库页输入区用它显示行内反馈，底部面板另有完整的会话状态。 */
sealed interface ImportState {
    data object Idle : ImportState
    data object Loading : ImportState
    data class Failure(val message: String) : ImportState
}

/**
 * 导入音乐面板的状态。
 *
 * 解析完成后保留曲目 id，面板据此读取曲库中的最新元数据，编辑或匹配元数据后标题与封面会随之更新。
 * 歌词状态单独记录，便于失败后重试。
 */
data class ImportSessionState(
    val visible: Boolean = false,
    val rawInput: String = "",
    val loading: Boolean = false,
    val failure: String? = null,
    val trackId: String? = null,
    val alreadyInLibrary: Boolean = false,
    val claimedPlaceholder: Boolean = false,
    val lyricLoading: Boolean = false,
    val lyricFailure: String? = null,
    val lyricSource: String? = null,
)

/** 歌词加载状态。 */
sealed interface LyricLoadState {
    data object Idle : LyricLoadState
    data object Loading : LyricLoadState
    data class Failure(val message: String) : LyricLoadState
    data class Ready(val source: String) : LyricLoadState
}

/** 歌词搜索面板状态。 */
data class LyricSearchState(
    val visible: Boolean = false,
    /** 打开搜索面板时的曲目 id。选中候选后歌词归属这首歌，不随播放曲目变化。 */
    val trackId: String? = null,
    val query: String = "",
    val loading: Boolean = false,
    val results: List<LyricCandidate> = emptyList(),
    val message: String? = null,
)

/** 歌曲信息编辑表单。 */
data class TrackEditState(
    val track: Track? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
) {
    val visible: Boolean get() = track != null
}

/** 元数据匹配面板：按标题与作者搜索，选中后写回曲目信息。 */
data class MatchState(
    val visible: Boolean = false,
    val trackId: String? = null,
    val query: String = "",
    val loading: Boolean = false,
    val results: List<LyricCandidate> = emptyList(),
    val message: String? = null,
)

/** 歌词偏移面板。 */
data class OffsetPanelState(
    val visible: Boolean = false,
    val trackId: String? = null,
)

/** 歌单导出的选择面板：导出前先勾选要分享的歌单。 */
data class PlaylistExportState(
    val visible: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
)

/** 歌单对话框状态，用于新建歌单、重命名歌单和选择歌单。 */
data class PlaylistDialogState(
    val visible: Boolean = false,
    /** 非空时表示正在重命名既有歌单。 */
    val playlistId: String? = null,
    val name: String = "",
    /** 歌单简介，只在编辑既有歌单时随表单一起保存。 */
    val description: String = "",
    /** 非空表示正在为某首曲目挑选歌单。 */
    val pickerTrackId: String? = null,
    /** 从选择面板新建歌单时附带的曲目 id，创建完成后自动加入新歌单。 */
    val pendingTrackId: String? = null,
    val message: String? = null,
)

/** 设置页的缓存统计。 */
data class StorageState(
    val usages: List<StorageUsage> = emptyList(),
    val rootPath: String = "",
    val logPath: String = "",
    val message: String? = null,
)

/** 歌手资料状态。资料按歌手名缓存，切换曲目时只在资料未就绪时重新请求。 */
data class ArtistProfileState(
    val artistName: String = "",
    val profile: ArtistProfile? = null,
    val loading: Boolean = false,
    val failure: String? = null,
)

/** 全屏详情层的页面：艺术家与专辑，可逐层进入。 */
sealed interface DetailPage {
    data class Artist(val name: String, val artistId: Long? = null) : DetailPage
    data class Album(val name: String, val artist: String = "", val albumId: Long? = null) : DetailPage
}

/** 艺术家详情页状态。资料、专辑分页与歌曲分页分别记录加载状态和失败信息。 */
data class ArtistDetailState(
    val name: String = "",
    val artistId: Long? = null,
    val profile: ArtistProfile? = null,
    val profileLoading: Boolean = false,
    val profileFailure: String? = null,
    val albums: List<ArtistAlbum> = emptyList(),
    val albumsHasMore: Boolean = false,
    val albumsLoading: Boolean = false,
    val albumsFailure: String? = null,
    val songs: List<RemoteSong> = emptyList(),
    val songsTotal: Int = 0,
    val songsHasMore: Boolean = false,
    val songsLoading: Boolean = false,
    val songsFailure: String? = null,
    val loadingMoreAlbums: Boolean = false,
    val loadingMoreSongs: Boolean = false,
    val refreshing: Boolean = false,
) {
    val hasAnyData: Boolean get() = profile != null || albums.isNotEmpty() || songs.isNotEmpty()
}

/** 专辑详情页状态；本地曲目只有专辑名时 [albumId] 先为空，解析后再回填。 */
data class AlbumDetailState(
    val name: String = "",
    val artist: String = "",
    val albumId: Long? = null,
    val detail: AlbumDetail? = null,
    val loading: Boolean = false,
    val failure: String? = null,
    val refreshing: Boolean = false,
)

/** 多艺人选择面板，点击整块入口时列出全部艺人供选择。 */
data class ArtistPickerState(
    val visible: Boolean = false,
    val artists: List<ArtistRef> = emptyList(),
)

/** 播放队列面板的三种状态：收起、迷你面板和整屏标签页。 */
enum class QueuePanel { Hidden, Mini, Sheet }

/** 批量任务类型。 */
enum class BatchKind(val label: String) {
    Resolve("重新解析音轨"),
    Metadata("匹配元数据"),
}

/** 批量任务状态：进度、成功与失败计数，以及当前处理到哪一首。 */
data class BatchState(
    val running: Boolean = false,
    val kind: BatchKind? = null,
    val total: Int = 0,
    val done: Int = 0,
    val succeeded: Int = 0,
    val failed: Int = 0,
    val currentTitle: String = "",
    val message: String? = null,
) {
    val progress: Float get() = if (total <= 0) 0f else done.toFloat() / total
}

/** 趋势页状态：当前榜单、条目与加载情况。 */
data class ChartState(
    val chart: MusicChart = MusicChart.Hot,
    val entries: List<ChartEntry> = emptyList(),
    val loading: Boolean = false,
    val failure: String? = null,
    /** 榜单地区；目前固定为中国大陆，留字段以便以后扩展。 */
    val region: String = "中国",
)

/** WebDAV 同步状态：配置、进行中的动作与上次同步时间。 */
data class SyncState(
    val config: WebDavConfig = WebDavConfig(),
    val testing: Boolean = false,
    val uploading: Boolean = false,
    val restoring: Boolean = false,
) {
    /** 任意一个同步动作进行中时，其余动作都不得并发发起。 */
    val busy: Boolean get() = testing || uploading || restoring
}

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

    fun get(): FollowAppState = instance ?: FollowAppState().also { instance = it }
}

// 续播位置只在用户主动暂停时记录
// agents see: .agents/memories/codes/state-FollowAppState.md#续播位置与播放上下文
/**
 * 应用界面状态的管理类。
 *
 * 负责链接导入、播放调度、歌词获取、曲目信息维护、歌单与缓存管理。
 * 音频直链只保留在内存中，重启后按需重新解析；磁盘只保存元数据、歌词与进度。
 */
/** 曲库行需要的轻量播放快照：只含当前曲目与播放/暂停，不含时长与缓冲。 */
@Immutable
data class PlayingUi(
    val trackId: String?,
    val isPlaying: Boolean,
)

class FollowAppState(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {

    private val lyricsRepository = LyricsRepository()

    private val resolved = mutableMapOf<String, PlayableTrack>()
    private val subtitleUrls = mutableMapOf<String, String?>()
    private val prepared = mutableSetOf<String>()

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
    private var playContext by mutableStateOf<List<String>>(emptyList())

    /** 本次播放里被用户屏蔽的曲目，只在当前会话有效，不动曲库。 */
    var hiddenFromQueue by mutableStateOf<Set<String>>(emptySet())
        private set

    var queuePanel by mutableStateOf(QueuePanel.Hidden)
        private set

    private var lastProgressFlushMs = 0L
    private var trackedTrackId: String? = null
    private var lastPositionMs = 0L
    /** 播放器是否处于用户主动暂停的状态；只有这种暂停才记录续播位置。 */
    private var paused = false
    /** 尚未保存到文件的收听时长，保存到文件时累加进曲目与播放记录。 */
    private var listenAccumMs = 0L
    /** 当前播放记录的起始时间，用于把收听时长记到对应记录上。 */
    private var activeRecordAtMs: Long? = null
    /** 当前播放上下文来自哪张歌单；非空时本次收听单独计到该歌单上。 */
    private var listeningPlaylistId: String? = null

    /** 一次性提示：通过独立通道发送，由界面底部提示条展示，展示后即丢弃。 */
    private val mutableNotices = MutableSharedFlow<String>(extraBufferCapacity = NOTICE_BUFFER)
    val notices: SharedFlow<String> = mutableNotices.asSharedFlow()

    var library by mutableStateOf(LibraryState())
        private set

    /** 启动数据是否已从磁盘读入。界面据此决定何时处理分享意图、恢复浮层和进入播放页。 */
    var bootLoaded by mutableStateOf(false)
        private set

    private var lastTab: Screen = Screen.Library

    private var screenState by mutableStateOf<Screen>(Screen.Library)

    // 切页必须同步最近停留分区
    // agents see: .agents/memories/codes/state-FollowAppState.md#播放页返回时的最近分区
    /**
     * 顶层页面。切到非播放页时统一刷新 [lastTab]，
     * 避免 `back()` 或删除歌单等直接跳页后保留过期的播放页返回目标。
     */
    var screen: Screen
        get() = screenState
        private set(value) {
            if (value !is Screen.Player) lastTab = value
            screenState = value
        }

    /**
     * 用户刚选中的曲目 id。播放器切歌回调到达前，界面先按它展示封面与曲目信息，
     * 避免进入播放页或手动切歌时先显示旧曲目再替换。
     */
    var pendingTrackId by mutableStateOf<String?>(null)
        private set

    /** 音轨解析的请求编号：连续选歌时，旧请求的结果不能启动播放。 */
    private var playRequestToken: Long = 0L

    var libraryPage by mutableStateOf(LibraryPage.Tracks)
        private set

    /** 最近停留的分区。播放页是全屏页，退出时回到这里。 */
    val lastTabScreen: Screen get() = lastTab

    var input by mutableStateOf("")

    var importState by mutableStateOf<ImportState>(ImportState.Idle)
        private set

    /** 导入音乐底部面板的状态。visible 为 true 时面板显示。 */
    var importSession by mutableStateOf(ImportSessionState())
        private set

    /** 本地音频批量导入是否在处理中：期间禁用入口，避免重复选文件。 */
    var localImportBusy by mutableStateOf(false)
        private set

    /** 导入解析与歌词匹配的请求编号：新一次导入或关闭面板后，旧请求的结果一律丢弃。 */
    private var importToken: Long = 0L
    private var importLyricToken: Long = 0L
    private var importJob: Job? = null
    private var importLyricJob: Job? = null

    /** 本次会话中获取歌词失败的曲目 id，元数据变更后据此判断是否用新信息重新搜索。 */
    private val lyricFailedTrackIds = mutableSetOf<String>()

    /** 获取歌词的请求编号：换曲、手动选词或清空曲库后，旧请求的结果不能写回界面。 */
    private var lyricRequestToken: Long = 0L

    /** 元数据匹配的请求编号：重新搜索、应用候选或关闭面板后，旧结果不能写回。 */
    private var matchRequestToken: Long = 0L

    /** 歌词搜索的请求编号：旧搜索的结果不能覆盖新搜索。 */
    private var searchRequestToken: Long = 0L

    var lyrics by mutableStateOf<LyricDocument?>(null)
        private set

    /** 当前歌词所属的曲目 id。换曲后新歌词尚未取回时，界面据此判断是否为旧歌词。 */
    var lyricsTrackId by mutableStateOf<String?>(null)
        private set

    var lyricState by mutableStateOf<LyricLoadState>(LyricLoadState.Idle)
        private set

    var search by mutableStateOf(LyricSearchState())
        private set

    var edit by mutableStateOf(TrackEditState())
        private set

    var match by mutableStateOf(MatchState())
        private set

    var playlistDialog by mutableStateOf(PlaylistDialogState())
        private set

    var playlistExport by mutableStateOf(PlaylistExportState())
        private set

    /** 正在获取元数据的预处理歌单 id，非空时入口显示进度并禁用。 */
    var playlistMetadataBusy by mutableStateOf<String?>(null)
        private set

    var offsetPanel by mutableStateOf(OffsetPanelState())
        private set

    var storage by mutableStateOf(StorageState())
        private set

    var sync by mutableStateOf(SyncState())
        private set

    var chart by mutableStateOf(ChartState())
        private set

    /** 榜单请求的当前任务与请求编号：切换榜单后，旧结果不能写回新榜单。 */
    private var chartJob: Job? = null
    private var chartRequestToken: Long = 0L

    var appearance by mutableStateOf(AppearanceSettings())
        private set

    /** 音频处理设置，包含响度均衡和歌曲交叉淡化。 */
    var audioSettings by mutableStateOf(AudioProcessingSettings())
        private set

    /** 新手引导：首次启动自动打开，完成或跳过后写入文件；可在设置中重新查看。 */
    private var onboardingCompleted = false
    var onboardingVisible by mutableStateOf(false)
        private set

    /** 悬浮歌词设置，包含开关、样式与位置；写入文件后通知浮层重新读取。 */
    var floatingLyrics by mutableStateOf(FloatingLyricsSettings())
        private set

    var batch by mutableStateOf(BatchState())
        private set

    var artistProfile by mutableStateOf(ArtistProfileState())
        private set

    /** 歌手资料的会话内缓存。简介为长文本，切换曲目时不必重复请求。 */
    private val artistProfileCache = mutableMapOf<String, ArtistProfile>()

    /** 歌手资料请求的请求编号：切换歌手后，旧请求的结果不能写回新歌手的资料。 */
    private var profileRequestToken: Long = 0L

    /** 详情层返回栈。艺术家与专辑可逐层进入，系统返回键逐层退回。 */
    var detailStack by mutableStateOf<List<DetailPage>>(emptyList())
        private set

    /** 详情加载的请求编号：每次切页、返回和刷新时递增，旧请求的结果一律丢弃。 */
    private var detailToken: Long = 0L

    var artistDetail by mutableStateOf(ArtistDetailState())
        private set

    var albumDetail by mutableStateOf(AlbumDetailState())
        private set

    var artistPicker by mutableStateOf(ArtistPickerState())
        private set

    private var batchJob: Job? = null

    /** 队列预解析请求的请求编号：队列被编辑、曲目被删除或清空后，旧结果不能追加回播放器。 */
    private var queuePrefetchToken: Long = 0L

    private var playlistMetadataJob: Job? = null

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
        // 冷启动预热 HTTP 客户端
        // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
        scope.launch(Dispatchers.Default) {
            runCatching { FollowHttp }
        }
        // 曲库与设置在后台读取，主线程只更新结果
        // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
        scope.launch {
            val boot = withContext(Dispatchers.Default) {
                StartupSnapshot(
                    library = LibraryStore.load(),
                    syncConfig = WebDavStore.load(),
                    appearance = AppearanceStore.load(),
                    audioSettings = AudioSettingsStore.load(),
                    onboardingCompleted = OnboardingStore.load().completed,
                    floatingLyrics = FloatingLyricsStore.load(),
                )
            }
            applyStartupSnapshot(boot)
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

    /** 后台读取磁盘的结果，一次性从后台送回主线程。 */
    private data class StartupSnapshot(
        val library: LibraryState,
        val syncConfig: WebDavConfig,
        val appearance: AppearanceSettings,
        val audioSettings: AudioProcessingSettings,
        val onboardingCompleted: Boolean,
        val floatingLyrics: FloatingLyricsSettings,
    )

    private fun applyStartupSnapshot(snapshot: StartupSnapshot) {
        library = snapshot.library
        sync = SyncState(config = snapshot.syncConfig)
        appearance = snapshot.appearance
        audioSettings = snapshot.audioSettings
        onboardingCompleted = snapshot.onboardingCompleted
        onboardingVisible = !snapshot.onboardingCompleted
        floatingLyrics = snapshot.floatingLyrics
        // 后台播放服务可能先于界面启动，因此读取完成后要把音频设置同步给运行时。
        AudioProcessingRuntime.update(audioSettings)
        MusicRhythm.enabled = appearance.panelRhythmEnabled
        refreshStats()
        bootLoaded = true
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
                    if (screenState !is Screen.Player) playingUiState.value = snapshot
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
        val tracks = library.tracks
        if (indexedTracks !== tracks) {
            val map = HashMap<String, Track>(tracks.size.coerceAtLeast(4))
            for (track in tracks) {
                if (!map.containsKey(track.id)) map[track.id] = track
            }
            tracksById = map
            indexedTracks = tracks
        }
        return tracksById[id]
    }

    /**
     * 统计数据的快照。
     *
     * 聚合在后台协程中完成，界面直接读取，组合期间不做遍历，
     * 避免进入统计页时在组合阶段计算大量数据导致首帧掉帧。
     */
    var stats by mutableStateOf(listeningStats(emptyList(), emptyList(), 0L))
        private set

    /** 提交链接解析：打开底部导入面板，解析中显示进度指示器，成功后留在面板中操作。 */
    fun submitInput(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        if (importSession.loading) return

        importToken += 1
        val token = importToken
        importLyricToken += 1
        importJob?.cancel()
        importLyricJob?.cancel()

        importSession = ImportSessionState(visible = true, rawInput = text, loading = true)
        importState = ImportState.Loading
        AppLog.info("import", "导入链接：$text")

        importJob = scope.launch {
            runCatching { BilibiliApi.resolve(text) }
                .onSuccess { result ->
                    if (token != importToken) return@onSuccess
                    val playable = result.playable
                    val id = playable.track.id
                    subtitleUrls[id] = result.subtitleUrl

                    val existing = library.tracks.firstOrNull { it.id == id }
                    // 分享歌单中的占位曲目等待用户准备音频：导入的链接匹配时直接替换该占位曲目。
                    val claimed = if (existing == null) {
                        findPlaceholderToClaim(library.tracks, playable.track.title, playable.track.artist)
                    } else {
                        null
                    }

                    val finalTrack = when {
                        existing != null -> existing
                        claimed != null -> {
                            val promoted = playable.track.copy(addedAtMs = nowMs())
                            library = library.copy(
                                tracks = library.tracks.filterNot { it.id == claimed.id } + promoted,
                                playlists = replacePlaylistTrackId(
                                    library.playlists,
                                    fromId = claimed.id,
                                    toId = promoted.id,
                                ),
                            )
                            promoted
                        }

                        else -> {
                            val added = playable.track.copy(addedAtMs = nowMs())
                            library = library.copy(tracks = library.tracks + added)
                            added
                        }
                    }
                    resolved[id] = playable.copy(track = finalTrack)
                    if (existing == null) persistLibrary()
                    AppLog.info("import", "解析成功：${finalTrack.title}")

                    importState = ImportState.Idle
                    input = ""
                    importSession = importSession.copy(
                        loading = false,
                        failure = null,
                        trackId = id,
                        alreadyInLibrary = existing != null,
                        claimedPlaceholder = claimed != null,
                    )
                    // 解析完成后不自动播放或跳页，由面板中的操作入口决定。
                    fetchImportLyrics(finalTrack, result.subtitleUrl)
                }
                .onFailure { error ->
                    if (token != importToken) return@onFailure
                    AppLog.error("import", "解析失败", error)
                    val message = error.message?.takeIf { it.isNotBlank() } ?: "解析失败，请检查链接"
                    importState = ImportState.Failure(message)
                    importSession = importSession.copy(loading = false, failure = message)
                }
        }
    }

    /** 打开导入面板并停在未提交的输入状态；面板中的输入和两个导入动作由面板处理。 */
    fun openImportSheet() {
        if (importSession.visible) return
        importSession = ImportSessionState(visible = true)
    }

    /** 关闭导入面板；解析中关闭时取消本次解析并复位。 */
    fun dismissImportSheet() {
        val wasLoading = importSession.loading
        importToken += 1
        importLyricToken += 1
        importJob?.cancel()
        importLyricJob?.cancel()
        importJob = null
        importLyricJob = null
        importSession = ImportSessionState()
        if (wasLoading) importState = ImportState.Idle
    }

    /** 解析失败后在面板里重试同一个链接。 */
    fun retryImport() {
        val raw = importSession.rawInput.trim()
        if (raw.isEmpty() || importSession.loading) return
        submitInput(raw)
    }

    /** 歌词匹配失败后在面板中手动重试。 */
    fun retryImportLyrics() {
        val track = trackById(importSession.trackId) ?: return
        fetchImportLyrics(track)
    }

    /** 只为面板中的曲目获取歌词：更新面板状态并写入歌词缓存，不影响正在播放的曲目。 */
    private fun fetchImportLyrics(track: Track, subtitleFromResolve: String? = null) {
        importLyricToken += 1
        val token = importLyricToken
        importLyricJob?.cancel()
        importSession = importSession.copy(lyricLoading = true, lyricFailure = null, lyricSource = null)
        val subtitle = subtitleFromResolve ?: subtitleUrls[track.id]

        importLyricJob = scope.launch {
            lyricsRepository.autoMatch(track, subtitle)
                .onSuccess { document ->
                    if (token != importLyricToken) return@onSuccess
                    lyricFailedTrackIds.remove(track.id)
                    importSession = importSession.copy(
                        lyricLoading = false,
                        lyricFailure = null,
                        lyricSource = document.sourceLabel.ifBlank { "本地歌词" },
                    )
                }
                .onFailure { error ->
                    if (token != importLyricToken) return@onFailure
                    lyricFailedTrackIds += track.id
                    AppLog.warn("lyrics", "取词失败：${track.title} / ${error.message}")
                    importSession = importSession.copy(
                        lyricLoading = false,
                        lyricSource = null,
                        lyricFailure = error.message?.takeIf { it.isNotBlank() } ?: "没有取到歌词",
                    )
                }
        }
    }

    fun importFromClipboard(clipText: String?) {
        val text = clipText?.takeIf { BilibiliLinks.looksPlayable(it) }
        if (text == null) {
            importState = ImportState.Failure("剪贴板里没有可解析的哔哩哔哩链接")
            return
        }
        input = text
        submitInput(text)
    }

    // 本地音频直接使用持久化 URI 播放
    // agents see: .agents/memories/codes/platform-LocalAudio.md#本地音频导入与播放
    /** 打开系统文件选择器选择本地音频；获得 URI 后逐个读取标签并写入曲库。 */
    fun chooseLocalAudioFiles() {
        if (localImportBusy) return
        pickLocalAudioFiles { uris ->
            if (uris.isNotEmpty()) importLocalSongs(uris)
        }
    }

    /**
     * 导入一批本地音频：读取标签与内嵌封面，跳过已在曲库的曲目，
     * 能匹配分享歌单占位时替换占位；完成后在后台依次预取歌词。
     */
    private fun importLocalSongs(uris: List<String>) {
        if (localImportBusy) return
        localImportBusy = true
        AppLog.info("import", "导入本地音频：${uris.size} 个文件")

        scope.launch {
            var added = 0
            var skipped = 0
            var failed = 0
            val imported = mutableListOf<Track>()

            try {
                for (uri in uris.distinct()) {
                    val id = localTrackId(uri)
                    if (library.tracks.any { it.id == id || it.localAudioUri == uri }) {
                        skipped++
                        continue
                    }
                    val metadata = runCatching { readLocalAudioMetadata(uri, id) }.getOrNull()
                    if (metadata == null) {
                        failed++
                        AppLog.warn("import", "本地音频解析失败：$uri")
                        continue
                    }

                    val base = Track(
                        id = id,
                        bvid = null,
                        pageUrl = "",
                        localAudioUri = uri,
                        title = metadata.title.trim().ifBlank { "本地音频" },
                        artist = metadata.artist.trim(),
                        album = metadata.album.trim(),
                        coverUrl = metadata.coverUrl,
                        durationMs = metadata.durationMs,
                        addedAtMs = nowMs(),
                        metadataSource = "本地文件",
                    ).withParsedArtists()

                    val claimed = findPlaceholderToClaim(library.tracks, base.title, base.artist)
                    if (claimed != null) {
                        library = library.copy(
                            tracks = library.tracks.filterNot { it.id == claimed.id } + base,
                            playlists = replacePlaylistTrackId(
                                library.playlists,
                                fromId = claimed.id,
                                toId = base.id,
                            ),
                        )
                    } else {
                        library = library.copy(tracks = library.tracks + base)
                    }
                    added++
                    imported += base
                    AppLog.info("import", "本地歌曲解析成功：${base.title}")
                }
            } finally {
                localImportBusy = false
            }

            if (added > 0) persistLibrary()
            if (added > 0) {
                val parts = buildList {
                    add("已导入 $added 首本地歌曲")
                    if (skipped > 0) add("跳过 $skipped 首已存在")
                    if (failed > 0) add("$failed 首解析失败")
                }
                notify(parts.joinToString("，"))
            } else {
                notify(
                    when {
                        skipped > 0 && failed == 0 -> "本地歌曲已在曲库中"
                        failed > 0 -> "未能解析本地音频，请确认是有效的音频文件"
                        else -> "没有可导入的本地音频"
                    },
                )
            }

            if (imported.isNotEmpty()) prefetchLocalLyrics(imported)
        }
    }

    /** 依次为刚导入的本地歌曲匹配歌词并写入缓存，不阻塞导入结果的提示。 */
    private fun prefetchLocalLyrics(tracks: List<Track>) {
        scope.launch {
            for (track in tracks) {
                if (lyricsRepository.cached(track) != null) continue
                lyricsRepository.autoMatch(track, null)
                    .onSuccess { lyricFailedTrackIds.remove(track.id) }
                    .onFailure { error ->
                        lyricFailedTrackIds += track.id
                        AppLog.warn("lyrics", "本地歌曲取词失败：${track.title} / ${error.message}")
                    }
                delay(LOCAL_LYRIC_INTERVAL_MS)
            }
        }
    }

    // 取词失败后修改元数据会自动重搜歌词
    // agents see: .agents/memories/codes/ui-ImportMusicSheet.md#元数据变更后自动重搜歌词
    /** 曲目元数据被手动修改或匹配后，若之前获取歌词失败则用新信息重新搜索。 */
    private fun onTrackMetadataChanged(updated: Track) {
        if (updated.id !in lyricFailedTrackIds) return
        when {
            lyricsTrackId == updated.id && lyricState is LyricLoadState.Failure ->
                loadLyrics(updated, subtitleUrls[updated.id])

            importSession.visible && importSession.trackId == updated.id ->
                fetchImportLyrics(updated)

            else -> prefetchLyrics(updated)
        }
    }

    /** 曲目不是当前播放项且不在导入面板中时，重新搜索一次歌词并写入缓存，不修改当前歌词显示。 */
    private fun prefetchLyrics(track: Track) {
        scope.launch {
            lyricsRepository.autoMatch(track, subtitleUrls[track.id])
                .onSuccess { lyricFailedTrackIds.remove(track.id) }
                .onFailure { error ->
                    AppLog.warn("lyrics", "按新元数据重搜失败：${track.title} / ${error.message}")
                }
        }
    }

    fun clearError() {
        if (importState is ImportState.Failure) importState = ImportState.Idle
    }

    // 播放上下文须由调用方显式传入
    // agents see: .agents/memories/codes/state-FollowAppState.md#续播位置与播放上下文
    /**
     * 播放一首曲目，默认从头开始。
     *
     * 若该曲目正在播放，只切换到播放页，不重新开始。
     * 不会自动从暂停点继续，需要续播时使用 [resumeFrom]。
     */
    fun play(track: Track, restart: Boolean = false, context: List<String>? = null) {
        val currentId = pendingTrackId ?: playback.value.trackId
        if (!restart && currentId == track.id) {
            // 点击正在播放的曲目只切换到播放页，不清除当前收听所属的歌单。
            navigateTo(Screen.Player)
            return
        }
        // 通用入口默认不归属任何歌单；从歌单开始播放的路径会在调用后设置归属。
        listeningPlaylistId = null
        playFrom(track, startPositionMs = 0L, context = context)
    }

    /** 从上次暂停处继续；没有可用的暂停点时等同于 [play]。 */
    fun resumeFrom(track: Track) {
        playFrom(track, startPositionMs = resumePointOf(track))
    }

    /**
     * 曲目当前的续播位置。不足 3 秒或距结尾不足 5 秒时返回 0，
     * 界面据此决定是否显示「继续上次」入口。
     */
    fun resumePointOf(track: Track): Long = resumePointMs(track)

    /** 换曲与设置起点的公共逻辑：解析音轨后从 [startPositionMs] 开始播放。 */
    private fun playFrom(track: Track, startPositionMs: Long, context: List<String>? = null) {
        listeningPlaylistId = null
        val requestToken = ++playRequestToken
        pendingTrackId = track.id.takeIf { it != playback.value.trackId }
        // 切换到缓存曲目或本地曲目时不会进入 Loading，需要先清除之前解析的加载状态。
        if (!importSession.loading && importState is ImportState.Loading) importState = ImportState.Idle
        navigateTo(Screen.Player)
        // 没有显式上下文（用户只点击单首曲目）时，以该曲目开头随机生成队列，
        // 避免队列只有一首歌或总是按曲库顺序播放。
        playContext = context ?: shuffledQueueAround(track.id)

        val cached = resolved[track.id]
        if (cached != null) {
            Playback.controller.playQueue(listOf(cached), 0, startPositionMs)
            loadLyrics(track, subtitleUrls[track.id])
            prepareNext(track.id)
            return
        }

        if (track.isLocal) {
            val playable = PlayableTrack(track, track.localAudioUri.orEmpty())
            resolved[track.id] = playable
            Playback.controller.playQueue(listOf(playable), 0, startPositionMs)
            loadLyrics(track, null)
            prepareNext(track.id)
            return
        }

        importState = ImportState.Loading
        scope.launch {
            runCatching { BilibiliApi.resolve(track.pageUrl) }
                .onSuccess { result ->
                    if (requestToken != playRequestToken) return@onSuccess
                    importState = ImportState.Idle
                    val playable = result.playable.copy(
                        track = mergeMetadata(result.playable.track, track),
                    )
                    resolved[track.id] = playable
                    subtitleUrls[track.id] = result.subtitleUrl

                    if (track.id != playback.value.trackId) pendingTrackId = track.id
                    Playback.controller.playQueue(listOf(playable), 0, startPositionMs)
                    loadLyrics(track, result.subtitleUrl)
                    prepareNext(track.id)
                }
                .onFailure { error ->
                    if (requestToken != playRequestToken) return@onFailure
                    if (pendingTrackId == track.id) pendingTrackId = null
                    AppLog.error("play", "音轨解析失败：${track.title}", error)
                    importState = ImportState.Failure(error.message ?: "音轨解析失败")
                }
        }
    }

    // ---------------------------------------------------------------- 播放队列

    /** 队列里当前曲目之后的曲目，按播放顺序，已去掉屏蔽项。 */
    fun upcomingQueue(): List<Track> {
        val currentId = playback.value.trackId
        val order = playContext.ifEmpty { tracksWithSource().map { it.id } }
        val start = order.indexOf(currentId).let { if (it < 0) -1 else it }
        return order.drop(start + 1)
            .filterNot { it in hiddenFromQueue }
            .mapNotNull { trackById(it) }
    }

    /**
     * 将队列中的一首曲目上移或下移一个位置，跨过屏蔽项时使用最近的可交换项。
     *
     * [commit] 为 false 时只修改内存顺序：拖动过程中每次越过一行都会调用，
     * 每次都清空队列并重排会触发预解析与网络请求，导致拖动卡顿。
     */
    fun moveQueueItem(track: Track, delta: Int, commit: Boolean = true) {
        val order = playContext.toMutableList()
        val index = order.indexOf(track.id)
        if (index < 0) return

        var target = index + delta
        while (target in order.indices && order[target] in hiddenFromQueue) {
            target += delta
        }
        if (target !in order.indices) return

        order.removeAt(index)
        order.add(target, track.id)
        playContext = order
        if (commit) refreshUpcomingQueue()
    }

    /** 拖动结束后调用，把手势期间的多次移动一次性同步到播放器。 */
    fun commitQueueOrder() {
        refreshUpcomingQueue()
    }

    /** 从本次播放队列中屏蔽一首曲目；曲库中的条目不受影响，下次播放仍会出现。 */
    fun hideFromQueue(track: Track) {
        hiddenFromQueue = hiddenFromQueue + track.id
        refreshUpcomingQueue()
        notify("已从队列移除《${track.title}》")
    }

    /** 撤销全部屏蔽。 */
    fun restoreQueue() {
        if (hiddenFromQueue.isEmpty()) return
        hiddenFromQueue = emptySet()
        refreshUpcomingQueue()
    }

    /** 重新随机生成播放队列，把当前曲目放在最前面。 */
    fun regenerateQueue() {
        val currentId = playback.value.trackId ?: return
        playContext = shuffledQueueAround(currentId)
        hiddenFromQueue = emptySet()
        refreshUpcomingQueue()
        notify("已按曲库重新生成队列")
    }

    /** 当前曲目排在首位，其余曲目随机排列。 */
    private fun shuffledQueueAround(trackId: String): List<String> {
        val others = tracksWithSource().map { it.id }
            .filter { it != trackId }
            .shuffled()
        return listOf(trackId) + others
    }

    fun openQueuePanel(mode: QueuePanel) {
        queuePanel = mode
    }

    fun closeQueuePanel() {
        queuePanel = QueuePanel.Hidden
    }

    /**
     * 队列被编辑后重新设置播放器中的待播曲目。
     *
     * 播放器只持有当前曲目与预排的一首，因此清空待播后重新补充一首即可，
     * 正在播放的曲目不受影响。
     */
    private fun refreshUpcomingQueue() {
        queuePrefetchToken += 1
        Playback.controller.clearUpcoming()
        prepared.clear()
        playback.value.trackId?.let { prepareNext(it) }
    }

    /** 从曲库第一首开始按曲库顺序播放；占位曲目不参与。 */
    fun playAll() {
        val tracks = tracksWithSource()
        val first = tracks.firstOrNull() ?: return
        play(first, context = tracks.map { it.id })
    }

    /**
     * 从曲库随机选择一首开始播放，后续队列同样按曲库随机排列。
     *
     * 避开当前曲目：选到同一首时 [play] 只会跳转到播放页，不会重新开始播放。
     */
    fun shuffleAll() {
        val tracks = tracksWithSource()
        if (tracks.isEmpty()) return
        val currentId = pendingTrackId ?: playback.value.trackId
        val candidates = tracks.filter { it.id != currentId }.ifEmpty { tracks }
        play(candidates.random())
    }

    fun playPlaylist(playlist: Playlist) {
        val tracks = playlist.trackIds
            .mapNotNull { id -> trackById(id) }
            .filterNot { it.pendingSource }
        val first = tracks.firstOrNull() ?: return
        play(first, context = tracks.map { it.id })
        // 这次收听记到该歌单上，与曲库中逐曲的时长分开累计。
        listeningPlaylistId = playlist.id
    }

    /** 在歌单详情中播放一首曲目：队列按歌单顺序生成，收听时长也记在该歌单上。 */
    fun playFromPlaylist(playlist: Playlist, track: Track) {
        if (track.pendingSource) return
        val order = playlist.trackIds
            .mapNotNull { id -> trackById(id) }
            .filterNot { it.pendingSource }
            .map { it.id }
        play(track, context = order.takeIf { it.isNotEmpty() })
        listeningPlaylistId = playlist.id
    }

    /** 调整曲库内顺序，歌单顺序不受影响。 */
    fun moveTrack(track: Track, delta: Int) {
        val tracks = library.tracks.toMutableList()
        val index = tracks.indexOfFirst { it.id == track.id }
        val target = index + delta
        if (index < 0 || target !in tracks.indices) return

        val moved = tracks.removeAt(index)
        tracks.add(target, moved)
        library = library.copy(tracks = tracks)
        persistLibrary()
    }

    fun removeTrack(track: Track) {
        val playing = playback.value.trackId == track.id
        if (pendingTrackId == track.id) {
            pendingTrackId = null
            playRequestToken += 1
            if (!importSession.loading && importState is ImportState.Loading) {
                importState = ImportState.Idle
            }
        }

        library = library.copy(
            tracks = library.tracks.filterNot { it.id == track.id },
            playlists = library.playlists.map { playlist ->
                playlist.copy(trackIds = playlist.trackIds.filterNot { it == track.id })
            },
        )
        resolved.remove(track.id)
        subtitleUrls.remove(track.id)
        prepared.remove(track.id)
        queuePrefetchToken += 1
        lyricsRepository.invalidate(track)
        if (track.isLocal) deleteLocalCover(track.coverUrl)

        // 移出正在播放的曲目时必须同时停止播放器，
        // 否则界面显示未在播放但声音仍在输出。
        if (playing) {
            lyricRequestToken += 1
            lyrics = null
            lyricsTrackId = null
            lyricState = LyricLoadState.Idle
            Playback.controller.stop()
        }

        persistLibrary()
    }

    fun navigateTo(target: Screen) {
        // 曲库为空时播放页没有可播放内容；有曲目就允许进入，
        // 因为刚提交导入时播放快照尚未更新。
        if (target is Screen.Player && tracksWithSource().isEmpty()) return
        screen = target
    }

    /** 切换曲库分区内的页面，由顶部选项点击和左右滑动触发。 */
    fun selectLibraryPage(page: LibraryPage) {
        libraryPage = page
    }

    /**
     * 曲库的列表或网格显示模式。
     *
     * 保存在曲库数据中而非界面状态：进出播放页会重建整个分区，
     * 使用 `rememberSaveable` 时子树被移除后无法恢复。
     */
    val libraryGrid: Boolean get() = library.libraryGrid

    fun toggleLibraryGrid() {
        library = library.copy(libraryGrid = !library.libraryGrid)
        persistLibrary()
    }

    /** 曲库的排序方式，随曲库一起保存到文件。 */
    val librarySort: LibrarySort get() = library.librarySort

    fun selectLibrarySort(sort: LibrarySort) {
        if (library.librarySort == sort) return
        library = library.copy(librarySort = sort)
        persistLibrary()
    }

    /** 返回上一级，返回 false 表示交由系统处理。 */
    fun back(): Boolean {
        if (artistPicker.visible) {
            dismissArtistPicker()
            return true
        }
        if (popDetail()) return true

        return when (screen) {
            is Screen.Player -> {
                screen = lastTab
                true
            }

            // 悬浮歌词样式是设置的下级页面。
            is Screen.FloatingLyrics -> {
                screen = Screen.Settings
                true
            }

            // 歌单详情是曲库的下级页面，返回时回到曲库并停在歌单页。
            is Screen.PlaylistDetail -> {
                screen = Screen.Library
                libraryPage = LibraryPage.Playlists
                true
            }

            else -> false
        }
    }

    // ---------------------------------------------------------------- 新手引导

    /** 完成或跳过引导：关闭浮层、记录已完成并回到曲库。 */
    fun finishOnboarding() {
        onboardingVisible = false
        if (!onboardingCompleted) {
            onboardingCompleted = true
            OnboardingStore.save(OnboardingState(completed = true))
        }
        navigateTo(Screen.Library)
    }

    /** 在设置中重新查看引导：只打开浮层，不改变完成状态。 */
    fun reopenOnboarding() {
        onboardingVisible = true
    }

    // ---------------------------------------------------------------- 音频处理

    /** 调整音频参数时只更新内存与运行时，不逐帧写入文件。 */
    fun previewAudioSettings(settings: AudioProcessingSettings) {
        if (audioSettings == settings) return
        audioSettings = settings
        AudioProcessingRuntime.update(settings)
    }

    /** 松手或切换开关后保存到文件。 */
    fun commitAudioSettings() {
        AudioSettingsStore.save(audioSettings)
    }

    fun setNormalizeEnabled(enabled: Boolean) {
        applyAudioSettings(audioSettings.copy(normalizeEnabled = enabled))
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        applyAudioSettings(audioSettings.copy(crossfadeEnabled = enabled))
    }

    private fun applyAudioSettings(settings: AudioProcessingSettings) {
        previewAudioSettings(settings)
        commitAudioSettings()
    }

    // ---------------------------------------------------------------- 外观

    fun selectThemeMode(mode: ThemeMode) {
        if (appearance.themeMode == mode) return
        updateAppearance(appearance.copy(themeMode = mode))
    }

    /** 拖动外观滑杆时只修改内存，松手后才写入文件。 */
    fun previewAppearance(settings: AppearanceSettings) {
        if (appearance == settings) return
        appearance = settings
        syncPanelRhythm(settings)
    }

    fun commitAppearance() {
        AppearanceStore.save(appearance)
    }

    fun setPanelRhythmEnabled(enabled: Boolean) {
        updateAppearance(appearance.copy(panelRhythmEnabled = enabled))
    }

    fun selectColorSource(source: ColorSource) {
        if (appearance.colorSource == source) return
        updateAppearance(appearance.copy(colorSource = source))
    }

    // ---------------------------------------------------------------- 悬浮歌词

    fun setFloatingLyricsEnabled(enabled: Boolean) {
        if (floatingLyrics.enabled == enabled) return
        updateFloatingLyrics(floatingLyrics.copy(enabled = enabled))
    }

    /**
     * 设置悬浮歌词位置锁定。
     *
     * 锁定后浮层不接收触摸，解锁入口只有这里和通知栏，
     * 因此该开关必须始终可点击，不能随浮层运行状态禁用。
     */
    fun setFloatingLyricsLocked(locked: Boolean) {
        if (floatingLyrics.locked == locked) return
        updateFloatingLyrics(floatingLyrics.copy(locked = locked))
    }

    /** 拖动滑杆时只修改内存中的样式，避免每帧写入文件。 */
    fun previewFloatingLyricsStyle(style: FloatingLyricsStyle) {
        floatingLyrics = floatingLyrics.copy(style = style)
    }

    /** 松手或选择选项后保存到文件，并通知浮层重新读取。 */
    fun commitFloatingLyricsStyle() {
        updateFloatingLyrics(floatingLyrics)
    }

    fun updateFloatingLyricsStyle(style: FloatingLyricsStyle) {
        floatingLyrics = floatingLyrics.copy(style = style)
        updateFloatingLyrics(floatingLyrics)
    }

    /** 从磁盘重新读取：在通知栏关闭浮层后，界面开关要同步为关闭。 */
    fun refreshFloatingLyrics() {
        floatingLyrics = FloatingLyricsStore.load()
    }

    fun resetFloatingLyricsStyle() {
        updateFloatingLyrics(floatingLyrics.copy(style = FloatingLyricsStyle()))
    }

    fun openFloatingLyricsStyle() {
        navigateTo(Screen.FloatingLyrics)
    }

    private fun updateFloatingLyrics(settings: FloatingLyricsSettings) {
        floatingLyrics = settings
        FloatingLyricsStore.save(settings)
        // 浮层运行时立即生效；未运行时只保存设置。
        FloatingLyricsHost.refresh()
    }

    fun selectPreset(preset: PresetPalette) {
        if (appearance.preset == preset && appearance.colorSource == ColorSource.Preset) return
        updateAppearance(appearance.copy(preset = preset, colorSource = ColorSource.Preset))
    }

    fun selectBackdrop(style: BackdropStyle) {
        if (appearance.backdrop == style) return
        updateAppearance(appearance.copy(backdrop = style))
    }

    private fun updateAppearance(settings: AppearanceSettings) {
        appearance = settings
        syncPanelRhythm(settings)
        AppearanceStore.save(settings)
    }

    /** 关闭面板律动时同时停止音频侧的律动分析，避免无谓消耗。 */
    private fun syncPanelRhythm(settings: AppearanceSettings) {
        MusicRhythm.enabled = settings.panelRhythmEnabled
        if (!settings.panelRhythmEnabled) MusicRhythm.silence()
    }

    // ---------------------------------------------------------------- 歌手资料

    /** 获取歌手头像与简介，优先使用会话内缓存和磁盘缓存。 */
    fun loadArtistProfile(artistName: String) {
        // 接口按单个艺人检索，整串「A/B/C」无法搜到，因此取第一位作者。
        val name = ArtistNames.primary(artistName)
        if (name.isEmpty()) return
        if (artistProfile.artistName == name && (artistProfile.loading || artistProfile.profile != null)) return

        val token = ++profileRequestToken
        artistProfileCache[name]?.let { cached ->
            artistProfile = ArtistProfileState(artistName = name, profile = cached)
            return
        }

        artistProfile = ArtistProfileState(artistName = name, loading = true)
        scope.launch {
            // 目录缓存的读写都在后台执行，回到主线程时再校验请求编号。
            val cached = withContext(Dispatchers.Default) {
                RemoteCatalogStore.loadArtistProfileByName(name)
            }
            if (token != profileRequestToken) return@launch
            if (cached != null) {
                artistProfileCache[name] = cached.profile
                artistProfile = ArtistProfileState(artistName = name, profile = cached.profile)
                if (RemoteCatalogStore.isFresh(cached.fetchedAtMs)) return@launch
            }

            val hadCache = cached != null
            runCatching { ArtistProfiles.fetch(name) }
                .onSuccess { profile ->
                    if (token != profileRequestToken) return@onSuccess
                    if (profile == null) {
                        if (!hadCache) {
                            artistProfile = ArtistProfileState(artistName = name, failure = "没有找到这位歌手的资料")
                        }
                        return@onSuccess
                    }
                    artistProfileCache[name] = profile
                    withContext(Dispatchers.Default) {
                        RemoteCatalogStore.saveArtistProfile(profile)
                        RemoteCatalogStore.saveArtistProfileByName(profile)
                    }
                    if (token != profileRequestToken) return@onSuccess
                    artistProfile = ArtistProfileState(artistName = name, profile = profile)
                }
                .onFailure { error ->
                    if (token != profileRequestToken) return@onFailure
                    AppLog.warn("artist", "歌手资料获取失败：$name / ${error.message}")
                    if (!hadCache) {
                        artistProfile = ArtistProfileState(
                            artistName = name,
                            failure = error.message?.takeIf { it.isNotBlank() } ?: "歌手资料获取失败",
                        )
                    }
                }
        }
    }

    // ---------------------------------------------------------------- 艺术家与专辑详情

    /** 打开艺术家详情层；已有 id 时直接用它，否则按名字解析。 */
    fun openArtist(name: String, artistId: Long? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        pushDetail(DetailPage.Artist(clean, artistId))
    }

    /** 打开专辑详情页；本地曲目只有专辑名时传入空 id，进入后再按名称解析。 */
    fun openAlbum(albumId: Long? = null, name: String, artist: String = "") {
        if (albumId == null && name.isBlank()) return
        pushDetail(DetailPage.Album(name = name.trim(), artist = artist.trim(), albumId = albumId))
    }

    /** 点击整块入口时，有多位艺人则打开选择面板，只有一位则直接打开。 */
    fun openArtistPicker(artists: List<ArtistRef>) {
        val cleaned = artists.filter { it.name.isNotBlank() }
        when (cleaned.size) {
            0 -> return
            1 -> {
                openArtist(cleaned[0].name, cleaned[0].id)
                return
            }
        }
        artistPicker = ArtistPickerState(visible = true, artists = cleaned)
    }

    fun dismissArtistPicker() {
        artistPicker = ArtistPickerState()
    }

    fun pickArtist(artist: ArtistRef) {
        artistPicker = ArtistPickerState()
        openArtist(artist.name, artist.id)
    }

    /** 关闭最上层的详情页；返回 false 表示详情层已空。 */
    fun popDetail(): Boolean {
        if (detailStack.isEmpty()) return false
        detailToken += 1
        detailStack = detailStack.dropLast(1)
        // 栈为空时不清空详情数据：退出动画期间仍需绘制上一页，下次打开会重新覆盖。
        when (val top = detailStack.lastOrNull()) {
            null -> Unit
            is DetailPage.Artist -> loadArtistDetail(top)
            is DetailPage.Album -> loadAlbumDetail(top)
        }
        return true
    }

    /** 刷新最上层详情页，忽略缓存有效期重新请求。 */
    fun refreshTopDetail() {
        when (val top = detailStack.lastOrNull()) {
            is DetailPage.Artist -> loadArtistDetail(top, forceRefresh = true)
            is DetailPage.Album -> loadAlbumDetail(top, forceRefresh = true)
            null -> Unit
        }
    }

    fun loadMoreArtistAlbums() {
        val state = artistDetail
        val artistId = state.artistId ?: return
        if (state.loadingMoreAlbums || !state.albumsHasMore) return
        val token = detailToken
        scope.launch { fetchArtistAlbums(artistId, offset = state.albums.size, replace = false, token = token) }
    }

    fun loadMoreArtistSongs() {
        val state = artistDetail
        val artistId = state.artistId ?: return
        if (state.loadingMoreSongs || !state.songsHasMore) return
        val token = detailToken
        scope.launch { fetchArtistSongs(artistId, offset = state.songs.size, replace = false, token = token) }
    }

    /** 用本地曲库中的曲目播放远程歌曲；找不到时提示需要数据来源，不自动抓取音频。 */
    fun playRemoteSong(song: RemoteSong) {
        val matched = matchLocalTrack(library.tracks, song)
        if (matched == null) {
            notify("需要数据来源：先在曲库导入《${song.title}》的链接")
            return
        }
        play(matched)
    }

    private fun pushDetail(page: DetailPage) {
        detailStack = detailStack + page
        when (page) {
            is DetailPage.Artist -> loadArtistDetail(page)
            is DetailPage.Album -> loadAlbumDetail(page)
        }
    }

    private fun isCurrentDetail(page: DetailPage, token: Long): Boolean =
        token == detailToken && detailStack.lastOrNull() == page

    private fun loadArtistDetail(page: DetailPage.Artist, forceRefresh: Boolean = false) {
        detailToken += 1
        val token = detailToken
        artistDetail = if (forceRefresh) {
            artistDetail.copy(refreshing = true)
        } else {
            ArtistDetailState(name = page.name, artistId = page.artistId)
        }
        scope.launch { runArtistDetailLoad(page, forceRefresh, token) }
    }

    private suspend fun runArtistDetailLoad(page: DetailPage.Artist, forceRefresh: Boolean, token: Long) {
        if (!isCurrentDetail(page, token)) return
        val name = page.name
        var id = page.artistId
        val cachedByName = if (id == null) {
            withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistProfileByName(name) }
        } else {
            null
        }
        if (id == null) id = cachedByName?.profile?.artistId

        val cachedProfile = (id?.let { artistId ->
            withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistProfile(artistId) }
        }) ?: cachedByName
        val cachedAlbums = id?.let { artistId ->
            withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistAlbums(artistId) }
        }
        val cachedSongs = id?.let { artistId ->
            withContext(Dispatchers.Default) { RemoteCatalogStore.loadArtistSongs(artistId) }
        }
        if (cachedProfile != null || cachedAlbums != null || cachedSongs != null) {
            artistDetail = artistDetail.copy(
                artistId = id ?: artistDetail.artistId,
                profile = cachedProfile?.profile ?: artistDetail.profile,
                albums = cachedAlbums?.albums ?: artistDetail.albums,
                albumsHasMore = cachedAlbums?.hasMore ?: artistDetail.albumsHasMore,
                songs = cachedSongs?.songs ?: artistDetail.songs,
                songsTotal = cachedSongs?.total ?: artistDetail.songsTotal,
                songsHasMore = cachedSongs?.hasMore ?: artistDetail.songsHasMore,
            )
        }

        val profileFresh = !forceRefresh && cachedProfile?.let { RemoteCatalogStore.isFresh(it.fetchedAtMs) } == true
        val albumsFresh = !forceRefresh && cachedAlbums?.let { RemoteCatalogStore.isFresh(it.fetchedAtMs) } == true
        val songsFresh = !forceRefresh && cachedSongs?.let { RemoteCatalogStore.isFresh(it.fetchedAtMs) } == true
        if (id != null && profileFresh && albumsFresh && songsFresh) {
            if (isCurrentDetail(page, token)) artistDetail = artistDetail.copy(refreshing = false)
            return
        }

        if (id == null || !profileFresh) {
            if (isCurrentDetail(page, token)) {
                artistDetail = artistDetail.copy(profileLoading = true, profileFailure = null)
            }
            val fetched = runCatching {
                if (id != null) ArtistProfiles.fetchById(id, name) else ArtistProfiles.fetch(name)
            }
            val profile = fetched.getOrNull()
            if (!isCurrentDetail(page, token)) return
            if (profile != null) {
                id = profile.artistId ?: id
                artistProfileCache[profile.name] = profile
                withContext(Dispatchers.Default) {
                    RemoteCatalogStore.saveArtistProfile(profile)
                    RemoteCatalogStore.saveArtistProfileByName(profile)
                }
                artistDetail = artistDetail.copy(
                    artistId = id,
                    profile = profile,
                    profileLoading = false,
                    profileFailure = null,
                )
            } else {
                val message = fetched.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                    ?: "没有找到这位歌手的资料"
                AppLog.warn("artist", "艺术家详情拉取失败：$name / $message")
                artistDetail = artistDetail.copy(
                    artistId = id,
                    profileLoading = false,
                    profileFailure = if (artistDetail.profile != null) null else message,
                )
                if (id == null) {
                    artistDetail = artistDetail.copy(refreshing = false)
                    return
                }
            }
        }

        val artistId = id ?: run {
            if (isCurrentDetail(page, token)) {
                artistDetail = artistDetail.copy(refreshing = false, profileLoading = false)
            }
            return
        }
        if (!albumsFresh) fetchArtistAlbums(artistId, offset = 0, replace = true, token = token)
        if (!songsFresh) fetchArtistSongs(artistId, offset = 0, replace = true, token = token)
        if (isCurrentDetail(page, token)) artistDetail = artistDetail.copy(refreshing = false)
    }

    private suspend fun fetchArtistAlbums(artistId: Long, offset: Int, replace: Boolean, token: Long) {
        if (!isCurrentArtistLoad(artistId, token)) return
        if (replace) {
            artistDetail = artistDetail.copy(albumsLoading = true, albumsFailure = null, loadingMoreAlbums = false)
        } else {
            if (artistDetail.loadingMoreAlbums) return
            artistDetail = artistDetail.copy(loadingMoreAlbums = true, albumsFailure = null)
        }

        runCatching { NeteaseCatalog.albums(artistId, offset) }
            .onSuccess { page ->
                if (!isCurrentArtistLoad(artistId, token)) return
                val merged = ((if (replace) emptyList() else artistDetail.albums) + page.items)
                    .distinctBy { it.id }
                withContext(Dispatchers.Default) {
                    RemoteCatalogStore.saveArtistAlbums(artistId, merged, page.hasMore)
                }
                artistDetail = artistDetail.copy(
                    albums = merged,
                    albumsHasMore = page.hasMore,
                    albumsLoading = false,
                    loadingMoreAlbums = false,
                    albumsFailure = null,
                )
            }
            .onFailure { error ->
                if (!isCurrentArtistLoad(artistId, token)) return
                val message = error.message?.takeIf { it.isNotBlank() } ?: "专辑列表拉取失败"
                AppLog.warn("artist", "歌手专辑拉取失败：$artistId / $message")
                // 首次拉取且有旧缓存时不提示错误；翻页失败要显示错误，
                // 避免滚动到底部时自动重试形成循环。
                val keepStaleSilently = replace && artistDetail.albums.isNotEmpty()
                artistDetail = artistDetail.copy(
                    albumsLoading = false,
                    loadingMoreAlbums = false,
                    albumsFailure = if (keepStaleSilently) null else message,
                )
            }
    }

    private suspend fun fetchArtistSongs(artistId: Long, offset: Int, replace: Boolean, token: Long) {
        if (!isCurrentArtistLoad(artistId, token)) return
        if (replace) {
            artistDetail = artistDetail.copy(songsLoading = true, songsFailure = null, loadingMoreSongs = false)
        } else {
            if (artistDetail.loadingMoreSongs) return
            artistDetail = artistDetail.copy(loadingMoreSongs = true, songsFailure = null)
        }

        runCatching { NeteaseCatalog.songs(artistId, offset) }
            .onSuccess { page ->
                if (!isCurrentArtistLoad(artistId, token)) return
                val merged = ((if (replace) emptyList() else artistDetail.songs) + page.items)
                    .distinctBy { it.id }
                withContext(Dispatchers.Default) {
                    RemoteCatalogStore.saveArtistSongs(artistId, merged, page.total, page.hasMore)
                }
                artistDetail = artistDetail.copy(
                    songs = merged,
                    songsTotal = page.total,
                    songsHasMore = page.hasMore,
                    songsLoading = false,
                    loadingMoreSongs = false,
                    songsFailure = null,
                )
            }
            .onFailure { error ->
                if (!isCurrentArtistLoad(artistId, token)) return
                val message = error.message?.takeIf { it.isNotBlank() } ?: "歌曲列表拉取失败"
                AppLog.warn("artist", "歌手歌曲拉取失败：$artistId / $message")
                val keepStaleSilently = replace && artistDetail.songs.isNotEmpty()
                artistDetail = artistDetail.copy(
                    songsLoading = false,
                    loadingMoreSongs = false,
                    songsFailure = if (keepStaleSilently) null else message,
                )
            }
    }

    private fun isCurrentArtistLoad(artistId: Long, token: Long): Boolean =
        token == detailToken && artistDetail.artistId == artistId

    private fun loadAlbumDetail(page: DetailPage.Album, forceRefresh: Boolean = false) {
        detailToken += 1
        val token = detailToken
        albumDetail = if (forceRefresh) {
            albumDetail.copy(refreshing = true)
        } else {
            AlbumDetailState(name = page.name, artist = page.artist, albumId = page.albumId)
        }
        scope.launch { runAlbumDetailLoad(page, forceRefresh, token) }
    }

    private suspend fun runAlbumDetailLoad(page: DetailPage.Album, forceRefresh: Boolean, token: Long) {
        if (!isCurrentDetail(page, token)) return
        var id = page.albumId
        if (id == null) {
            id = withContext(Dispatchers.Default) {
                RemoteCatalogStore.loadAlbumId(page.artist, page.name)?.id
            }
            if (id == null) {
                if (isCurrentDetail(page, token)) {
                    albumDetail = albumDetail.copy(loading = true, failure = null)
                }
                val resolvedResult = runCatching {
                    NeteaseCatalog.resolveAlbumId(page.artist, page.name)
                }
                val resolved = resolvedResult.getOrNull()
                if (!isCurrentDetail(page, token)) return
                if (resolved == null) {
                    val message = resolvedResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                        ?: "没有找到这张专辑"
                    albumDetail = albumDetail.copy(loading = false, refreshing = false, failure = message)
                    return
                }
                withContext(Dispatchers.Default) {
                    RemoteCatalogStore.saveAlbumId(page.artist, page.name, resolved)
                }
                id = resolved
            }
        }
        val albumId = id

        val cached = withContext(Dispatchers.Default) { RemoteCatalogStore.loadAlbum(albumId) }
        if (cached != null) {
            if (isCurrentDetail(page, token)) {
                albumDetail = albumDetail.copy(
                    albumId = albumId,
                    detail = cached.album,
                    loading = false,
                    failure = null,
                )
            }
            if (!forceRefresh && RemoteCatalogStore.isFresh(cached.fetchedAtMs)) {
                if (isCurrentDetail(page, token)) albumDetail = albumDetail.copy(refreshing = false)
                return
            }
        } else if (isCurrentDetail(page, token)) {
            albumDetail = albumDetail.copy(albumId = albumId, loading = true, failure = null)
        }

        runCatching { NeteaseCatalog.album(albumId) }
            .onSuccess { detail ->
                if (!isCurrentDetail(page, token)) return
                withContext(Dispatchers.Default) { RemoteCatalogStore.saveAlbum(detail) }
                albumDetail = albumDetail.copy(
                    albumId = albumId,
                    detail = detail,
                    loading = false,
                    refreshing = false,
                    failure = null,
                )
            }
            .onFailure { error ->
                if (!isCurrentDetail(page, token)) return
                val message = error.message?.takeIf { it.isNotBlank() } ?: "专辑详情拉取失败"
                AppLog.warn("album", "专辑详情拉取失败：$albumId / $message")
                albumDetail = albumDetail.copy(
                    albumId = albumId,
                    loading = false,
                    refreshing = false,
                    failure = if (albumDetail.detail != null) null else message,
                )
            }
    }

    // ---------------------------------------------------------------- 趋势页

    /** 切换榜单并重新请求；当前榜单正在加载或已有条目时，重复点击不会再次请求。 */
    fun selectChart(target: MusicChart) {
        if (chart.chart == target && (chart.loading || chart.entries.isNotEmpty())) return
        // 切换榜单前先取消旧请求并清除加载状态，否则 loadChart 会因旧请求仍在加载而直接返回。
        chartJob?.cancel()
        chartJob = null
        chartRequestToken += 1
        chart = chart.copy(chart = target, entries = emptyList(), loading = false, failure = null)
        loadChart()
    }

    /** 请求当前榜单；失败时只记录错误信息，不清空已获取的条目。 */
    fun loadChart() {
        if (chart.loading) return

        val target = chart.chart
        val token = ++chartRequestToken
        chart = chart.copy(loading = true, failure = null)
        AppLog.info("chart", "拉取榜单：${target.title}")

        chartJob = scope.launch {
            NeteaseCharts.fetch(target)
                .onSuccess { entries ->
                    if (token != chartRequestToken || chart.chart != target) return@onSuccess
                    chart = chart.copy(loading = false, entries = entries, failure = null)
                    if (entries.isEmpty()) chart = chart.copy(failure = "榜单暂时没有内容")
                }
                .onFailure { error ->
                    if (token != chartRequestToken || chart.chart != target) return@onFailure
                    AppLog.warn("chart", "榜单拉取失败：${error.message}")
                    chart = chart.copy(
                        loading = false,
                        failure = error.message?.takeIf { it.isNotBlank() } ?: "榜单拉取失败",
                    )
                }
        }
    }

    /**
     * 播放榜单条目：只在本地曲库中匹配同一首歌。
     *
     * 榜单不含可播放地址，找不到时提示需要数据来源，不在后台搜索或下载。
     */
    fun playChartEntry(entry: ChartEntry) {
        val matched = matchLocalTrack(tracksWithSource(), entry)
        if (matched == null) {
            notify("需要数据来源：先在曲库导入《${entry.title}》的链接")
            return
        }

        play(matched)
    }

    // ---------------------------------------------------------------- 批量任务

    /** 逐首重新解析音轨；串行执行并留出间隔，避免被接口限流。 */
    fun startBatchResolve(trackIds: List<String>) {
        startBatch(BatchKind.Resolve, trackIds.mapNotNull { trackById(it) })
    }

    /** 逐首按「艺人 + 标题」搜索并写回元数据，选择标题最接近的候选。 */
    fun startBatchMetadata(trackIds: List<String>) {
        startBatch(BatchKind.Metadata, trackIds.mapNotNull { trackById(it) })
    }

    fun cancelBatch() {
        val job = batchJob ?: return
        job.cancel()
        batchJob = null
        batch = batch.copy(running = false, message = "已取消")
        notify("批量任务已取消")
    }

    fun dismissBatch() {
        if (batch.running) return
        batch = BatchState()
    }

    /**
     * 批量任务的统一入口：串行处理队列，逐首更新进度，结束后给出汇总。
     *
     * 每首之间间隔 [BATCH_INTERVAL_MS]，避免短时间密集请求被接口限流。
     */
    private fun startBatch(kind: BatchKind, queue: List<Track>) {
        if (batch.running) return

        if (queue.isEmpty()) {
            notify("没有可执行的曲目")
            return
        }

        batch = BatchState(running = true, kind = kind, total = queue.size)
        AppLog.info("batch", "开始批量${kind.label}：${queue.size} 首")

        batchJob = scope.launch {
            var succeeded = 0
            var failed = 0

            try {
                for (track in queue) {
                    ensureActive()
                    batch = batch.copy(currentTitle = track.title)

                    val ok = runCatching { processOne(kind, track) }.getOrDefault(false)
                    if (ok) succeeded++ else failed++

                    batch = batch.copy(
                        done = batch.done + 1,
                        succeeded = succeeded,
                        failed = failed,
                        currentTitle = track.title,
                    )
                    delay(BATCH_INTERVAL_MS)
                }

                batch = batch.copy(
                    running = false,
                    message = "完成：成功 $succeeded 首，失败 $failed 首",
                )
                AppLog.info("batch", "批量${kind.label}结束：成功 $succeeded，失败 $failed")
                notify("${kind.label}完成：成功 $succeeded，失败 $failed")
            } finally {
                // 取消时也要保存已处理完的曲目，否则这些修改只留在内存里。
                if (succeeded > 0 || failed > 0) persistLibrary()
            }
        }
    }

    /** 按类型处理单首曲目，返回是否成功；异常由调用方计入失败。 */
    private suspend fun processOne(kind: BatchKind, track: Track): Boolean = when (kind) {
        BatchKind.Resolve -> {
            if (track.isLocal) {
                prepared.remove(track.id)
                true
            } else {
                val result = BilibiliApi.resolve(track.pageUrl)
                val playable = result.playable.copy(track = mergeMetadata(result.playable.track, track))
                resolved[track.id] = playable
                subtitleUrls[track.id] = result.subtitleUrl
                prepared.remove(track.id)
                replaceTrack(playable.track, persist = false)
                true
            }
        }

        BatchKind.Metadata -> {
            val term = "${track.artists.firstOrNull().orEmpty()} ${track.title}".trim()
            val candidates = lyricsRepository.search(term)
            val best = pickMetadataCandidate(candidates, track) ?: return false
            val cover = runCatching { lyricsRepository.coverFor(best) }.getOrNull()

            replaceTrack(
                track.copy(
                    title = best.title.ifBlank { track.title },
                    artist = best.artist.ifBlank { track.artist },
                    album = best.album.ifBlank { track.album },
                    coverUrl = cover ?: track.coverUrl,
                    metadataSource = best.provider,
                ).withParsedArtists(),
                persist = false,
            )
            true
        }
    }

    /** 批量匹配的候选评分：标题越接近得分越高，时长差在 30 秒内另有加分。 */
    private fun pickMetadataCandidate(candidates: List<LyricCandidate>, track: Track): LyricCandidate? {
        if (candidates.isEmpty()) return null

        val localTitle = normalizeForMatch(track.title)
        return candidates.maxByOrNull { candidate ->
            val remoteTitle = normalizeForMatch(candidate.title)
            val titleScore = when {
                localTitle.isEmpty() || remoteTitle.isEmpty() -> 0.0
                localTitle == remoteTitle -> 3.0
                localTitle.contains(remoteTitle) || remoteTitle.contains(localTitle) -> 2.0
                else -> 0.0
            }
            val durationScore = if (track.durationMs > 0L && candidate.durationMs > 0L) {
                val diff = kotlin.math.abs(candidate.durationMs - track.durationMs)
                if (diff <= 30_000L) 1.0 - diff / 30_000.0 else 0.0
            } else {
                0.0
            }
            titleScore + durationScore
        }?.takeIf { candidate ->
            normalizeForMatch(candidate.title).let { remote ->
                localTitle.isNotEmpty() && (localTitle == remote || localTitle.contains(remote) || remote.contains(localTitle))
            }
        }
    }

    private fun normalizeForMatch(text: String): String = MATCH_PUNCTUATION.replace(
        MATCH_BRACKET.replace(text.lowercase(), ""),
        "",
    )

    // ---------------------------------------------------------------- 曲目信息维护

    fun openEditTrack(track: Track) {
        edit = TrackEditState(
            track = track,
            title = track.title,
            artist = track.artist,
            album = track.album,
        )
    }

    fun updateEditTitle(value: String) {
        edit = edit.copy(title = value)
    }

    fun updateEditArtist(value: String) {
        edit = edit.copy(artist = value)
    }

    fun updateEditAlbum(value: String) {
        edit = edit.copy(album = value)
    }

    fun closeEditTrack() {
        edit = TrackEditState()
    }

    fun saveEditTrack() {
        val track = edit.track ?: return
        val title = edit.title.trim()
        if (title.isEmpty()) {
            edit = edit.copy(track = track)
            return
        }

        val updated = track.copy(
            title = title,
            artist = edit.artist.trim(),
            album = edit.album.trim(),
        ).withParsedArtists()
        replaceTrack(updated)
        edit = TrackEditState()
        AppLog.info("metadata", "手动修改曲目信息：$title")
        onTrackMetadataChanged(updated)
    }

    fun openMatch(track: Track) {
        // 预填第一位作者：整串「A/B/C 歌名」在歌词和元数据接口中都搜不到。
        val query = "${track.artists.firstOrNull().orEmpty()} ${track.title}".trim()
        match = MatchState(visible = true, trackId = track.id, query = query)
        if (query.isNotBlank()) runMatch(query)
    }

    fun closeMatch() {
        matchRequestToken += 1
        match = match.copy(visible = false)
    }

    fun updateMatchQuery(value: String) {
        match = match.copy(query = value)
    }

    fun runMatch(term: String) {
        if (term.isBlank()) return
        val token = ++matchRequestToken
        match = match.copy(loading = true, message = null)

        scope.launch {
            val results = runCatching { lyricsRepository.search(term) }
                .onFailure { AppLog.error("metadata", "元数据搜索失败", it) }
                .getOrDefault(emptyList())
            if (token != matchRequestToken) return@launch

            match = match.copy(
                loading = false,
                results = results,
                message = if (results.isEmpty()) "没有搜到结果，换一组关键词试试" else null,
            )
        }
    }

    fun applyMatch(candidate: LyricCandidate) {
        val trackId = match.trackId ?: return
        val track = trackById(trackId) ?: return

        val token = ++matchRequestToken
        match = match.copy(loading = true, message = null)
        scope.launch {
            val cover = runCatching { lyricsRepository.coverFor(candidate) }.getOrNull()
            if (token != matchRequestToken) return@launch

            val updated = track.copy(
                title = candidate.title.ifBlank { track.title },
                artist = candidate.artist.ifBlank { track.artist },
                album = candidate.album.ifBlank { track.album },
                coverUrl = cover ?: track.coverUrl,
                metadataSource = candidate.provider,
            ).withParsedArtists()
            replaceTrack(updated)
            match = MatchState()
            AppLog.info("metadata", "匹配元数据：${candidate.title} / ${candidate.artist}")
            onTrackMetadataChanged(updated)
        }
    }

    // ---------------------------------------------------------------- 歌单

    fun playlists(): List<Playlist> = library.playlists

    fun playlistById(id: String?): Playlist? = library.playlists.firstOrNull { it.id == id }

    fun playlistTracks(playlist: Playlist): List<Track> =
        playlist.trackIds.mapNotNull { id -> trackById(id) }

    fun openPlaylistEditor(playlist: Playlist? = null) {
        playlistDialog = PlaylistDialogState(
            visible = true,
            playlistId = playlist?.id,
            name = playlist?.name.orEmpty(),
            description = playlist?.description.orEmpty(),
        )
    }

    /** 从「加入歌单」面板新建歌单，创建后自动加入该曲目。 */
    fun openPlaylistEditorFromPicker(trackId: String) {
        playlistDialog = PlaylistDialogState(
            visible = true,
            pendingTrackId = trackId,
            name = "",
        )
    }

    fun openPlaylistPicker(track: Track) {
        playlistDialog = PlaylistDialogState(visible = true, pickerTrackId = track.id)
    }

    fun updatePlaylistName(value: String) {
        playlistDialog = playlistDialog.copy(name = value)
    }

    fun updatePlaylistDescription(value: String) {
        playlistDialog = playlistDialog.copy(description = value)
    }

    fun closePlaylistDialog() {
        playlistDialog = PlaylistDialogState()
    }

    fun savePlaylistName() {
        val name = playlistDialog.name.trim()
        if (name.isEmpty()) {
            playlistDialog = playlistDialog.copy(message = "歌单名不能为空")
            return
        }

        val editingId = playlistDialog.playlistId
        if (editingId == null) {
            val pending = playlistDialog.pendingTrackId
            val playlist = Playlist(
                id = "pl-${nowMs()}",
                name = name,
                trackIds = listOfNotNull(pending),
                createdAtMs = nowMs(),
            )
            library = library.copy(playlists = library.playlists + playlist)
        } else {
            library = library.copy(
                playlists = library.playlists.map {
                    if (it.id == editingId) {
                        it.copy(name = name, description = playlistDialog.description.trim())
                    } else {
                        it
                    }
                },
            )
        }

        persistLibrary()
        playlistDialog = PlaylistDialogState()
    }

    /** 设置歌单封面；传入 null 表示改回自动，即使用第一首带封面的曲目。 */
    fun setPlaylistCover(playlistId: String, coverUrl: String?) {
        val playlist = playlistById(playlistId) ?: return
        if (playlist.coverUrl == coverUrl) return

        library = library.copy(
            playlists = library.playlists.map {
                if (it.id == playlistId) it.copy(coverUrl = coverUrl) else it
            },
        )
        persistLibrary()
        notify(if (coverUrl == null) "已改回自动封面" else "已更换歌单封面")
    }

    fun deletePlaylist(playlist: Playlist) {
        library = library.copy(playlists = library.playlists.filterNot { it.id == playlist.id })
        pruneUnusedPlaceholders()
        persistLibrary()
        if (screen == Screen.PlaylistDetail(playlist.id)) {
            screen = Screen.Library
            libraryPage = LibraryPage.Playlists
        }
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        library = library.copy(
            playlists = library.playlists.map { playlist ->
                if (playlist.id != playlistId || playlist.contains(trackId)) {
                    playlist
                } else {
                    playlist.copy(trackIds = playlist.trackIds + trackId)
                }
            },
        )
        persistLibrary()
        playlistDialog = PlaylistDialogState()
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        library = library.copy(
            playlists = library.playlists.map { playlist ->
                if (playlist.id != playlistId) playlist
                else playlist.copy(trackIds = playlist.trackIds.filterNot { it == trackId })
            },
        )
        pruneUnusedPlaceholders()
        persistLibrary()
    }

    // ---------------------------------------------------------------- 歌单分享

    /** 曲库中带音频源的曲目；占位曲目只出现在所属歌单中，不计入曲库。 */
    fun tracksWithSource(): List<Track> = library.tracks.filterNot { it.pendingSource }

    /** 打开导出选择面板，默认选中全部歌单，用户可取消不需要的。 */
    fun openPlaylistExport() {
        if (library.playlists.isEmpty()) {
            notify("还没有歌单可导出")
            return
        }
        playlistExport = PlaylistExportState(
            visible = true,
            selectedIds = library.playlists.map { it.id }.toSet(),
        )
    }

    fun togglePlaylistExport(playlistId: String) {
        val selected = playlistExport.selectedIds
        playlistExport = playlistExport.copy(
            selectedIds = if (playlistId in selected) selected - playlistId else selected + playlistId,
        )
    }

    fun closePlaylistExport() {
        playlistExport = PlaylistExportState()
    }

    /** 把选中的歌单写入分享文件，并交给系统分享面板。 */
    fun confirmPlaylistExport() {
        val selected = library.playlists.filter { it.id in playlistExport.selectedIds }
        if (selected.isEmpty()) {
            notify("先勾选要导出的歌单")
            return
        }

        val content = encodeSharedPlaylistFile(
            sharedPlaylistFileOf(selected, library.tracks.associateBy { it.id }),
        )
        val ok = shareSharedPlaylistFile("follow-playlists-${nowMs()}.json", content)
        playlistExport = PlaylistExportState()

        if (ok) {
            AppLog.info("playlist", "导出歌单：${selected.size} 张")
            notify("已准备分享：${selected.size} 张歌单")
        } else {
            AppLog.warn("playlist", "唤起分享面板失败")
            notify("唤不起分享面板")
        }
    }

    /** 从系统文件选择器读取分享文件并导入，用户取消时不提示。 */
    fun pickSharedPlaylist() {
        pickSharedPlaylistFile { text ->
            if (text != null) importSharedPlaylist(text)
        }
    }

    /** 解析分享文件内容，为每张歌单创建只含标题、作者与专辑、待补全元数据的歌单。 */
    fun importSharedPlaylist(text: String) {
        val file = decodeSharedPlaylistFile(text)
        if (file == null) {
            notify("这个文件不是有效的歌单分享")
            return
        }

        val stamp = nowMs()
        val imported = file.playlists
            .mapIndexed { index, shared ->
                importedSharedPlaylistOf(shared, idPrefix = "pl-$stamp-$index", createdAtMs = stamp)
            }
            .filterNotNull()
        if (imported.isEmpty()) {
            notify("分享文件里没有可导入的曲目")
            return
        }

        library = library.copy(
            tracks = library.tracks + imported.flatMap { it.placeholders },
            playlists = library.playlists + imported.map { it.playlist },
        )
        persistLibrary()

        AppLog.info("playlist", "导入分享歌单：${imported.size} 张")
        // 导入后直接进入新歌单详情：从文件「打开方式」进入时用户不在歌单页，可直接查看。
        val single = imported.singleOrNull()
        if (single != null) {
            navigateTo(Screen.PlaylistDetail(single.playlist.id))
            notify("已导入《${single.playlist.name}》：${single.playlist.trackIds.size} 首，先获取元数据")
        } else {
            libraryPage = LibraryPage.Playlists
            navigateTo(Screen.Library)
            notify("已导入 ${imported.size} 张歌单，先获取元数据")
        }
    }

    /**
     * 获取待补全歌单的元数据。
     *
     * 先按标题与作者匹配本机曲库：已有音频源的曲目替换占位并删除占位条目；
     * 未匹配的联网查询一次元数据（专辑与封面），仍查不到则保留占位，等待用户准备音频后替换。
     * 逐首串行并保留间隔，与批量任务相同，避免请求过密。
     */
    fun resolvePlaylistMetadata(playlistId: String) {
        if (playlistMetadataBusy != null) return
        val playlist = playlistById(playlistId) ?: return
        if (!playlist.pendingMetadata) return

        val placeholders = playlistTracks(playlist).filter { it.pendingSource }
        playlistMetadataBusy = playlistId
        AppLog.info("playlist", "获取歌单元数据：${playlist.name}，占位 ${placeholders.size} 首")

        playlistMetadataJob = scope.launch {
            var matched = 0
            var enriched = 0

            try {
                for (placeholder in placeholders) {
                    ensureActive()

                    val local = findLibraryMatchFor(
                        SharedPlaylistTrack(placeholder.title, placeholder.artist, placeholder.album),
                        library.tracks,
                    )
                    if (local != null) {
                        library = library.copy(
                            tracks = library.tracks.filterNot { it.id == placeholder.id },
                            playlists = replacePlaylistTrackId(library.playlists, placeholder.id, local.id),
                        )
                        matched++
                        continue
                    }

                    val term = "${placeholder.artists.firstOrNull().orEmpty()} ${placeholder.title}".trim()
                    val candidates = runCatching { lyricsRepository.search(term) }.getOrDefault(emptyList())
                    val best = pickMetadataCandidate(candidates, placeholder)
                    if (best != null) {
                        val cover = runCatching { lyricsRepository.coverFor(best) }.getOrNull()
                        replaceTrack(
                            placeholder.copy(
                                title = best.title.ifBlank { placeholder.title },
                                artist = best.artist.ifBlank { placeholder.artist },
                                album = best.album.ifBlank { placeholder.album },
                                coverUrl = cover ?: placeholder.coverUrl,
                                metadataSource = best.provider,
                            ).withParsedArtists(),
                            persist = false,
                        )
                        enriched++
                    }
                    delay(BATCH_INTERVAL_MS)
                }

                library = library.copy(
                    playlists = library.playlists.map { item ->
                        if (item.id == playlistId) item.copy(pendingMetadata = false) else item
                    },
                )

                val waiting = placeholders.size - matched
                AppLog.info("playlist", "元数据获取结束：匹配 $matched，补全 $enriched，待补音频源 $waiting")
                notify("元数据获取完成：已有音频源 $matched 首，待补音频源 $waiting 首")
            } finally {
                // 无论成功、失败还是被取消，都要重置忙碌标记并保存已完成的修改。
                playlistMetadataBusy = null
                playlistMetadataJob = null
                persistLibrary()
            }
        }
    }

    /** 清除不再被任何歌单引用的占位曲目，避免删除歌单后这些曲目仍留在曲库文件中。 */
    private fun pruneUnusedPlaceholders() {
        val referenced = library.playlists.flatMap { it.trackIds }.toSet()
        val kept = library.tracks.filterNot { it.pendingSource && it.id !in referenced }
        if (kept.size != library.tracks.size) library = library.copy(tracks = kept)
    }

    // ---------------------------------------------------------------- 歌词

    fun loadLyrics(track: Track, subtitleUrl: String? = null) {
        // 同一首曲目正在获取歌词或已有可用歌词时不重复请求：
        // 列表选歌会同时触发 playFrom 和播放回调，重复请求会多一次清空与网络请求。
        val existingState = lyricState
        if (lyricsTrackId == track.id &&
            (existingState is LyricLoadState.Loading || existingState is LyricLoadState.Ready)
        ) {
            return
        }
        val token = ++lyricRequestToken
        lyricsTrackId = track.id
        lyrics = null
        lyricState = LyricLoadState.Loading

        scope.launch {
            lyricsRepository.autoMatch(track, subtitleUrl ?: subtitleUrls[track.id])
                .onSuccess { document ->
                    if (token != lyricRequestToken || lyricsTrackId != track.id) return@onSuccess
                    lyricFailedTrackIds.remove(track.id)
                    lyrics = document
                    lyricState = LyricLoadState.Ready(document.sourceLabel.ifBlank { "本地歌词" })
                }
                .onFailure { error ->
                    if (token != lyricRequestToken || lyricsTrackId != track.id) return@onFailure
                    lyricFailedTrackIds += track.id
                    AppLog.warn("lyrics", "取词失败：${track.title} / ${error.message}")
                    lyricState = LyricLoadState.Failure(
                        error.message?.takeIf { it.isNotBlank() } ?: "没有取到歌词",
                    )
                }
        }
    }

    fun openLyricOffsetPanel() {
        val track = currentTrack(playback.value) ?: return
        offsetPanel = OffsetPanelState(visible = true, trackId = track.id)
    }

    fun closeLyricOffsetPanel() {
        offsetPanel = OffsetPanelState()
    }

    fun adjustLyricOffset(trackId: String, deltaMs: Long) {
        val track = trackById(trackId) ?: return
        setLyricOffset(trackId, track.lyricOffsetMs + deltaMs)
    }

    /** 直接把歌词偏移设为指定值，供面板手动输入使用；超出范围时限制到上下限内。 */
    fun setLyricOffset(trackId: String, offsetMs: Long) {
        val track = trackById(trackId) ?: return
        val clamped = offsetMs.coerceIn(-MAX_LYRIC_OFFSET_MS, MAX_LYRIC_OFFSET_MS)
        if (clamped == track.lyricOffsetMs) return
        replaceTrack(track.copy(lyricOffsetMs = clamped))
    }

    fun resetLyricOffset(trackId: String) {
        val track = trackById(trackId) ?: return
        replaceTrack(track.copy(lyricOffsetMs = 0L))
    }

    fun openLyricSearch() {
        val track = currentTrack(playback.value) ?: return
        search = LyricSearchState(
            visible = true,
            trackId = track.id,
            query = "${track.artists.firstOrNull().orEmpty()} ${track.title}".trim(),
        )
        if (search.query.isNotBlank()) runSearch(search.query)
    }

    fun closeLyricSearch() {
        searchRequestToken += 1
        search = search.copy(visible = false)
    }

    fun updateSearchQuery(text: String) {
        search = search.copy(query = text)
    }

    fun runSearch(term: String) {
        if (term.isBlank()) return
        val token = ++searchRequestToken
        search = search.copy(loading = true, message = null)

        scope.launch {
            val results = runCatching { lyricsRepository.search(term, markWordSync = true) }
                .getOrDefault(emptyList())
            if (token != searchRequestToken) return@launch
            search = search.copy(
                loading = false,
                results = results,
                message = if (results.isEmpty()) "没有搜到结果，换一组关键词试试" else null,
            )
        }
    }

    fun applyCandidate(candidate: LyricCandidate) {
        // 歌词归属打开搜索面板时的曲目，应用搜索结果期间不跟随正在播放的曲目变化。
        val track = search.trackId?.let { trackById(it) } ?: currentTrack(playback.value) ?: return
        val token = ++lyricRequestToken
        searchRequestToken += 1
        search = search.copy(loading = true, message = null)

        scope.launch {
            lyricsRepository.load(candidate, track)
                .onSuccess { document ->
                    if (token != lyricRequestToken) return@onSuccess
                    lyricFailedTrackIds.remove(track.id)
                    lyrics = document
                    lyricsTrackId = track.id
                    lyricState = LyricLoadState.Ready(document.sourceLabel)
                    search = search.copy(visible = false, loading = false)
                    replaceTrack(track.copy(lyricSource = candidate.provider))
                }
                .onFailure { error ->
                    if (token != lyricRequestToken) return@onFailure
                    search = search.copy(loading = false, message = error.message ?: "取歌词失败")
                }
        }
    }

    // ---------------------------------------------------------------- 设置

    fun refreshStorage() {
        scope.launch {
            // 目录遍历可能耗时较长，放到后台计算后再更新界面。
            val usages = withContext(Dispatchers.Default) { StorageAdmin.usage() }
            storage = storage.copy(
                usages = usages,
                rootPath = StorageAdmin.rootPath(),
                logPath = StorageAdmin.logPath(),
            )
        }
    }

    fun clearMediaCaches() {
        scope.launch {
            val freed = withContext(Dispatchers.Default) { StorageAdmin.clearMediaCaches() }
            // 磁盘上的目录缓存已删除，内存中的歌手资料缓存也一并清空，下次使用时重新请求。
            artistProfileCache.clear()
            artistProfile = ArtistProfileState()
            refreshStorage()
            storage = storage.copy(message = "已清理歌词、封面与音乐资料缓存，释放 ${formatBytes(freed)}")
            AppLog.info("storage", "清理媒体缓存，释放 $freed 字节")
        }
    }

    fun clearImageCache() {
        scope.launch {
            val freed = withContext(Dispatchers.Default) { StorageAdmin.clearImageCache() }
            refreshStorage()
            storage = storage.copy(message = "已清理封面缓存，释放 ${formatBytes(freed)}")
        }
    }

    fun clearLogs() {
        scope.launch {
            withContext(Dispatchers.Default) { StorageAdmin.clearLogs() }
            refreshStorage()
            storage = storage.copy(message = "日志已清空")
        }
    }

    fun readLog(): String = AppLog.read()

    fun clearPlaybackProgress() {
        library = library.copy(
            tracks = library.tracks.map { it.copy(resumePositionMs = 0L) },
        )
        persistLibrary()
        storage = storage.copy(message = "已清空所有续播位置")
    }

    fun clearLibrary() {
        pendingTrackId = null
        playRequestToken += 1
        lyricRequestToken += 1
        matchRequestToken += 1
        searchRequestToken += 1
        profileRequestToken += 1
        // 取消正在进行的导入、批量与歌单补全任务，避免结果在清空后写回。
        importToken += 1
        importLyricToken += 1
        importJob?.cancel()
        importJob = null
        importLyricJob?.cancel()
        importLyricJob = null
        playlistMetadataJob?.cancel()
        playlistMetadataJob = null
        playlistMetadataBusy = null
        batchJob?.cancel()
        batchJob = null
        batch = BatchState()
        if (!importSession.loading && importState is ImportState.Loading) {
            importState = ImportState.Idle
        }
        library = LibraryState()
        resolved.clear()
        subtitleUrls.clear()
        prepared.clear()
        queuePrefetchToken += 1
        lyrics = null
        lyricsTrackId = null
        lyricState = LyricLoadState.Idle
        detailToken += 1
        detailStack = emptyList()
        artistDetail = ArtistDetailState()
        albumDetail = AlbumDetailState()
        artistPicker = ArtistPickerState()
        lyricFailedTrackIds.clear()
        clearLocalCovers()
        Playback.controller.stop()
        // 清空操作需要立即生效：先同步写入文件；若后台正在写旧快照，则排队在其后覆盖，
        // 避免旧数据写回。
        persistLibraryNow()
        refreshStats()
        storage = storage.copy(message = "曲库与歌单已清空")
    }

    // ---------------------------------------------------------------- WebDAV 同步

    /** 保存配置并写入文件；连接是否可用由「测试连接」验证。 */
    fun saveWebDavConfig(config: WebDavConfig) {
        val saved = config.copy(lastSyncedAtMs = sync.config.lastSyncedAtMs)
        sync = sync.copy(config = saved)
        WebDavStore.save(saved)
        notify("WebDAV 配置已保存")
    }

    /** 是否允许不加密的 HTTP 地址；默认关闭，使用局域网自建 NAS 时需用户手动开启。 */
    fun setWebDavAllowInsecureHttp(enabled: Boolean) {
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

    fun testWebDavConnection() {
        if (sync.busy) return

        val config = sync.config
        syncConfigProblem(config)?.let { problem ->
            notify(problem)
            return
        }

        sync = sync.copy(testing = true)
        scope.launch {
            runCatching {
                val client = WebDavClient(config)
                try {
                    client.verify()
                } finally {
                    client.close()
                }
            }.onSuccess {
                sync = sync.copy(testing = false)
                notify("连接可用")
            }.onFailure { error ->
                AppLog.warn("sync", "WebDAV 连接失败：${error.message}")
                sync = sync.copy(testing = false)
                notify("连接失败：${error.message ?: "未知原因"}")
            }
        }
    }

    /**
     * 上传：将本机数据与远端已有数据合并后写入远端，不修改本机曲库。
     *
     * 远端不存在时直接写入本机数据；合并用于保留另一台设备独有的曲目统计。
     */
    fun uploadWebDav() {
        startSync(uploading = true, action = "上传") { client ->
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
    fun restoreWebDav() {
        startSync(restoring = true, action = "恢复") { client ->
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
    private fun startSync(
        uploading: Boolean = false,
        restoring: Boolean = false,
        action: String,
        block: suspend (WebDavClient) -> Long,
    ) {
        if (sync.busy) return

        val config = sync.config
        syncConfigProblem(config)?.let { problem ->
            notify(problem)
            return
        }

        sync = sync.copy(uploading = uploading, restoring = restoring)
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
                    sync = sync.copy(config = saved, uploading = false, restoring = false)
                    WebDavStore.save(saved)
                } else {
                    // 同步期间修改过服务器或凭据，不要把新配置标记为已同步。
                    sync = sync.copy(uploading = false, restoring = false)
                }
                notify("${action}完成")
            }.onFailure { error ->
                AppLog.error("sync", "WebDAV ${action}失败", error)
                sync = sync.copy(uploading = false, restoring = false)
                notify("${action}失败：${error.message ?: "未知原因"}")
            }
        }
    }

    /** 读取并解析远端数据；文件不存在时返回 null，格式或版本不支持时直接报错，避免误覆盖。 */
    private suspend fun readRemotePayload(client: WebDavClient): SyncPayload? {
        val text = client.read(SYNC_PATH) ?: return null
        val remote = runCatching { FollowJson.decodeFromString<SyncPayload>(text) }.getOrElse {
            error("远端同步数据无法解析")
        }
        requireSupportedVersion(remote)
        return remote
    }

    // ---------------------------------------------------------------- 内部

    // 播放事件与进度分别由两个入口处理
    // agents see: .agents/memories/codes/state-FollowAppState.md#统计与进度分离
    private fun onPlaybackEvent(snapshot: PlaybackState) {
        val id = snapshot.trackId
        val wasPaused = paused

        // 切歌回调与用户选择一致时清除暂存曲目；实际已切换到其他曲目时也要清除。
        val pending = pendingTrackId
        if (pending != null) {
            if (id == pending || (id != null && id != trackedTrackId)) {
                pendingTrackId = null
            }
        }

        // 曲目不在曲库中时停止播放，避免队列中残留的媒体项导致状态与界面不一致。
        if (id != null && trackById(id) == null) {
            AppLog.warn("player", "播放中的曲目已不在曲库，停止播放：$id")
            Playback.controller.stop()
            return
        }

        if (id != trackedTrackId) {
            // 离开上一首时，若它处于暂停则保留已记录的续播位置，否则清除。
            flushProgress(rememberPosition = if (paused) null else false, force = true)
            trackedTrackId = id
            lastPositionMs = 0L
            if (id != null) {
                beginListening(id)
                // 自动切歌不经过 play()，需要在这里加载歌词，否则会继续显示上一首歌词。
                trackById(id)?.let { track -> loadLyrics(track, subtitleUrls[id]) }
            }
        }

        paused = !snapshot.playWhenReady

        if (id == null) return

        when {
            // 用户主动暂停：这是唯一写入续播位置的时机。
            paused -> flushProgress(rememberPosition = true, force = true)

            // 从暂停状态恢复播放时清除续播位置，续播位置只表示用户主动暂停时的位置。
            wasPaused -> flushProgress(rememberPosition = false, force = true)

            nowMs() - lastProgressFlushMs > PROGRESS_FLUSH_MS ->
                flushProgress(rememberPosition = false, force = false)
        }

        snapshot.error?.let { message ->
            AppLog.error("player", message)
        }

        if (snapshot.queueIds.lastOrNull() == id) prepareNext(id)
    }

    /** 换曲时记录一次播放，并新增一条收听记录。 */
    private fun beginListening(trackId: String) {
        val track = trackById(trackId) ?: return
        val now = nowMs()
        val record = PlayRecord(trackId = trackId, startedAtMs = now)

        library = library.copy(
            tracks = library.tracks.map {
                if (it.id == trackId) {
                    // 新一次播放会清除旧的续播位置；首次播放时间只记录一次。
                    it.copy(
                        playCount = it.playCount + 1,
                        lastPlayedAtMs = now,
                        firstPlayedAtMs = if (it.firstPlayedAtMs == 0L) now else it.firstPlayedAtMs,
                        resumePositionMs = 0L,
                    )
                } else {
                    it
                }
            },
            artistStats = recordArtistPlay(track, now),
            history = (library.history + record).takeLast(HISTORY_LIMIT),
        )

        activeRecordAtMs = now
        listenAccumMs = 0L
        lastProgressFlushMs = now
        // 用更新后的曲目更新解析缓存，避免重播时把播放次数覆盖回旧值。
        val updated = library.tracks.firstOrNull { it.id == trackId } ?: track
        resolved[trackId]?.let { resolved[trackId] = it.copy(track = updated) }
        persistLibrary()
    }

    /**
     * 累计实际收听的时长。
     *
     * 只累加连续前进的进度差；拖动或缓冲回跳会使差值超过阈值，直接忽略。
     */
    private fun onProgressTick(progress: PlaybackProgress) {
        if (trackedTrackId == null) return

        val position = progress.positionMs
        val delta = position - lastPositionMs
        lastPositionMs = position

        if (delta in 1..MAX_LISTEN_STEP_MS) {
            listenAccumMs += delta
        }

        if (nowMs() - lastProgressFlushMs <= PROGRESS_FLUSH_MS) return

        // 暂停中拖动进度也要保存一次，使续播位置始终对应用户最后停留的位置。
        flushProgress(rememberPosition = paused, force = paused)
    }

    /**
     * 结算当前曲目的收听时长，并按需写入续播位置。
     *
     * [rememberPosition] 为 true 时记录当前位置，为 false 时清零，为 null 时保持原值。
     * 只有用户主动暂停时才需要记录续播位置，因此其他调用点都传 false。
     */
    private fun flushProgress(rememberPosition: Boolean?, force: Boolean) {
        val trackId = trackedTrackId
        if (trackId == null) {
            listenAccumMs = 0L
            activeRecordAtMs = null
            return
        }

        val track = trackById(trackId)
        if (track == null) {
            listenAccumMs = 0L
            return
        }

        val position = lastPositionMs.coerceAtLeast(0L)
        val listened = listenAccumMs
        val recordAt = activeRecordAtMs
        val resume = when (rememberPosition) {
            true -> position
            false -> 0L
            null -> track.resumePositionMs
        }
        if (listened <= 0L && resume == track.resumePositionMs) return

        library = library.copy(
            tracks = library.tracks.map {
                if (it.id != trackId) {
                    it
                } else {
                    it.copy(
                        resumePositionMs = resume,
                        listenedMs = it.listenedMs + listened,
                    )
                }
            },
            // 歌单时长单独累计，仅在播放上下文来自歌单时计入，不影响曲库中逐曲的时长。
            playlists = if (listened > 0L && listeningPlaylistId != null) {
                library.playlists.map {
                    if (it.id == listeningPlaylistId) it.copy(listenedMs = it.listenedMs + listened) else it
                }
            } else {
                library.playlists
            },
            history = if (recordAt == null) {
                library.history
            } else {
                library.history.map {
                    if (it.trackId == trackId && it.startedAtMs == recordAt) {
                        it.copy(listenedMs = it.listenedMs + listened)
                    } else {
                        it
                    }
                }
            },
            artistStats = recordArtistListening(track, listened, nowMs()),
        )

        listenAccumMs = 0L
        resolved[trackId]?.let { cached ->
            val updated = library.tracks.firstOrNull { it.id == trackId }
            if (updated != null) resolved[trackId] = cached.copy(track = updated)
        }

        if (force || nowMs() - lastProgressFlushMs > PROGRESS_FLUSH_MS) {
            lastProgressFlushMs = nowMs()
            persistLibrary()
        }
    }

    /**
     * 解析播放上下文中的下一首曲目并追加到播放队列。
     * 哔哩哔哩直链有有效期，因此只提前解析一首，不预取整个歌单。
     */
    private fun prepareNext(currentId: String) {
        val order = playContext.ifEmpty { tracksWithSource().map { it.id } }
        val index = order.indexOf(currentId)
        if (index < 0) return

        // 跳过本次会话中被屏蔽的曲目。
        val nextId = order.drop(index + 1).firstOrNull { it !in hiddenFromQueue } ?: return
        if (!prepared.add(nextId)) return
        val token = ++queuePrefetchToken

        val next = trackById(nextId) ?: return
        val cached = resolved[nextId]
        if (cached != null) {
            Playback.controller.appendQueue(listOf(cached))
            return
        }

        if (next.isLocal) {
            val playable = PlayableTrack(next, next.localAudioUri.orEmpty())
            resolved[nextId] = playable
            Playback.controller.appendQueue(listOf(playable))
            return
        }

        scope.launch {
            runCatching { BilibiliApi.resolve(next.pageUrl) }.onSuccess { result ->
                if (token != queuePrefetchToken) return@onSuccess
                val playable = result.playable.copy(track = mergeMetadata(result.playable.track, next))
                resolved[nextId] = playable
                subtitleUrls[nextId] = result.subtitleUrl
                Playback.controller.appendQueue(listOf(playable))
            }.onFailure { error ->
                if (token != queuePrefetchToken) return@onFailure
                AppLog.warn("queue", "预解析下一首失败：${next.title} / ${error.message}")
                prepared.remove(nextId)
            }
        }
    }

    // 艺人统计按标准化名称累计并随曲库保存
    // agents see: .agents/memories/codes/core-ArtistStats.md#累计口径与补齐
    /** 把一次播放记到曲目涉及的全部艺人上。 */
    private fun recordArtistPlay(track: Track, now: Long): List<ArtistStat> {
        val names = track.artists
        if (names.isEmpty()) return library.artistStats
        val byKey = library.artistStats.associateBy { artistKey(it.name) }.toMutableMap()
        for (name in names) {
            val key = artistKey(name)
            if (key.isEmpty()) continue
            val previous = byKey[key]
            byKey[key] = ArtistStat(
                name = previous?.name?.takeIf { it.isNotBlank() } ?: name,
                listenedMs = previous?.listenedMs ?: 0L,
                playCount = (previous?.playCount ?: 0) + 1,
                firstListenedAtMs = previous?.firstListenedAtMs?.takeIf { it > 0L } ?: now,
                lastListenedAtMs = now,
            )
        }
        return byKey.values.toList()
    }

    /** 把一段实际收听时长累加到曲目涉及的全部艺人上。 */
    private fun recordArtistListening(track: Track, listenedMs: Long, now: Long): List<ArtistStat> {
        if (listenedMs <= 0L) return library.artistStats
        val names = track.artists
        if (names.isEmpty()) return library.artistStats
        val byKey = library.artistStats.associateBy { artistKey(it.name) }.toMutableMap()
        for (name in names) {
            val key = artistKey(name)
            if (key.isEmpty()) continue
            val previous = byKey[key]
            byKey[key] = ArtistStat(
                name = previous?.name?.takeIf { it.isNotBlank() } ?: name,
                listenedMs = (previous?.listenedMs ?: 0L) + listenedMs,
                playCount = previous?.playCount ?: 0,
                firstListenedAtMs = previous?.firstListenedAtMs?.takeIf { it > 0L } ?: now,
                lastListenedAtMs = previous?.lastListenedAtMs ?: now,
            )
        }
        return byKey.values.toList()
    }

    /** 用曲库中用户确认过的信息覆盖接口返回的数据，避免编辑内容被覆盖。 */
    private fun mergeMetadata(fresh: Track, stored: Track): Track = fresh.copy(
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
        localAudioUri = stored.localAudioUri ?: fresh.localAudioUri,
    )

    private fun replaceTrack(track: Track, persist: Boolean = true) {
        val previous = library.tracks.firstOrNull { it.id == track.id }

        // 本地曲目更换封面（如匹配元数据后改为在线封面）时，删除原有的本地封面文件。
        if (previous != null && previous.coverUrl != track.coverUrl && previous.isLocal) {
            deleteLocalCover(previous.coverUrl)
        }

        library = library.copy(tracks = library.tracks.map { if (it.id == track.id) track else it })
        resolved[track.id]?.let { resolved[track.id] = it.copy(track = track) }

        // 仅在元数据变化时更新播放器，只修改播放进度时不更新媒体项。
        if (previous != null && previous.metadataChanged(track) && playback.value.trackId == track.id) {
            Playback.controller.updateMetadata(track)
        }

        if (persist) persistLibrary()
    }

    private fun Track.metadataChanged(other: Track): Boolean =
        title != other.title ||
            artist != other.artist ||
            album != other.album ||
            coverUrl != other.coverUrl

    /** 曲库或播放记录变化后触发后台重新计算，完成后整体替换统计快照。 */
    private fun refreshStats() {
        val tracks = library.tracks
        val history = library.history
        scope.launch(Dispatchers.Default) {
            val computed = listeningStats(tracks = tracks, history = history, nowMs = nowMs())
            withContext(Dispatchers.Main) { stats = computed }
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

    private fun persistLibrary() {
        // 启动数据尚未读取完成时不能写入文件，否则会用空曲库覆盖旧数据。
        if (!bootLoaded) return
        val revision = ++libraryRevision
        persistRequests.trySend(LibraryPersistRequest(revision, librarySnapshot()))
        refreshStats()
    }

    /** 清空曲库等需要立即生效的写入：空闲时同步保存，后台正在写入旧快照时排队在其后覆盖。 */
    private fun persistLibraryNow() {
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

    private fun nowMs(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

    /** 供界面在操作完成后显示反馈，使用与应用内提示相同的通道。 */
    fun showNotice(message: String) {
        notify(message)
    }

    private fun notify(message: String) {
        mutableNotices.tryEmit(message)
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }

    private companion object {
        const val PROGRESS_FLUSH_MS = 10_000L
        /** 提示通道的缓冲容量；提示只用于反馈结果，缓冲区满时丢弃新提示。 */
        const val NOTICE_BUFFER = 8
        /** 单次进度差值上限，超过时视为拖动或跳转，不计入收听时长。 */
        const val MAX_LISTEN_STEP_MS = 2_000L
        /** 播放记录只留最近若干条，统计页只需要近期数据。 */
        const val HISTORY_LIMIT = 300
        /** 歌词偏移的上下限，超过一分钟的手动偏移通常是误操作。 */
        const val MAX_LYRIC_OFFSET_MS = 60_000L
        /** 批量匹配用的正则表达式提前编译，避免每首曲目都重新编译。 */
        val MATCH_BRACKET = Regex("""[（(【\[].*?[)）】\]]""")
        val MATCH_PUNCTUATION = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")
        /** 同步文件在 WebDAV 上的相对路径；固定单文件，不做多版本。 */
        const val SYNC_PATH = "follow/follow-sync.json"
        /** 批量任务两首曲目之间的间隔，避免请求过密被接口限流。 */
        const val BATCH_INTERVAL_MS = 400L
        /** 本地导入后依次预取歌词的间隔，避免批量导入时请求过密。 */
        const val LOCAL_LYRIC_INTERVAL_MS = 300L
    }
}
