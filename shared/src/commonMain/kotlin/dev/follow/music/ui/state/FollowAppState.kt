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

/** 顶层页面。播放页为全屏页，其余是底部导航的四个分区。 */
sealed interface Screen {
    data object Library : Screen
    data object Trends : Screen
    data class PlaylistDetail(val playlistId: String) : Screen
    data object Stats : Screen
    data object Settings : Screen
    data object Player : Screen
    data object FloatingLyrics : Screen
}

/** 曲库分区内的两个页面：曲目与歌单，用顶部分类徽章与左右滑动切换。 */
enum class LibraryPage(val label: String) {
    Tracks("曲库"),
    Playlists("歌单"),
}

/** 链接导入的进度状态：曲库页输入区的行内反馈用，底部面板另有完整会话状态。 */
sealed interface ImportState {
    data object Idle : ImportState
    data object Loading : ImportState
    data class Failure(val message: String) : ImportState
}

/**
 * 导入音乐面板的状态。
 *
 * 解析中显示进度；完成后保留曲目 id，面板据此读取曲库里的最新元数据，
 * 编辑或匹配元数据后标题与封面会跟着刷新；歌词状态单独记，便于失败后重试。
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
    /** 打开搜索面板时的曲目 id：选中候选后歌词归给这首歌，不跟着播放变化跑。 */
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

/** 元数据匹配面板：按标题与作者搜索，选中后回填曲目信息。 */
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

/** 歌单新建/重命名/加入选择。 */
data class PlaylistDialogState(
    val visible: Boolean = false,
    /** 非空表示重命名既有歌单。 */
    val playlistId: String? = null,
    val name: String = "",
    /** 歌单简介，只在编辑既有歌单时随表单一起保存。 */
    val description: String = "",
    /** 非空表示正在为某首曲目挑选歌单。 */
    val pickerTrackId: String? = null,
    /** 从选择面板新建歌单时带上的曲目，创建完成后自动加入。 */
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

/** 歌手资料状态：按歌手名缓存，切换曲目时只在资料未就绪时重查。 */
data class ArtistProfileState(
    val artistName: String = "",
    val profile: ArtistProfile? = null,
    val loading: Boolean = false,
    val failure: String? = null,
)

/** 全屏详情层的页面：艺术家与专辑，可层层进入。 */
sealed interface DetailPage {
    data class Artist(val name: String, val artistId: Long? = null) : DetailPage
    data class Album(val name: String, val artist: String = "", val albumId: Long? = null) : DetailPage
}

/** 艺术家详情页状态：资料、专辑分页与歌曲分页分开记录加载与失败。 */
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

/** 多艺人选择面板：整块入口点击时列出全部艺人供选择。 */
data class ArtistPickerState(
    val visible: Boolean = false,
    val artists: List<ArtistRef> = emptyList(),
)

/** 播放队列面板的三种状态：收起、从胶囊上弹、整屏标签页。 */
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
 * 分享进入、通知点入与桌面启动可能各起一个 Activity 实例；
 * 状态若跟着 Activity 走，就会出现「这个实例里加了歌、那个实例里看不到」，
 * 而且后结束的实例会把磁盘上的曲库按自己的旧数据覆盖回去。
 * 因此状态保存在进程级单例中，与 Activity 生命周期解耦。
 */
object AppState {
    private var instance: FollowAppState? = null

    fun get(): FollowAppState = instance ?: FollowAppState().also { instance = it }
}

// 续播位置只在用户主动暂停时记录
// agents see: .agents/memories/codes/state-FollowAppState.md#续播位置与播放上下文
/**
 * 界面状态中枢。
 *
 * 负责链接导入、播放编排、歌词取用、曲目信息维护、歌单与缓存运维。
 * 音频直链只在内存里保留一份，重启后按需重新解析；磁盘上只有元数据、歌词与进度。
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

    // 曲库只读索引：currentTrack/trackById 在播放与浮层逐帧绘制中反复调用，
    // 按 tracks 引用缓存映射，避免每次线性扫描整库；曲库变更时才重建。
    private var indexedTracks: List<Track>? = null
    private var tracksById: Map<String, Track> = emptyMap()

    /**
     * 曲库保存到文件队列：界面命中率高的操作（选歌、切歌、记一次播放）只需把最新快照丢进来，
     * 序列化与写入文件在后台单协程顺序执行，不占用播放页展开动画的主线程帧。
     * 容量为 1 的合并队列只保留最后一份快照，连续翻页般的保存到文件不会堆积。
     */
    private val persistRequests = Channel<LibraryPersistRequest>(Channel.CONFLATED)
    private val libraryWriteLock = Mutex()

    /** 每次保存到文件请求递增，旧快照在消费时据此跳过；清空曲库也靠它作废排队中的旧写入。 */
    @Volatile
    private var libraryRevision: Long = 0L

    /** 当前播放上下文中的曲目顺序，决定「下一首」补解析谁。 */
    // 必须是 Compose 状态：拖动排序每挪一格都要立刻反映到队列列表，
    // 否则列表顺序在松手前不动，行位移与数据错位后表现为来回跳变。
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

    /** 一次性轻提示：走独立提示通道，由界面底部胶囊提示条展示，展示后即弃。 */
    private val mutableNotices = MutableSharedFlow<String>(extraBufferCapacity = NOTICE_BUFFER)
    val notices: SharedFlow<String> = mutableNotices.asSharedFlow()

    var library by mutableStateOf(LibraryState())
        private set

    /** 启动数据是否已从磁盘读入：界面据此决定何时消费分享意图、恢复浮层与进入播放页。 */
    var bootLoaded by mutableStateOf(false)
        private set

    private var lastTab: Screen = Screen.Library

    private var screenState by mutableStateOf<Screen>(Screen.Library)

    // 切页必须同步最近停留分区
    // agents see: .agents/memories/codes/state-FollowAppState.md#播放页返回时的最近分区
    /**
     * 顶层页面；切到非播放页时统一在这里刷新 [lastTab]，
     * 防止 `back()` 或删除歌单等直接跳页后留下过期的播放页返回目标。
     */
    var screen: Screen
        get() = screenState
        private set(value) {
            if (value !is Screen.Player) lastTab = value
            screenState = value
        }

    /**
     * 用户刚选中的曲目：播放器实际切歌回调到达前，界面先按它展示封面与曲目信息，
     * 避免从列表进入播放页或手动切歌时先闪一下旧曲目再替换。
     */
    var pendingTrackId by mutableStateOf<String?>(null)
        private set

    /** 异步解析音轨的会话号：连续选歌时旧的解析结果不得启动播放。 */
    private var playRequestToken: Long = 0L

    var libraryPage by mutableStateOf(LibraryPage.Tracks)
        private set

    /** 最近停留的分区。播放页是全屏页，退出时回到这里。 */
    val lastTabScreen: Screen get() = lastTab

    var input by mutableStateOf("")

    var importState by mutableStateOf<ImportState>(ImportState.Idle)
        private set

    /** 导入音乐底部面板的状态；visible 为 true 时面板弹出。 */
    var importSession by mutableStateOf(ImportSessionState())
        private set

    /** 本地音频批量导入是否在处理中：期间禁用入口，避免重复选文件。 */
    var localImportBusy by mutableStateOf(false)
        private set

    /** 导入解析与歌词匹配的请求编号：新一次导入或关闭面板后，旧协程结果一律丢弃。 */
    private var importToken: Long = 0L
    private var importLyricToken: Long = 0L
    private var importJob: Job? = null
    private var importLyricJob: Job? = null

    /** 本次会话里歌词获取失败的曲目 id；元数据变更后据此判断要不要用新信息重搜歌词。 */
    private val lyricFailedTrackIds = mutableSetOf<String>()

    /** 获取歌词请求请求编号：换曲、手动选词或清空曲库后，旧请求的结果不得回写界面。 */
    private var lyricRequestToken: Long = 0L

    /** 元数据匹配请求的请求编号：重搜、应用候选或关闭面板后，旧结果不得回写。 */
    private var matchRequestToken: Long = 0L

    /** 歌词筛选搜索的请求编号：旧搜索的结果不得覆盖新搜索。 */
    private var searchRequestToken: Long = 0L

    var lyrics by mutableStateOf<LyricDocument?>(null)
        private set

    /** 当前这份歌词属于哪首曲目；换曲后歌还没取回来时，界面靠它判断是不是旧词。 */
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

    /** 正在获取元数据的预处理歌单 id；非空时入口显示进度并禁用。 */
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

    /** 榜单请求的当前任务与请求编号：切榜后旧结果不得回写新榜。 */
    private var chartJob: Job? = null
    private var chartRequestToken: Long = 0L

    var appearance by mutableStateOf(AppearanceSettings())
        private set

    /** 音频处理设置：响度均衡与歌曲交叉淡化。 */
    var audioSettings by mutableStateOf(AudioProcessingSettings())
        private set

    /** 新手引导：首次启动自动打开，完成或跳过后保存到文件；设置里可重看。 */
    private var onboardingCompleted = false
    var onboardingVisible by mutableStateOf(false)
        private set

    /** 悬浮歌词设置：开关、样式与位置；保存到文件后通知浮层重读。 */
    var floatingLyrics by mutableStateOf(FloatingLyricsSettings())
        private set

    var batch by mutableStateOf(BatchState())
        private set

    var artistProfile by mutableStateOf(ArtistProfileState())
        private set

    /** 歌手资料的会话内缓存：简介是长文本，来回切曲目不必重复请求。 */
    private val artistProfileCache = mutableMapOf<String, ArtistProfile>()

    /** 歌手资料请求的请求编号：切歌手后旧请求的结果不得回写新歌手的资料。 */
    private var profileRequestToken: Long = 0L

    /** 详情层返回栈：艺术家与专辑可层层进入，系统返回键逐层退回。 */
    var detailStack by mutableStateOf<List<DetailPage>>(emptyList())
        private set

    /** 详情加载的请求编号：每次切页、返回与刷新递增，旧协程的结果一律丢弃。 */
    private var detailToken: Long = 0L

    var artistDetail by mutableStateOf(ArtistDetailState())
        private set

    var albumDetail by mutableStateOf(AlbumDetailState())
        private set

    var artistPicker by mutableStateOf(ArtistPickerState())
        private set

    private var batchJob: Job? = null

    /** 队列预解析请求的请求编号：队列被编辑、曲目被删或清空后，旧结果不得追加回播放器。 */
    private var queuePrefetchToken: Long = 0L

    private var playlistMetadataJob: Job? = null

    val playback: StateFlow<PlaybackState> = Playback.controller.state

    // 开始播放事件只推进行内快照，播放页打开期间不推给被盖住的曲库
    // agents see: .agents/memories/codes/state-FollowAppState.md#起播事件与曲库行的订阅边界
    /**
     * 正在播放的曲目与播放状态：曲库行只在自己组合里读这份状态，
     * 开始播放/暂停时只有行内小节点重组，不带着整个曲库与顶栏重走一遍。
     */
    private val playingUiState = mutableStateOf(PlayingUi(null, false))
    val playingUi: State<PlayingUi> get() = playingUiState

    init {
        // 冷启动即预热 HTTP 客户端，避免第一次点歌时把客户端初始化压在主线程上。
        // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
        scope.launch(Dispatchers.Default) {
            runCatching { FollowHttp }
        }
        // 曲库与设置放到后台读盘：主线程只接收一次读好的结果并更新状态。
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
        // 单协程按顺序消费曲库快照：合并后的最后一份一定会在本次写入后保存到文件。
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

    /** 后台读盘结果：一次性从后台送回主线程。 */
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
        // 后台播放服务可能先于界面启动，设置要在读盘完成后推给运行时。
        AudioProcessingRuntime.update(audioSettings)
        MusicRhythm.enabled = appearance.panelRhythmEnabled
        refreshStats()
        bootLoaded = true
        startPlaybackCollectors()
    }

    /** 播放事件与进度的订阅：启动数据就绪后才开始，避免空曲库被当成真实状态保存到文件。 */
    private fun startPlaybackCollectors() {
        scope.launch {
            playback.collect { snapshot -> onPlaybackEvent(snapshot) }
        }
        // 当前曲目与播放/暂停单独成一份轻量状态：行内读取，不在曲库根组合订阅。
        // 播放页打开期间不推给曲库：下方列表被盖住，更新只会让行重组并触发语义树检查，
        // 正好落在胶囊入场和展开帧上；退回分区时再按最新播放快照对齐一次。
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
        // 进度单独订阅：只用来累计收听时长与结算续播位置，不参与界面重组。
        scope.launch {
            Playback.controller.progress.collect { progress -> onProgressTick(progress) }
        }
    }

    // ---------------------------------------------------------------- 曲目与播放

    fun currentTrack(state: PlaybackState): Track? = trackById(state.trackId)

    /** 界面展示用的曲目：用户刚选中的 pending 优先，切歌回调追上后回到真实播放项。 */
    fun displayedTrack(state: PlaybackState): Track? = displayedTrack(state.trackId)

    /** 只按播放器曲目 id 取展示曲目；根组合只需订阅 id，不跟着进度外的播放快照重组。 */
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
     * 统计墙的数据快照。
     *
     * 聚合在这里的后台协程里完成，界面直接读，组合期不做任何遍历：
     * 切到统计页时若还在组合阶段算八十四格热力图，首帧必然会掉。
     */
    var stats by mutableStateOf(listeningStats(emptyList(), emptyList(), 0L))
        private set

    /** 提交链接解析：弹出底部导入面板，解析中显示指示器，成功后留在面板管理。 */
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
                    // 分享歌单里的占位等着用户自己准备音频：导入的链接对得上就直接认领它。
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
                    // 解析完成后不再自动播放或跳页，由面板里的操作入口决定。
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

    /** 展开导入面板，停在未提交的输入态；面板内的输入与两个导入动作由它承接。 */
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

    /** 面板里的歌词匹配失败后手动重试。 */
    fun retryImportLyrics() {
        val track = trackById(importSession.trackId) ?: return
        fetchImportLyrics(track)
    }

    /** 只针对面板里这首歌获取歌词：更新面板状态并写入歌词缓存，不打扰正在播放的曲目。 */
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

    // 本地音频引用持久化 URI，播放不经过站内解析
    // agents see: .agents/memories/codes/platform-LocalAudio.md#本地音频导入与播放
    /** 打开系统文件选择器选本地音频；拿到 URI 后逐个解析标签并写入曲库。 */
    fun chooseLocalAudioFiles() {
        if (localImportBusy) return
        pickLocalAudioFiles { uris ->
            if (uris.isNotEmpty()) importLocalSongs(uris)
        }
    }

    /**
     * 导入一批本地音频：读标签与内嵌封面，已在曲库的跳过，
     * 能认领分享歌单占位就认领；完成后后台依次预取歌词。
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

    /** 依次为刚导入的本地歌曲匹配歌词并写入缓存，不阻塞导入提示。 */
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

    // 获取歌词失败后修改元数据会用新信息自动重搜
    // agents see: .agents/memories/codes/ui-ImportMusicSheet.md#元数据变更后自动重搜歌词
    /** 曲目元数据被手动修改或匹配后，若之前获取歌词失败就用新信息重搜歌词。 */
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

    /** 非当前播放、也不在导入面板里时，静默重搜一次歌词写入缓存，不碰当前歌词显示。 */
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
     * 如果它正是当前曲目，只切到播放页，不重新开始。
     * 暂停点不再自动续上：几乎每首都听过的人会觉得「每次都是中途开始」，
     * 想接着听走显式入口 [resumeFrom]。
     */
    fun play(track: Track, restart: Boolean = false, context: List<String>? = null) {
        val currentId = pendingTrackId ?: playback.value.trackId
        if (!restart && currentId == track.id) {
            // 点正在播放的曲目只是切到播放页：不清当前收听所属的歌单。
            navigateTo(Screen.Player)
            return
        }
        // 通用入口默认不算在歌单头上；从歌单开始播放的路径会在调用后再标回去。
        listeningPlaylistId = null
        playFrom(track, startPositionMs = 0L, context = context)
    }

    /** 从上次暂停处继续；没有可用的暂停点时等同于 [play]。 */
    fun resumeFrom(track: Track) {
        playFrom(track, startPositionMs = resumePointOf(track))
    }

    /**
     * 暂停点的当前值：不足 3 秒或距结尾不足 5 秒都算没有，
     * 界面据此决定要不要给出「继续上次」的入口。
     */
    fun resumePointOf(track: Track): Long = resumePointMs(track)

    /** 换曲与起点的公共部分：解析音轨后按 [startPositionMs] 开始播放。 */
    private fun playFrom(track: Track, startPositionMs: Long, context: List<String>? = null) {
        listeningPlaylistId = null
        val requestToken = ++playRequestToken
        pendingTrackId = track.id.takeIf { it != playback.value.trackId }
        // 切到缓存曲目或本地曲目时不会重新进入 Loading，先关闭被放弃解析的加载态。
        if (!importSession.loading && importState is ImportState.Loading) importState = ImportState.Idle
        navigateTo(Screen.Player)
        // 没有显式上下文（用户只是点了某一首）时，按曲库随机铺一条队列，
        // 这样队列不会只有一首歌，也不至于每次都按曲库顺序放。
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
     * 把队列里的一首往上或往下挪一格；跨过屏蔽项时找最近的可交换项。
     *
     * [commit] 为 false 时只改内存顺序：拖动过程中每越过一行都会调用一次，
     * 每次都清队重排会触发预解析与网络请求，手势立刻拖不动。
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

    /** 供拖动结束后统一生效，把手势期间的多次挪动一次性落到播放器。 */
    fun commitQueueOrder() {
        refreshUpcomingQueue()
    }

    /** 从本次播放队列里屏蔽一首；曲库里的条目不动，下次播放照常出现。 */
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

    /** 重新随机铺一条队列，把当前曲目放在最前面。 */
    fun regenerateQueue() {
        val currentId = playback.value.trackId ?: return
        playContext = shuffledQueueAround(currentId)
        hiddenFromQueue = emptySet()
        refreshUpcomingQueue()
        notify("已按曲库重新生成队列")
    }

    /** 当前曲目打头，其余曲目随机排列。 */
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
     * 队列被编辑后重排播放器里的待播项。
     *
     * 播放器只持有当前曲目与预排的一首，因此清空待播再补一次即可，
     * 正在播放的曲目不受影响。
     */
    private fun refreshUpcomingQueue() {
        queuePrefetchToken += 1
        Playback.controller.clearUpcoming()
        prepared.clear()
        playback.value.trackId?.let { prepareNext(it) }
    }

    /** 从曲库第一首开始，按曲库顺序播放；占位曲目不算曲库内容。 */
    fun playAll() {
        val tracks = tracksWithSource()
        val first = tracks.firstOrNull() ?: return
        play(first, context = tracks.map { it.id })
    }

    /**
     * 从曲库随机抽一首开始播放；后续队列同样按曲库随机铺开。
     *
     * 避开当前曲目：抽到同一首时 [play] 会走「同一首」分支只跳播放页，不开始播放。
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
        // 这次收听记到歌单上，与曲库逐曲时长分开累计。
        listeningPlaylistId = playlist.id
    }

    /** 在歌单详情里点某一首：队列按歌单顺序铺，收听时长同样记在这张歌单上。 */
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

        // 移出正在播放的曲目必须同时停掉播放器，
        // 否则会出现「界面显示未在播放、声音还在响」的错位状态。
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
        // 空曲库时播放页没有可播内容；有曲目就放行，
        // 因为刚提交导入的那一刻播放快照还没跟上。
        if (target is Screen.Player && tracksWithSource().isEmpty()) return
        screen = target
    }

    /** 切换曲库分区内的页面；由芯片点击与左右滑动共同驱动。 */
    fun selectLibraryPage(page: LibraryPage) {
        libraryPage = page
    }

    /**
     * 曲库的列表 / 网格模式。
     *
     * 存在曲库里而不是界面记忆：进出播放页会重建整个分区，
     * 用 `rememberSaveable` 时子树被移除就再也取不回来。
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

    /** 返回上一级；返回 false 表示交给系统处理。 */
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

    /** 完成或跳过引导：关闭浮层、记下已看过，并回到曲库。 */
    fun finishOnboarding() {
        onboardingVisible = false
        if (!onboardingCompleted) {
            onboardingCompleted = true
            OnboardingStore.save(OnboardingState(completed = true))
        }
        navigateTo(Screen.Library)
    }

    /** 设置里重看引导：只打开浮层，不改变看过状态。 */
    fun reopenOnboarding() {
        onboardingVisible = true
    }

    // ---------------------------------------------------------------- 音频处理

    /** 调音频参数时只更新内存与运行时，不逐帧写文件。 */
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

    /** 拖动外观类滑杆时只改内存，松手才写入文件。 */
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
     * 位置锁定。
     *
     * 锁定后浮层不接收触摸，解锁入口只剩这里与通知栏，
     * 因此这个开关必须一直可点，不能随浮层是否运行一起禁用。
     */
    fun setFloatingLyricsLocked(locked: Boolean) {
        if (floatingLyrics.locked == locked) return
        updateFloatingLyrics(floatingLyrics.copy(locked = locked))
    }

    /** 拖动滑杆时只改内存中的样式，避免每帧写一次文件。 */
    fun previewFloatingLyricsStyle(style: FloatingLyricsStyle) {
        floatingLyrics = floatingLyrics.copy(style = style)
    }

    /** 松手或点了选项：保存到文件并让浮层重读。 */
    fun commitFloatingLyricsStyle() {
        updateFloatingLyrics(floatingLyrics)
    }

    fun updateFloatingLyricsStyle(style: FloatingLyricsStyle) {
        floatingLyrics = floatingLyrics.copy(style = style)
        updateFloatingLyrics(floatingLyrics)
    }

    /** 从磁盘重读：通知栏里关闭浮层后，界面上的开关要跟着回到关闭。 */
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
        // 浮层在运行时立刻生效；没运行就只是把设置存下来。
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

    /** 面板律动关掉时同时停掉音频侧的律动分析，避免浪费计算。 */
    private fun syncPanelRhythm(settings: AppearanceSettings) {
        MusicRhythm.enabled = settings.panelRhythmEnabled
        if (!settings.panelRhythmEnabled) MusicRhythm.silence()
    }

    // ---------------------------------------------------------------- 歌手资料

    /** 取当前曲目所属歌手的头像与简介；会话内与磁盘缓存均可复用。 */
    fun loadArtistProfile(artistName: String) {
        // 接口按单个艺人检索，「A/B/C」这种整串一定搜不到，取首位作者。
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
            // 目录缓存读写都在后台做，回调主线程时再核对请求号。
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

    /** 打开专辑详情层；本地曲目只有专辑名时传空 id，进页后再按名字解析。 */
    fun openAlbum(albumId: Long? = null, name: String, artist: String = "") {
        if (albumId == null && name.isBlank()) return
        pushDetail(DetailPage.Album(name = name.trim(), artist = artist.trim(), albumId = albumId))
    }

    /** 整块入口遇到多艺人时先弹选择面板；只有一位时直接打开。 */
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
        // 栈空时不清详情数据：滑出动画期间要接着画上一页，下次打开会重新覆盖。
        when (val top = detailStack.lastOrNull()) {
            null -> Unit
            is DetailPage.Artist -> loadArtistDetail(top)
            is DetailPage.Album -> loadAlbumDetail(top)
        }
        return true
    }

    /** 刷新最上层详情页：强制绕过缓存有效期重拉。 */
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

    /** 远程歌曲落到本地曲库播放；找不到时提示需要数据来源，不自动抓取音频。 */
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
                // 首次拉取有旧缓存时静默保留；翻页失败要留错误，避免滚到底自动重试成死循环。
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

    /** 切换榜单并重新拉取；同一榜单重复点击不重复请求。 */
    fun selectChart(target: MusicChart) {
        if (chart.chart == target && (chart.loading || chart.entries.isNotEmpty())) return
        // 切榜先取消旧请求并解除加载态，否则 loadChart 会因为旧请求仍在加载而直接返回。
        chartJob?.cancel()
        chartJob = null
        chartRequestToken += 1
        chart = chart.copy(chart = target, entries = emptyList(), loading = false, failure = null)
        loadChart()
    }

    /** 拉取当前榜单；失败只写提示，不清空已经拿到的条目。 */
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
     * 点榜单条目：只在本地曲库里找同一首歌。
     *
     * 榜单不含可播放地址，找不到就明确告知需要数据来源，不在后台擅自去搜索下载。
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

    /** 逐首按「艺人 + 标题」搜索并回填元数据，取标题最接近的一条候选。 */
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
     * 批量执行的统一外壳：串行跑完队列，逐首更新进度，结束给出汇总。
     *
     * 每首之间留 [BATCH_INTERVAL_MS] 间隔，接口对短时间密集请求不友好。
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

    /** 按类型处理单首曲目；返回是否成功，异常由调用方计数。 */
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

    /** 批量匹配的候选评分：标题越接近越优先，其次看时长差在 30 秒内的加成。 */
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
        // 预填用首位作者：整串「A/B/C 歌名」在两家接口里都搜不到。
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

    /** 从「加入歌单」面板新建歌单，创建后把曲目一并放进去。 */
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

    /** 指定歌单封面；传 null 表示改回自动，即取第一首带封面的曲目。 */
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

    /** 曲库里带音频源的曲目；占位曲目只出现在所属歌单里，不进曲库。 */
    fun tracksWithSource(): List<Track> = library.tracks.filterNot { it.pendingSource }

    /** 打开导出选择面板，默认全选，用户再取消不要的。 */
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

    /** 把勾选的歌单写成分享文件，交给系统分享面板。 */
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

    /** 从系统文件选择器读一份分享文件并导入；用户取消时保持安静。 */
    fun pickSharedPlaylist() {
        pickSharedPlaylistFile { text ->
            if (text != null) importSharedPlaylist(text)
        }
    }

    /** 解析分享文件文本，为每张歌单建一张只有标题、作者与专辑的预处理歌单。 */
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
        // 导入后直接落到新歌单：从文件「打开方式」进来时用户不在歌单页，不必自己再找。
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
     * 获取预处理歌单的元数据。
     *
     * 先按标题与作者对一遍本机曲库：已有音频源的曲目直接换成正式条目，占位从曲库删掉；
     * 对不上的联网查一次元数据（专辑与封面），查不到就保持占位，等用户自行准备音频后认领。
     * 逐首串行并留间隔，与批量任务同一套限流思路。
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
                // 无论成功、失败还是被取消都要复位忙碌标记，并保存已经完成的修改。
                playlistMetadataBusy = null
                playlistMetadataJob = null
                persistLibrary()
            }
        }
    }

    /** 清除不再被任何歌单引用的占位曲目，避免删除歌单后它们还留在曲库文件里。 */
    private fun pruneUnusedPlaceholders() {
        val referenced = library.playlists.flatMap { it.trackIds }.toSet()
        val kept = library.tracks.filterNot { it.pendingSource && it.id !in referenced }
        if (kept.size != library.tracks.size) library = library.copy(tracks = kept)
    }

    // ---------------------------------------------------------------- 歌词

    fun loadLyrics(track: Track, subtitleUrl: String? = null) {
        // 同一首曲目已经在获取歌词或已有可用歌词时不重复发起：
        // 列表选歌会同时触发 playFrom 与播放回调两条路径，重复获取只会多一次清空与请求。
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

    /** 直接把偏移设成某个值，供面板手填使用；超出上下限时夹紧。 */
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
        // 歌词归给打开搜索面板时的那首歌；搜索结果应用期间不再跟着正在播放的曲目变化。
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
            // 目录遍历可能很慢，放到后台算完再回填界面。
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
            // 磁盘上的目录缓存已删，内存里的歌手资料缓存也一并作废，下次重新拉。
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
        // 正在进行的导入、批量与歌单补全任务一并作废，避免它们的结果在清空后写回来。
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
        // 清空操作不可延迟：先同步保存到文件；后台正写旧快照时改排队到末尾覆盖，避免旧库回写。
        persistLibraryNow()
        refreshStats()
        storage = storage.copy(message = "曲库与歌单已清空")
    }

    // ---------------------------------------------------------------- WebDAV 同步

    /** 保存配置并保存到文件；连接是否可用留给「测试连接」去验证。 */
    fun saveWebDavConfig(config: WebDavConfig) {
        val saved = config.copy(lastSyncedAtMs = sync.config.lastSyncedAtMs)
        sync = sync.copy(config = saved)
        WebDavStore.save(saved)
        notify("WebDAV 配置已保存")
    }

    /** 单独控制是否允许不加密的 HTTP 地址；默认关闭，自建局域网 NAS 需用户手动开启。 */
    fun setWebDavAllowInsecureHttp(enabled: Boolean) {
        if (sync.config.allowInsecureHttp == enabled) return
        saveWebDavConfig(sync.config.copy(allowInsecureHttp = enabled))
    }

    /** 同步前的配置校验：地址为空或明文地址未获允许时给出对应提示。 */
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
     * 上传：把本机数据与远端已有载荷合并后写回远端，不改动本机曲库。
     *
     * 远端不存在时直接写入本机载荷；合并是为了不抹掉另一台设备独有的曲目统计。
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
     * 恢复：拉取远端载荷并与本机合并，只写本机，不回写远端。
     *
     * 远端不存在时视为没有可恢复的数据，给出提示而不是把空数据合进来。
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

    /** 上传与恢复共用的流程：校验配置、占住状态、建客户端、成功后记时间。 */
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
                    // 同步期间改过服务器或凭据：不要把新配置标成已同步。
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

    /** 读取并解析远端载荷；文件不存在返回 null，格式或版本不对直接报错，避免误覆盖。 */
    private suspend fun readRemotePayload(client: WebDavClient): SyncPayload? {
        val text = client.read(SYNC_PATH) ?: return null
        val remote = runCatching { FollowJson.decodeFromString<SyncPayload>(text) }.getOrElse {
            error("远端同步数据无法解析")
        }
        requireSupportedVersion(remote)
        return remote
    }

    // ---------------------------------------------------------------- 内部

    // 播放事件只在换曲、暂停、缓冲、模式变化时到来，进度走 onProgressTick
    // agents see: .agents/memories/codes/state-FollowAppState.md#统计与进度分离
    private fun onPlaybackEvent(snapshot: PlaybackState) {
        val id = snapshot.trackId
        val wasPaused = paused

        // 真实切歌回调追上了用户选择就清除临时展示；实际已经切到别的曲目时也不能继续压着旧选择。
        val pending = pendingTrackId
        if (pending != null) {
            if (id == pending || (id != null && id != trackedTrackId)) {
                pendingTrackId = null
            }
        }

        // 曲目一旦不在曲库里就不再播放：队列里残留的媒体项会让状态与界面脱节。
        if (id != null && trackById(id) == null) {
            AppLog.warn("player", "播放中的曲目已不在曲库，停止播放：$id")
            Playback.controller.stop()
            return
        }

        if (id != trackedTrackId) {
            // 离开上一首：它处于暂停时保留已记下的续播点，否则作废。
            flushProgress(rememberPosition = if (paused) null else false, force = true)
            trackedTrackId = id
            lastPositionMs = 0L
            if (id != null) {
                beginListening(id)
                // 自动切歌不经过 play()，歌词必须在这里跟上，否则会一直显示上一首的词。
                trackById(id)?.let { track -> loadLyrics(track, subtitleUrls[id]) }
            }
        }

        paused = !snapshot.playWhenReady

        if (id == null) return

        when {
            // 用户主动暂停：这是唯一写入续播位置的时机。
            paused -> flushProgress(rememberPosition = true, force = true)

            // 从暂停状态重新开始播放，暂停点即作废：续播位置只代表「此刻停在这里」。
            wasPaused -> flushProgress(rememberPosition = false, force = true)

            nowMs() - lastProgressFlushMs > PROGRESS_FLUSH_MS ->
                flushProgress(rememberPosition = false, force = false)
        }

        snapshot.error?.let { message ->
            AppLog.error("player", message)
        }

        if (snapshot.queueIds.lastOrNull() == id) prepareNext(id)
    }

    /** 换曲即记一次播放，并开一条收听记录。 */
    private fun beginListening(trackId: String) {
        val track = trackById(trackId) ?: return
        val now = nowMs()
        val record = PlayRecord(trackId = trackId, startedAtMs = now)

        library = library.copy(
            tracks = library.tracks.map {
                if (it.id == trackId) {
                    // 新一次播放会消耗掉旧的暂停点；首次收听只记一次。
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
        // 用更新后的曲目回写解析缓存，重播时不会把播放次数覆盖回旧值。
        val updated = library.tracks.firstOrNull { it.id == trackId } ?: track
        resolved[trackId]?.let { resolved[trackId] = it.copy(track = updated) }
        persistLibrary()
    }

    /**
     * 累计真实收听时长。
     *
     * 只有连续前进的差值才计入，拖动与缓冲回跳都会把差值拉到阈值以上而直接丢弃。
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

        // 暂停中拖动进度也要落一次，续播点始终指向用户最后停留的位置。
        flushProgress(rememberPosition = paused, force = paused)
    }

    /**
     * 结算当前曲目的收听时长，并按需写入续播位置。
     *
     * [rememberPosition] 为 true 时把当前位置记为续播点，false 时清零，null 时保持原值。
     * 续播位置只在用户暂停时才需要记，因此其它调用点一律传 false。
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
            // 歌单时长单独累计：只有播放上下文来自歌单时才计入，不动曲库逐曲时长。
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
     * 补解析播放上下文里的下一首并追加到队列。
     * 哔哩哔哩直链有有效期，只提前解析一首，不预取整张歌单。
     */
    private fun prepareNext(currentId: String) {
        val order = playContext.ifEmpty { tracksWithSource().map { it.id } }
        val index = order.indexOf(currentId)
        if (index < 0) return

        // 跳过本次会话里被屏蔽的曲目。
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

    // 艺人统计按归一化名字累计，随曲库保存到文件并进 WebDAV 同步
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

    /** 把一段真实收听时长加到曲目涉及的全部艺人上。 */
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

    /** 用曲库里用户确认过的信息覆盖接口返回值，避免编辑被覆盖。 */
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

        // 本地曲目换了封面（例如匹配元数据后改用在线封面）时，清除原有的本地封面文件。
        if (previous != null && previous.coverUrl != track.coverUrl && previous.isLocal) {
            deleteLocalCover(previous.coverUrl)
        }

        library = library.copy(tracks = library.tracks.map { if (it.id == track.id) track else it })
        resolved[track.id]?.let { resolved[track.id] = it.copy(track = track) }

        // 元数据变了才回写播放器：只改进度时不应扰动媒体项。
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

    /** 曲库或播放记录变化后触发一次后台重算，结果整体替换快照。 */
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
        // 启动数据还没读回来时不得写入文件，否则会把空曲库覆盖到旧数据上。
        if (!bootLoaded) return
        val revision = ++libraryRevision
        persistRequests.trySend(LibraryPersistRequest(revision, librarySnapshot()))
        refreshStats()
    }

    /** 清空曲库这类不可延迟的写入：空闲时同步保存到文件，后台正在写旧快照时排队到它之后覆盖。 */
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

    /** 供界面在动作完成后给一句反馈，走与应用内提示同一条通道。 */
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
        /** 提示通道的缓冲容量；提示只用于反馈结果，满了就丢。 */
        const val NOTICE_BUFFER = 8
        /** 单次进度差值上限：超过它视为拖动或跳转，不计入收听时长。 */
        const val MAX_LISTEN_STEP_MS = 2_000L
        /** 播放记录只留最近若干条，统计页只需要近期数据。 */
        const val HISTORY_LIMIT = 300
        /** 歌词偏移的上下限：超过一分钟的手动偏移基本都是误操作。 */
        const val MAX_LYRIC_OFFSET_MS = 60_000L
        /** 批量匹配用的正则提前编译，避免每首曲目都重编译一次。 */
        val MATCH_BRACKET = Regex("""[（(【\[].*?[)）】\]]""")
        val MATCH_PUNCTUATION = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")
        /** 同步文件在 WebDAV 上的相对路径；固定单文件，不做多版本。 */
        const val SYNC_PATH = "follow/follow-sync.json"
        /** 批量任务两首之间的间隔，避免接口对密集请求限流。 */
        const val BATCH_INTERVAL_MS = 400L
        /** 本地导入后依次预取歌词的间隔，避免批量导入时请求过密。 */
        const val LOCAL_LYRIC_INTERVAL_MS = 300L
    }
}
